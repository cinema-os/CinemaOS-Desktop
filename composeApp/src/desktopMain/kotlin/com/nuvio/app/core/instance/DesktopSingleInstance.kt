package com.nuvio.app.core.instance

import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import kotlin.concurrent.thread

private const val HANDOFF_TIMEOUT_MS = 2_000
private const val MAX_LINK_LENGTH = 8_192
private const val HANDOFF_ACCEPTED = "ok"

/**
 * Keeps one copy of the app running. Two copies would each write the whole settings files and undo
 * the other's changes. A second start hands its link to the running copy, which comes forward.
 *
 * The lock is the operating system's, so it goes away with the process, even after a crash.
 */
internal class DesktopSingleInstance(private val directory: Path) {
    private var lockFile: RandomAccessFile? = null
    private var lock: FileLock? = null
    private var server: ServerSocket? = null

    private val addressFile: Path get() = directory.resolve("instance.address")

    /**
     * True when this copy should start. False when a running copy took over [links].
     * [onSecondStart] then gets the links of every later start, on a background thread.
     */
    fun start(links: List<String>, onSecondStart: (List<String>) -> Unit): Boolean {
        if (tryLock()) {
            listen(onSecondStart)
            return true
        }
        repeat(HANDOFF_ATTEMPTS) {
            if (handOver(links)) return false
            // The other copy may just be closing.
            Thread.sleep(HANDOFF_RETRY_DELAY_MS)
            if (tryLock()) {
                listen(onSecondStart)
                return true
            }
        }
        // It holds the lock but doesn't answer. An app that doesn't open at all would be worse.
        return true
    }

    /** Lets the next start through; call it before restarting or closing the app. */
    @Synchronized
    fun release() {
        runCatching { server?.close() }
        server = null
        runCatching { lock?.release() }
        runCatching { lockFile?.close() }
        lock = null
        lockFile = null
    }

    @Synchronized
    private fun tryLock(): Boolean = runCatching {
        Files.createDirectories(directory)
        val file = RandomAccessFile(directory.resolve("instance.lock").toFile(), "rw")
        val acquired = runCatching { file.channel.tryLock() }.getOrNull()
        if (acquired == null) {
            file.close()
            false
        } else {
            lockFile = file
            lock = acquired
            true
        }
        // A folder that can't be written to must not keep the app from starting.
    }.getOrDefault(true)

    private fun listen(onSecondStart: (List<String>) -> Unit) {
        runCatching {
            val token = ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
            server = socket
            writeAddress("${socket.localPort} $token")
            thread(name = "cinemaos-single-instance", isDaemon = true) {
                while (!socket.isClosed) {
                    runCatching { socket.accept().use { accept(it, token, onSecondStart) } }
                }
            }
        }
    }

    private fun accept(client: Socket, token: String, onSecondStart: (List<String>) -> Unit) {
        client.soTimeout = HANDOFF_TIMEOUT_MS
        val message = String(client.getInputStream().readNBytes(MAX_LINK_LENGTH), Charsets.UTF_8).lines()
        // Only a program that can read this user's files knows the token.
        if (message.firstOrNull() != token) return
        client.getOutputStream().write(HANDOFF_ACCEPTED.toByteArray())
        client.getOutputStream().flush()
        onSecondStart(message.drop(1).filter(String::isNotBlank))
    }

    private fun handOver(links: List<String>): Boolean = runCatching {
        val (port, token) = Files.readString(addressFile).trim().split(' ')
        Socket().use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), HANDOFF_TIMEOUT_MS)
            socket.soTimeout = HANDOFF_TIMEOUT_MS
            socket.getOutputStream().write((listOf(token) + links).joinToString("\n").toByteArray())
            socket.shutdownOutput()
            String(socket.getInputStream().readAllBytes()) == HANDOFF_ACCEPTED
        }
    }.getOrDefault(false)

    private fun writeAddress(value: String) {
        Files.deleteIfExists(addressFile)
        runCatching {
            Files.createFile(addressFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        }
        Files.writeString(addressFile, value)
    }

    private companion object {
        const val HANDOFF_ATTEMPTS = 10
        const val HANDOFF_RETRY_DELAY_MS = 300L
    }
}
