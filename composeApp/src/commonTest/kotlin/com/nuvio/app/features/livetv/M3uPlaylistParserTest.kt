package com.nuvio.app.features.livetv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

class M3uPlaylistParserTest {
    @Test
    fun `parses channel metadata and stream url`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc.world.uk" tvg-name="BBC World" tvg-logo="https://cdn.example/bbc.png" group-title="News",BBC World [1080p]
            https://stream.example/bbc/index.m3u8
        """.trimIndent()

        val channel = M3uPlaylistParser.parse(playlist, playlistId = "playlist-test").single()

        assertTrue(channel.id.startsWith("playlist-test-bbcworlduk-"))
        assertEquals("BBC World", channel.name)
        assertEquals("News", channel.group)
        assertEquals("https://cdn.example/bbc.png", channel.logoUrl)
        assertEquals("United Kingdom", channel.country)
        assertEquals("UK", channel.countryCode)
        assertEquals("playlist-test", channel.playlistId)
        assertEquals("English", channel.language)
        assertEquals("1080P", channel.quality)
        assertEquals("https://stream.example/bbc/index.m3u8", channel.streamUrl)
    }

    @Test
    fun `preserves commas and per-channel request headers`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="news.one" group-title="News",News, World Network
            #EXTVLCOPT:http-user-agent=RADAR Player/1.0
            #EXTVLCOPT:http-referrer=https://provider.example/watch
            https://stream.example/news.m3u8
        """.trimIndent()

        val channel = M3uPlaylistParser.parse(playlist).single()

        assertEquals("News, World Network", channel.name)
        assertEquals("RADAR Player/1.0", channel.sourceHeaders["User-Agent"])
        assertEquals("https://provider.example/watch", channel.sourceHeaders["Referer"])
    }

    @Test
    fun `same stream in separate playlists keeps independent channel ownership`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc.world.uk" group-title="News",BBC World
            https://stream.example/bbc/index.m3u8
        """.trimIndent()

        val first = M3uPlaylistParser.parse(playlist, playlistId = "playlist-one").single()
        val second = M3uPlaylistParser.parse(playlist, playlistId = "playlist-two").single()

        assertTrue(first.id != second.id)
        assertEquals("playlist-one", first.playlistId)
        assertEquals("playlist-two", second.playlistId)
        assertEquals(first.streamUrl, second.streamUrl)
    }

    @Test
    fun `infers country and language from tvg id`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="channel.pk@SD",Geo News
            https://stream.example/geo.m3u8
        """.trimIndent()

        val channel = M3uPlaylistParser.parse(playlist).single()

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
        assertEquals("https://cdn.example/logo.png", channel.logoUrl)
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

    @Test
    fun `ignores comments and unsupported stream protocols`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 group-title="News",Unsupported
            udp://239.0.0.1:1234
            #EXTINF:-1 group-title="News",Valid
            https://stream.example/live.m3u8
        """.trimIndent()

        val channels = M3uPlaylistParser.parse(playlist)

        assertEquals(1, channels.size)
        assertEquals("Valid", channels.single().name)
    }

    @Test
    fun `cleans quality tags and blocked labels`() {
        val (name, quality) = M3uPlaylistParser.cleanNameAndQuality("Example TV (4K) [not 24/7]")

        assertEquals("Example TV", name)
        assertEquals("4K", quality)
        assertTrue(M3uPlaylistParser.parse("#EXTM3U").isEmpty())
    }
    @Test
    fun `decodes the published iPMan channel snapshot shape`() {
        val payload = """
            {
              "version": 1,
              "lastUpdated": 1798090326269,
              "totalChannels": 1,
              "verifiedLiveCount": 1,
              "offlineCount": 0,
              "verifiedLiveChannelIds": ["redbull-tv"],
              "offlineChannelIds": [],
              "channels": [{
                "id": "redbull-tv",
                "name": "Red Bull TV",
                "group": "Sports & Action",
                "url": "https://stream.example/live.m3u8",
                "logo": "https://cdn.example/logo.png",
                "quality": "FHD",
                "country": "Austria",
                "language": "English",
                "featured": true,
                "description": "Live sports",
                "backdrop": "https://cdn.example/backdrop.jpg"
              }]
            }
        """.trimIndent()

        val snapshot = Json { ignoreUnknownKeys = true }
            .decodeFromString<LiveTvChannelSnapshot>(payload)

        assertEquals(1, snapshot.totalChannels)
        assertEquals(listOf("redbull-tv"), snapshot.verifiedLiveChannelIds)
        assertEquals("Red Bull TV", snapshot.channels.single().name)
        assertEquals("https://stream.example/live.m3u8", snapshot.channels.single().url)
    }

}
