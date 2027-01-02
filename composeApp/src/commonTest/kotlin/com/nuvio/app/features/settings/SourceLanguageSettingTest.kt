package com.nuvio.app.features.settings

import com.nuvio.app.features.player.cinemaOsSubtitleRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceLanguageSettingTest {
    @Test
    fun theSettingNamesTheSourceLanguage() {
        assertEquals("hi", sourceLanguageFor("hi", emptyList()))
        assertEquals("pt", sourceLanguageFor("pt-BR", emptyList()))
        assertEquals("original", sourceLanguageFor("original", emptyList()))
        assertEquals("en", sourceLanguageFor("default", listOf("ta")))
        assertEquals("ta", sourceLanguageFor("device", listOf("ta-IN", "en")))
        assertEquals("en", sourceLanguageFor("is", emptyList()))
    }

    @Test
    fun theWebsiteIsOnlyAskedForIdsItKnows() {
        assertEquals(
            "https://cinemaos.in/api/app/subtitles/movie/tt15398776.json",
            cinemaOsSubtitleRequest("movie", "tt15398776")?.url,
        )
        assertNull(cinemaOsSubtitleRequest("series", "kitsu:7442:1"))
        assertNull(cinemaOsSubtitleRequest("channel", "tt15398776"))
    }
}
