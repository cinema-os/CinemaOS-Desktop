package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImportedSubtitlesTest {
    @Test
    fun formatComesFromTheContent() {
        assertEquals("srt", subtitleFileExtension("1\r\n00:00:01,000 --> 00:00:02,000\r\nHello"))
        assertEquals("vtt", subtitleFileExtension("WEBVTT\n\n00:01.000 --> 00:02.000\nHello"))
        assertEquals("ass", subtitleFileExtension("[Script Info]\n[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,,,,,,,Hi"))
        assertNull(subtitleFileExtension("Just some notes"))
    }

    @Test
    fun languageIsReadFromTheEndOfTheName() {
        assertEquals("en", subtitleLanguageFromFileName("Movie.2024.1080p.en.srt"))
        assertEquals("hi", subtitleLanguageFromFileName("Movie [Hindi].srt"))
        assertEquals("hi", subtitleLanguageFromFileName("Movie.2024.hi.srt"))
        assertEquals("en", subtitleLanguageFromFileName("Movie.2024.en.hi.srt"))
        assertEquals("fr", subtitleLanguageFromFileName("Movie.fre.forced.srt"))
        assertEquals("und", subtitleLanguageFromFileName("Movie.2024.1080p.srt"))
        // A one-word name is the title, not its language.
        assertEquals("und", subtitleLanguageFromFileName("It.srt"))
    }

    @Test
    fun textIsDecodedInTheUsualEncodings() {
        assertEquals("caf\u00e9", decodeSubtitleText("caf\u00e9".encodeToByteArray()))
        assertEquals("caf\u00e9", decodeSubtitleText(byteArrayOf(0x63, 0x61, 0x66, 0xe9.toByte())))
        assertEquals("\u201chi\u201d", decodeSubtitleText(byteArrayOf(0x93.toByte(), 0x68, 0x69, 0x94.toByte())))
        assertEquals("hi", decodeSubtitleText(byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0x68, 0, 0x69, 0)))
        assertEquals("hi", decodeSubtitleText("\uFEFFhi".encodeToByteArray()))
    }

    @Test
    fun onlyOwnFileNamesAreAccepted() {
        assertEquals(true, isImportedSubtitleFileName("sub-1a2b.srt"))
        assertEquals(false, isImportedSubtitleFileName("../sub-1a2b.srt"))
        assertEquals(false, isImportedSubtitleFileName("sub-1a2b.srt.tmp"))
    }
}
