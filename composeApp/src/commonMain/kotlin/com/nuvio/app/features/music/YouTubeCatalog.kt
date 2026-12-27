package com.nuvio.app.features.music

import com.nuvio.app.features.addons.httpPostJsonWithHeaders
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

// Metadata adapter based on ayman700-UX/VyseTV 1f9509d, lib/data/music/yt_music.dart (GPL-3.0).
// Signed-out WEB_REMIX catalog only. Playback remains in the platform YouTube player.
internal object YouTubeCatalog {
    private const val origin = "https://music.youtube.com"
    private val filters = mapOf(
        MusicSearchType.Songs to "EgWKAQIIAWoMEA4QChADEAQQCRAF",
        MusicSearchType.Videos to "EgWKAQIQAWoMEA4QChADEAQQCRAF",
        MusicSearchType.Albums to "EgWKAQIYAWoMEA4QChADEAQQCRAF",
        MusicSearchType.Artists to "EgWKAQIgAWoMEA4QChADEAQQCRAF",
        MusicSearchType.Playlists to "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU=",
    )

    private suspend fun post(endpoint: String, vararg params: Pair<String, String?>): JsonElement {
        val date = kotlin.time.Instant.fromEpochSeconds(Clock.System.now().epochSeconds - 172800)
            .toString().take(10).replace("-", "")
        val version = "1.$date.01.00"
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", version)
                    put("hl", "en")
                    put("gl", "US")
                }
                putJsonObject("user") {}
            }
            if (endpoint == "next") {
                put("isAudioOnly", true)
                put("enablePersistentPlaylistPanel", true)
                put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
            }
            for ((key, value) in params) if (!value.isNullOrBlank()) put(key, value)
        }
        val headers = mapOf(
            "Origin" to origin, "Referer" to "$origin/", "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to version,
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36",
        )
        val url = "$origin/youtubei/v1/$endpoint?prettyPrint=false"
        return Json.parseToJsonElement(httpPostJsonWithHeaders(url, body.toString(), headers))
    }

    suspend fun <T> attempt(block: suspend () -> T): T? = try {
        withContext(Dispatchers.Default) { block() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun JsonElement?.at(key: String) = (this as? JsonObject)?.get(key)
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement?.rows() = (this as? JsonArray)?.toList().orEmpty()
    private fun JsonElement?.text() = at("simpleText").str() ?: at("runs").rows().joinToString("") { it.at("text").str().orEmpty() }

    private fun JsonElement?.findAll(vararg keys: String): List<JsonElement> = buildList {
        fun walk(node: JsonElement?) {
            when (node) {
                is JsonObject -> node.forEach { (key, value) -> if (key in keys) add(value) else walk(value) }
                is JsonArray -> node.forEach(::walk)
                else -> Unit
            }
        }
        walk(this@findAll)
    }

    private fun item(row: JsonElement): MusicItem? {
        val columns = row.at("flexColumns").rows().map { it.at("musicResponsiveListItemFlexColumnRenderer").at("text") }
        val title = row.at("title") ?: columns.firstOrNull()
        val nav = row.at("navigationEndpoint") ?: title.at("runs").rows().firstOrNull().at("navigationEndpoint")
        val browse = nav.at("browseEndpoint").at("browseId").str()
        val video = row.at("videoId").str() ?: row.at("playlistItemData").at("videoId").str() ?: nav.at("watchEndpoint").at("videoId").str()
        val id = video ?: browse ?: return null
        val kind = when {
            video != null -> if (nav.findAll("musicVideoType").firstOrNull().str() == "MUSIC_VIDEO_TYPE_OMV") "video" else "song"
            id.startsWith("MPRE") -> "album"
            id.startsWith("UC") -> "artist"
            else -> "playlist"
        }
        val sub = row.at("subtitle") ?: row.at("shortBylineText") ?: columns.getOrNull(1)
        val artists = sub.at("runs").rows().mapNotNull { run ->
            val artist = run.at("navigationEndpoint").at("browseEndpoint").at("browseId").str()
            if (artist?.startsWith("UC") == true) MusicRef(artist, run.at("text").str().orEmpty()) else null
        }
        val thumb = (row.at("thumbnailRenderer") ?: row.at("thumbnail")).findAll("thumbnails")
            .firstOrNull().rows().lastOrNull().at("url").str()
        return MusicItem(kind = kind, id = id, title = title.text().ifBlank { return null },
            subtitle = sub.text(), artists = artists, thumbnail = thumb)
    }

    internal fun shelves(data: JsonElement): List<MusicShelf> =
        data.findAll("musicCarouselShelfRenderer", "musicShelfRenderer", "musicPlaylistShelfRenderer", "gridRenderer", "musicCardShelfRenderer")
            .mapNotNull { section ->
                val title = section.at("title") ?: section.at("header").findAll("title").firstOrNull()
                val items = (section.at("contents") ?: section.at("items"))
                    .findAll("musicTwoRowItemRenderer", "musicResponsiveListItemRenderer").mapNotNull(::item).distinctBy { it.key }
                if (items.isEmpty()) null else MusicShelf(title.text(), items, if (items.all { it.isPlayable }) "list" else "cards")
            }

    suspend fun browse(id: String, params: String? = null) =
        shelves(post("browse", "browseId" to id, "params" to params)).takeIf { it.isNotEmpty() }

    suspend fun search(q: String, type: MusicSearchType) =
        shelves(post("search", "query" to q, "params" to filters[type])).takeIf { it.isNotEmpty() }

    suspend fun suggestions(q: String) = post("music/get_search_suggestions", "input" to q)
        .findAll("searchSuggestionRenderer").map { it.at("suggestion").text() }.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }

    suspend fun radio(videoId: String) =
        post("next", "videoId" to videoId, "playlistId" to "RDAMVM$videoId")
            .findAll("playlistPanelVideoRenderer").mapNotNull(::item)
            .filter { it.isPlayable && it.id != videoId }.distinctBy { it.id }.takeIf { it.isNotEmpty() }

    private fun mood(button: JsonElement): MusicMood? {
        val endpoint = (button.at("clickCommand") ?: button.at("navigationEndpoint")).at("browseEndpoint") ?: return null
        val name = (button.at("buttonText") ?: button.at("text")).text()
        if (name.isBlank()) return null
        val id = endpoint.at("browseId").str() ?: "FEmusic_home"
        val params = endpoint.at("params").str().orEmpty()
        if (id == "FEmusic_home" && params.isBlank()) return null
        return MusicMood(name, id, params)
    }

    suspend fun moodGroups() = post("browse", "browseId" to "FEmusic_moods_and_genres")
        .findAll("gridRenderer").mapNotNull { grid ->
            val buttons = grid.findAll("musicNavigationButtonRenderer").mapNotNull(::mood)
            if (buttons.isEmpty()) null else MusicMoodGroup(grid.at("header").findAll("title").firstOrNull().text(), buttons)
        }.takeIf { it.isNotEmpty() }

    suspend fun home(): Pair<List<MusicShelf>, List<MusicMood>>? {
        val data = post("browse", "browseId" to "FEmusic_home")
        val sections = shelves(data).takeIf { it.isNotEmpty() } ?: return null
        return sections to data.findAll("chipCloudChipRenderer").mapNotNull(::mood).distinctBy { it.title }
    }

    suspend fun page(item: MusicItem): MusicPage? {
        val id = if (item.kind == "playlist" && !item.id.startsWith("VL")) "VL${item.id}" else item.id
        val sections = browse(id) ?: return null
        val (songs, rest) = sections.partition { it.layout == "list" }
        return MusicPage(kind = item.kind, header = MusicHeader(title = item.title, subtitle = item.subtitle,
            thumbnail = item.thumbnail, artists = item.artists), tracks = songs.flatMap { it.items }, shelves = rest)
    }
}
