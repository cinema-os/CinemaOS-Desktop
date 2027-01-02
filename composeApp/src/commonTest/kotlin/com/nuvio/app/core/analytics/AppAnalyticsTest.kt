package com.nuvio.app.core.analytics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppAnalyticsTest {
    @Test
    fun onlyBuiltInSourcesAreNamed() {
        assertEquals("MovieBox", analyticsSourceName("CinemaOS · MovieBox"))
        assertEquals("Other add-on or plugin", analyticsSourceName("Sam's home server"))
        assertEquals("Other add-on or plugin", analyticsSourceName(""))
    }

    @Test
    fun countsAddedWhileSendingAreKept() {
        val sent = UsageCounts(sessions = 1, minutes = 5).withSource("MovieBox", plays = 1)
        val now = sent.copy(minutes = 7).withSource("MovieBox", failures = 1)
        assertEquals(
            UsageCounts(minutes = 2, sources = mapOf("MovieBox" to SourceCount(failures = 1))),
            now - sent,
        )
        assertTrue((sent - sent).isEmpty)
    }
}
