package com.nuvio.app.core.instance

import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSingleInstanceTest {
    private val directory = Files.createTempDirectory("cinemaos-instance")

    @Test
    fun `a second start hands its link to the running copy`() {
        val received = LinkedBlockingQueue<List<String>>()
        val first = DesktopSingleInstance(directory)
        assertTrue(first.start(emptyList(), received::add))
        try {
            assertFalse(DesktopSingleInstance(directory).start(listOf("cinemaos://party/K7M2QX")) {})
            assertEquals(listOf("cinemaos://party/K7M2QX"), received.poll(5, TimeUnit.SECONDS))
            assertFalse(DesktopSingleInstance(directory).start(emptyList()) {})
            assertEquals(emptyList(), received.poll(5, TimeUnit.SECONDS))
        } finally {
            first.release()
        }
    }

    @Test
    fun `the next copy starts once the first one has let go`() {
        val first = DesktopSingleInstance(directory)
        assertTrue(first.start(emptyList()) {})
        first.release()

        val second = DesktopSingleInstance(directory)
        assertTrue(second.start(emptyList()) {})
        second.release()
    }

    @Test
    fun `a message without the token is ignored`() {
        val received = LinkedBlockingQueue<List<String>>()
        val first = DesktopSingleInstance(directory)
        assertTrue(first.start(emptyList(), received::add))
        try {
            val port = Files.readString(directory.resolve("instance.address")).substringBefore(' ').toInt()
            java.net.Socket("127.0.0.1", port).use {
                it.getOutputStream().write("guess\ncinemaos://downloads".toByteArray())
                it.shutdownOutput()
                assertEquals(0, it.getInputStream().readAllBytes().size)
            }
            assertEquals(null, received.poll(300, TimeUnit.MILLISECONDS))
        } finally {
            first.release()
        }
    }
}
