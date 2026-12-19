package com.nuvio.app.features.player.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HlsSegmentTimelineTest {
    private val base = "https://cdn.example/s"
    private fun media(name: String, extra: String = "", end: String = "#EXT-X-ENDLIST") =
        "#EXTM3U\n#EXT-X-MAP:URI=\"$name/init.jpg?k=1,2\"\n$extra#EXTINF:6.006000,\n$name/1.jpg\n#EXTINF:4,\n$name/2.jpg\n$end\n"

    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",DEFAULT=NO,URI="hi.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="en.m3u8"
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9000,BANDWIDTH=100,AUDIO="a"
        low.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=200,AUDIO="a"
        high.m3u8
    """.trimIndent()

    private fun run(pages: Map<String, String>) =
        HlsSegmentTimeline.build("$base/index.m3u8") { url -> pages[url.removePrefix("$base/")]?.let { it to url } }

    @Test
    fun picksTheBestVideoAndPutsTheDefaultAudioFirst() {
        val edl = assertNotNull(
            run(mapOf("index.m3u8" to master, "high.m3u8" to media("v"), "en.m3u8" to media("en"), "hi.m3u8" to media("hi")))?.edl
        )
        val init = "$base/v/init.jpg?k=1,2"
        assertTrue(edl.startsWith("edl://!no_chapters;!mp4_dash,init=%${init.length}%$init;"))
        assertTrue(edl.contains("$base/v/1.jpg,length=6.006000;"))
        assertEquals(2, Regex("!new_stream").findAll(edl).count())
        assertTrue(edl.indexOf("lang=%2%en,title=%7%English") in 1 until edl.indexOf("lang=%2%hi"))
    }

    @Test
    fun leavesOrdinarySegmentsToMpv() {
        val ts = "#EXTM3U\n#EXTINF:6,\n1.ts\n#EXT-X-ENDLIST\n"
        val result = assertNotNull(run(mapOf("index.m3u8" to ts)))
        assertFalse(result.fragmented)
        assertNull(result.edl)
    }

    @Test
    fun leavesLiveEncryptedAndSplitPlaylistsToMpv() {
        listOf(
            media("v", end = ""),
            media("v", extra = "#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n"),
            media("v", extra = "#EXT-X-DISCONTINUITY\n"),
            media("v", extra = "#EXT-X-BYTERANGE:10@0\n"),
            media("file:///etc"),
        ).forEach { playlist -> assertNull(assertNotNull(run(mapOf("index.m3u8" to playlist))).edl) }
    }

    @Test
    fun aMissingAudioTrackLeavesThePlaylistToMpv() {
        val result = assertNotNull(run(mapOf("index.m3u8" to master, "high.m3u8" to media("v"), "en.m3u8" to media("en"))))
        assertTrue(result.fragmented)
        assertNull(result.edl)
    }
}
