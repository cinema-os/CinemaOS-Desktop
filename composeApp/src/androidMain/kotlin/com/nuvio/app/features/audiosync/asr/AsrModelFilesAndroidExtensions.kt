package com.nuvio.app.features.audiosync.asr

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * Android filesystem operations for the shared, platform-neutral ASR model catalogue.
 * Keeping these as Android-only extensions avoids defining AsrModelFiles twice in the
 * commonMain + androidMain compilation while preserving the verified download behavior.
 */
fun AsrModelFiles.isComplete(directory: File, assets: List<AsrModelFiles.Asset>): Boolean =
    assets.all { asset ->
        File(directory, asset.name).let { it.isFile && it.length() == asset.size }
    }

fun AsrModelFiles.format(directory: File): AsrModelFiles.Format = when {
    AsrModelFiles.isComplete(directory, AsrModelFiles.optimized) -> AsrModelFiles.Format.ORT
    AsrModelFiles.isComplete(directory, AsrModelFiles.legacy) -> AsrModelFiles.Format.ONNX
    else -> throw IOException("Speech model files are incomplete")
}

/**
 * Writes provider configuration only when it changes. The ORT memory-map settings reduce
 * model memory use without changing inference arithmetic; low-memory mode disables the CPU arena.
 */
fun AsrModelFiles.provider(
    directory: File,
    format: AsrModelFiles.Format,
    lowMemory: Boolean = false,
): String {
    val settings = AsrModelFiles.providerSettings(format, lowMemory)
    if (settings.isEmpty()) return "cpu"
    val config = File(directory, "cpu.conf")
    val text = settings.joinToString(separator = "\n", postfix = "\n")
    if (!config.isFile || config.readText() != text) config.writeText(text)
    return "cpu:${config.absolutePath}"
}

/** A failed or truncated transfer cannot overwrite an existing final file. */
fun AsrModelFiles.saveVerified(
    input: InputStream,
    directory: File,
    asset: AsrModelFiles.Asset,
    onBytes: (Long) -> Unit = {},
) {
    check(directory.isDirectory || directory.mkdirs()) { "Could not create model directory" }
    val target = File(directory, asset.name)
    val partial = File(directory, asset.name + ".part")
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        var lastReport = 0L
        partial.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                written += read
                if (written > asset.size) throw IOException("Model file exceeds expected size")
                digest.update(buffer, 0, read)
                output.write(buffer, 0, read)
                if (written - lastReport >= 512 * 1024) {
                    lastReport = written
                    onBytes(written)
                }
            }
        }
        if (written != asset.size) throw IOException("Model file size $written != ${asset.size}")
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != asset.sha256) throw IOException("Model file checksum mismatch")
        if (!partial.renameTo(target)) throw IOException("Could not save model file")
        onBytes(written)
    } finally {
        partial.delete()
    }
}
