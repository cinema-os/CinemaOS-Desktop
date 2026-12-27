package com.nuvio.app.features.music

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// YouTube Music metadata with CinemaOS fallback and embedded playback.

@Serializable
data class MusicRef(val id: String? = null, val name: String = "")

@Serializable
data class MusicItem(
    /** song, video, album, artist or playlist. */
    val kind: String = "song",
    /** Video id for songs and videos, browse id for the rest. */
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val artists: List<MusicRef> = emptyList(),
    val album: MusicRef? = null,
    val thumbnail: String? = null,
    /** Seconds. */
    val duration: Int? = null,
    val year: String? = null,
    val explicit: Boolean = false,
) {
    val isPlayable: Boolean get() = (kind == "song" || kind == "video") && YOUTUBE_VIDEO_ID.matches(id)
    val artistLine: String
        get() = artists.joinToString(", ") { it.name }.ifBlank { subtitle.orEmpty() }
    val key: String get() = "$kind:$id"
}

@Serializable
data class MusicShelf(
    val title: String = "",
    val items: List<MusicItem> = emptyList(),
    /** "list" (rows of songs) or "cards". */
    val layout: String = "cards",
)

@Serializable
data class MusicHeader(
    val title: String = "",
    val subtitle: String? = null,
    val description: String? = null,
    val thumbnail: String? = null,
    val artists: List<MusicRef> = emptyList(),
)

@Serializable
data class MusicPage(
    val kind: String? = null,
    val header: MusicHeader? = null,
    val tracks: List<MusicItem> = emptyList(),
    val shelves: List<MusicShelf> = emptyList(),
)


@Serializable
data class MusicMood(
    val title: String = "",
    val browseId: String = "",
    val params: String = "",
    /** "#rrggbb" stripe colour, when YouTube Music gives one. */
    val color: String? = null,
)

@Serializable
data class MusicMoodGroup(val title: String = "", val moods: List<MusicMood> = emptyList())

@Serializable
private data class ChipsResponse(val moods: List<MusicMood> = emptyList())

@Serializable
private data class MoodGroupsResponse(val groups: List<MusicMoodGroup> = emptyList())

@Serializable
data class LyricLine(val at: Long = 0, val text: String = "")

@Serializable
data class Lyrics(val lines: List<LyricLine> = emptyList(), val plain: String = "") {
    val isSynced: Boolean get() = lines.isNotEmpty()
    val isEmpty: Boolean get() = lines.isEmpty() && plain.isBlank()
}

@Serializable
private data class LyricsResponse(val lyrics: CatalogLyrics? = null)

@Serializable
private data class CatalogLyrics(val synced: String? = null, val plain: String? = null) {
    fun toLyrics(): Lyrics {
        val lines = synced.orEmpty().lineSequence().flatMap { row ->
            val timestamps = lyricTimestamp.findAll(row).toList()
            val text = timestamps.lastOrNull()?.let { row.substring(it.range.last + 1).trim() }.orEmpty()
            timestamps.asSequence().map { timestamp ->
                val (minutes, seconds, fraction) = timestamp.destructured
                val millis = fraction.padEnd(3, '0').toLong()
                LyricLine((minutes.toLong() * 60 + seconds.toLong()) * 1000 + millis, text)
            }
        }.sortedBy { it.at }.toList()
        return Lyrics(lines, plain.orEmpty())
    }
}

private val lyricTimestamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

@Serializable
private data class SuggestResponse(val suggestions: List<String> = emptyList())

@Serializable
private data class ShelvesResponse(val shelves: List<MusicShelf> = emptyList())

@Serializable
private data class NextResponse(val items: List<MusicItem> = emptyList())

internal val YOUTUBE_VIDEO_ID = Regex("^[\\w-]{11}$")

internal enum class MusicSearchType(val apiValue: String) {
    All("all"),
    Songs("songs"),
    Videos("videos"),
    Albums("albums"),
    Artists("artists"),
    Playlists("playlists"),
}

class MusicCatalogException(message: String) : Exception(message)

object MusicCatalog {
    const val BASE_URL = "https://cinemaos.in/api/media/music"
    private val log = Logger.withTag("MusicCatalog")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private var chips: List<MusicMood> = emptyList()
    private var homeCache: List<MusicShelf>? = null

    suspend fun home(forceRefresh: Boolean = false): List<MusicShelf> {
        if (!forceRefresh) homeCache?.let { return it }
        val direct = YouTubeCatalog.attempt { YouTubeCatalog.home() }
        chips = direct?.second.orEmpty()
        return (direct?.first ?: fetch("$BASE_URL/home") { json.decodeFromString<ShelvesResponse>(it).shelves })
            .filterUsable()
            .also { homeCache = it }
    }

    suspend fun search(query: String): List<MusicShelf> = search(query, MusicSearchType.All)

    internal suspend fun search(query: String, type: MusicSearchType): List<MusicShelf> {
        val q = query.trim().take(100)
        if (q.isEmpty()) return emptyList()
        return YouTubeCatalog.attempt { YouTubeCatalog.search(q, type) } ?: fetch("$BASE_URL/search?q=${encode(q)}&type=${type.apiValue}") { json.decodeFromString<ShelvesResponse>(it).shelves }
            .filterUsable()
    }

    suspend fun page(item: MusicItem): MusicPage =
        YouTubeCatalog.attempt { YouTubeCatalog.page(item) }
            ?: fetch("$BASE_URL/browse?kind=${encode(item.kind)}&id=${encode(item.id)}") { json.decodeFromString<MusicPage>(it) }

    suspend fun upNext(videoId: String): List<MusicItem> {
        if (!YOUTUBE_VIDEO_ID.matches(videoId)) return emptyList()
        return YouTubeCatalog.attempt { YouTubeCatalog.radio(videoId) } ?: fetch("$BASE_URL/next?id=$videoId") { json.decodeFromString<NextResponse>(it).items }
    }

    /** The mood chips over YouTube Music's home (Relax, Energize, Focus…). */
    suspend fun homeMoods(): List<MusicMood> =
        chips.ifEmpty { fetch("$BASE_URL/explore?view=chips") { json.decodeFromString<ChipsResponse>(it).moods } }

    /** Moods & genres, grouped as YouTube Music groups them. */
    suspend fun moodGroups(): List<MusicMoodGroup> =
        YouTubeCatalog.attempt { YouTubeCatalog.moodGroups() }
            ?: fetch("$BASE_URL/explore?view=moods") { json.decodeFromString<MoodGroupsResponse>(it).groups }

    suspend fun moodShelves(mood: MusicMood): List<MusicShelf> =
        YouTubeCatalog.attempt { YouTubeCatalog.browse(mood.browseId, mood.params) }
            ?: fetch("$BASE_URL/explore?view=mood&id=${encode(mood.browseId)}&params=${encode(mood.params)}") {
            json.decodeFromString<ShelvesResponse>(it).shelves
        }.filterUsable()

    suspend fun charts(): List<MusicShelf> =
        YouTubeCatalog.attempt { YouTubeCatalog.browse("FEmusic_charts") }
            ?: fetch("$BASE_URL/explore?view=charts") { json.decodeFromString<ShelvesResponse>(it).shelves }.filterUsable()

    suspend fun newReleases(): List<MusicShelf> =
        YouTubeCatalog.attempt { YouTubeCatalog.browse("FEmusic_new_releases") }
            ?: fetch("$BASE_URL/explore?view=new") { json.decodeFromString<ShelvesResponse>(it).shelves }.filterUsable()

    /** Search-as-you-type suggestions. Never throws: an empty list on any failure. */
    suspend fun suggestions(input: String): List<String> {
        val q = input.trim()
        if (q.length < 2) return emptyList()
        YouTubeCatalog.attempt { YouTubeCatalog.suggestions(q) }?.let { return it }
        return runCatching {
            fetch("$BASE_URL/suggest?q=${encode(q)}") { json.decodeFromString<SuggestResponse>(it).suggestions }
        }.getOrDefault(emptyList())
    }

    /** Synced or plain lyrics from the website's lyrics service (LRCLIB). Never throws. */
    suspend fun lyrics(title: String, artist: String, durationSeconds: Int?): Lyrics {
        if (title.isBlank() || artist.isBlank()) return Lyrics()
        val dur = if (durationSeconds != null && durationSeconds > 0) "&duration=$durationSeconds" else ""
        return runCatching {
            fetch("$BASE_URL/lyrics?title=${encode(title)}&artist=${encode(artist)}$dur") {
                json.decodeFromString<LyricsResponse>(it).lyrics?.toLyrics() ?: Lyrics()
            }
        }.getOrDefault(Lyrics())
    }

    private suspend fun <T> fetch(url: String, parse: (String) -> T): T = withContext(Dispatchers.Default) {
        try {
            parse(httpGetText(url))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.w { "music request failed: ${error.message}" }
            throw MusicCatalogException(error.message ?: "request failed")
        }
    }

    private fun List<MusicShelf>.filterUsable(): List<MusicShelf> =
        map { shelf -> shelf.copy(items = shelf.items.filter { it.id.isNotBlank() && it.title.isNotBlank() }) }
            .filter { it.items.isNotEmpty() }

    private fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { byte ->
            val c = byte.toInt() and 0xff
            val ch = c.toChar()
            if (ch.isLetterOrDigit() && c < 128 || ch == '-' || ch == '_' || ch == '.' || ch == '~') append(ch)
            else append('%').append(HEX[c shr 4]).append(HEX[c and 0xf])
        }
    }

    private const val HEX = "0123456789ABCDEF"
}

/** A YouTube or YouTube Music link, or a bare video id, pasted into search. */
fun youtubeVideoIdFrom(text: String): String? {
    val t = text.trim()
    // A bare id only counts when it can't be an ordinary word (ids mix in digits, capitals, - or _).
    if (YOUTUBE_VIDEO_ID.matches(t)) {
        return t.takeIf { id -> id.any { it.isDigit() || it == '-' || it == '_' } && id.any { it.isLetter() } }
    }
    val patterns = listOf(
        Regex("(?:youtube\\.com|music\\.youtube\\.com)/watch\\?(?:.*&)?v=([\\w-]{11})"),
        Regex("youtu\\.be/([\\w-]{11})"),
        Regex("youtube\\.com/(?:shorts|embed|live)/([\\w-]{11})"),
    )
    return patterns.firstNotNullOfOrNull { it.find(t)?.groupValues?.get(1) }
}

fun formatMusicDuration(seconds: Int?): String {
    if (seconds == null || seconds <= 0) return ""
    val m = seconds / 60
    val s = seconds % 60
    return if (m >= 60) "${m / 60}:${(m % 60).toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    else "$m:${s.toString().padStart(2, '0')}"
}
