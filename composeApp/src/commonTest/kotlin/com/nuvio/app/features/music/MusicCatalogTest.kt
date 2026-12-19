package com.nuvio.app.features.music

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicCatalogTest {
    @Test
    fun readsVideoIdsFromLinks() {
        assertEquals("fJ9rUzIMcZQ", youtubeVideoIdFrom("https://music.youtube.com/watch?v=fJ9rUzIMcZQ&list=RDAMVM"))
        assertEquals("fJ9rUzIMcZQ", youtubeVideoIdFrom("https://www.youtube.com/watch?feature=share&v=fJ9rUzIMcZQ"))
        assertEquals("fJ9rUzIMcZQ", youtubeVideoIdFrom("https://youtu.be/fJ9rUzIMcZQ?si=abc"))
        assertEquals("fJ9rUzIMcZQ", youtubeVideoIdFrom("fJ9rUzIMcZQ"))
        // An ordinary 11-letter word is a search, not an id.
        assertNull(youtubeVideoIdFrom("beautifully"))
        assertNull(youtubeVideoIdFrom("queen bohemian rhapsody"))
    }

    @Test
    fun parsesWebsiteShelves() {
        val body = """{"shelves":[{"title":"Songs","layout":"list","items":[
            {"kind":"song","id":"fJ9rUzIMcZQ","title":"Bohemian Rhapsody","artists":[{"id":"UCiMhD4jzUqG-IgPzUmmytRQ","name":"Queen"}],
             "album":{"id":"MPREb_abc","name":"A Night at the Opera"},"duration":355,"thumbnail":"https://lh3.googleusercontent.com/x"},
            {"kind":"album","id":"MPREb_abc","title":"A Night at the Opera","artists":[{"name":"Queen"}],"year":"1975"}]}]}"""
        val json = Json { ignoreUnknownKeys = true }
        val shelf = json.decodeFromString<Map<String, List<MusicShelf>>>(body)["shelves"]!!.single()
        assertEquals("list", shelf.layout)
        val song = shelf.items[0]
        assertTrue(song.isPlayable)
        assertEquals("Queen", song.artistLine)
        assertEquals(355, song.duration)
        assertFalse(shelf.items[1].isPlayable)
    }

    @Test
    fun formatsDurations() {
        assertEquals("5:55", formatMusicDuration(355))
        assertEquals("1:02:05", formatMusicDuration(3725))
        assertEquals("", formatMusicDuration(null))
    }

    @Test
    fun playerFollowsYouTubeStates() {
        MusicPlayer.stop()
        MusicPlayer.handleMessage("""{"type":"time","t":12.5,"d":200}""")
        assertEquals(12.5, MusicPlayer.state.value.positionSeconds)
        MusicPlayer.handleMessage("""{"type":"error","code":150}""")
        assertEquals(MusicPlayerErrors.NOT_EMBEDDABLE, MusicPlayer.state.value.error)
        MusicPlayer.stop()
    }
}
