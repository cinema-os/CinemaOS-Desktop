package com.nuvio.app.features.livetv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class M3uPlaylistParserTest {
    @Test
    fun parsesChannelMetadataAndStreamUrl() {
        val channels = M3uPlaylistParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc.uk" tvg-name="BBC One" tvg-logo="https://cdn.example/logo.png" group-title="News" tvg-country="GB" tvg-language="eng",BBC One (1080p)
            https://stream.example/bbc/index.m3u8
            """.trimIndent()
        )

        assertEquals(1, channels.size)
        val channel = channels.single()
        assertEquals("BBC One", channel.name)
        assertEquals("News", channel.group)
        assertEquals("United Kingdom", channel.country)
        assertEquals("English", channel.language)
        assertEquals("1080P", channel.quality)
        assertEquals("https://cdn.example/logo.png", channel.logo)
        assertTrue(channel.id.startsWith("bbc-uk-"))
    }

    @Test
    fun ignoresCommentsAndUnsupportedSchemes() {
        val channels = M3uPlaylistParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="News",Blocked
            ftp://stream.example/blocked.m3u8
            #EXTINF:-1 group-title="News",Allowed
            https://stream.example/allowed.m3u8
            """.trimIndent()
        )

        assertEquals(1, channels.size)
        assertEquals("Allowed", channels.single().name)
    }

    @Test
    fun derivesCountryAndLanguageFromTvgIdWhenCountryMissing() {
        val channel = M3uPlaylistParser.parse(
            """
            #EXTINF:-1 tvg-id="news.pk@SD",Pakistan News
            https://stream.example/news.m3u8
            """.trimIndent()
        ).single()

        assertEquals("Pakistan", channel.country)
        assertEquals("Urdu", channel.language)
    }
}
