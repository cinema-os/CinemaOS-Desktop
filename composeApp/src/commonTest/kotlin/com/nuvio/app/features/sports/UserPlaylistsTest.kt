package com.nuvio.app.features.sports

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UserPlaylistsTest {
    @Test
    fun `parses names, logos, groups and headers from an M3U playlist`() {
        val channels = parseM3u(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="news.one" tvg-logo="https://img.example/news.png" group-title="News",News One HD
            #EXTVLCOPT:http-user-agent=TestAgent/1.0
            #EXTVLCOPT:http-referrer=https://example.org/
            https://cdn.example/news/index.m3u8
            #EXTINF:-1 group-title="Sports",Sports Two
            #EXTHTTP:{"Origin":"https://example.org"}
            http://cdn.example/sports.ts
            #EXTINF:-1,Not a stream
            rtmp://cdn.example/live
            """.trimIndent(),
        )
        assertEquals(2, channels.size)
        val news = channels[0]
        assertEquals("News One HD", news.name)
        assertEquals("https://img.example/news.png", news.logo)
        assertEquals("News", news.group)
        assertEquals(mapOf("User-Agent" to "TestAgent/1.0", "Referer" to "https://example.org/"), news.headers)
        val sports = channels[1]
        assertEquals("Sports", sports.group)
        assertNull(sports.logo)
        assertEquals(mapOf("Origin" to "https://example.org"), sports.headers)
    }

    @Test
    fun `builds Xtream stream links and reads base64 guide titles`() {
        val playlist = UserPlaylist(
            id = "p",
            name = "Mine",
            kind = UserPlaylist.Kind.Xtream,
            server = "example.com:8080/",
            username = "me",
            password = "p@ss",
        )
        val channels = parseXtreamLiveStreams(
            """[{"stream_id":12,"name":"Channel A","stream_icon":"https://img.example/a.png","category_id":"3"}]""",
            playlist,
            mapOf("3" to "Movies"),
        )
        assertEquals("http://example.com:8080/live/me/p%40ss/12.m3u8", channels.single().url)
        assertEquals("Movies", channels.single().group)
        val guide = parseXtreamShortEpg(
            """{"epg_listings":[{"title":"TW9ybmluZyBOZXdz","start_timestamp":"1797778800","stop_timestamp":"1797782400"}]}""",
        )
        assertEquals("Morning News", guide.single().title)
        assertEquals(1_797_778_800_000L, guide.single().startMs)
    }
}
