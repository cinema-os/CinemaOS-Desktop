package com.nuvio.app.features.sports

import com.nuvio.app.features.addons.httpGetText
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64

/** Id prefix of channels from the user's own playlists: played live, never recorded or synced. */
const val USER_IPTV_ID_PREFIX = "user_iptv_"

/** A playlist the user added: an M3U link, or an Xtream Codes login they own. Kept on this device only. */
@Serializable
data class UserPlaylist(
    val id: String,
    val name: String,
    val kind: Kind,
    /** M3U playlist link. */
    val url: String = "",
    /** Xtream server address, such as http://example.com:8080. */
    val server: String = "",
    val username: String = "",
    val password: String = "",
) {
    enum class Kind { M3u, Xtream }
}

/** One live channel from a user playlist. */
data class UserIptvChannel(
    val id: String,
    val name: String,
    val logo: String?,
    val group: String?,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** Xtream stream id, used for the now/next guide. */
    val xtreamStreamId: Int? = null,
)

/** One programme from an Xtream short EPG. */
data class UserIptvProgramme(val title: String, val startMs: Long?, val endMs: Long?)

object UserPlaylistRepository {
    private const val STORAGE_KEY = "sports_user_playlists_payload"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()
    private var hasLoaded = false
    private val channelCache = mutableMapOf<String, List<UserIptvChannel>>()

    fun ensureLoaded() {
        if (!hasLoaded) loadFromDisk()
    }

    fun onProfileChanged() {
        channelCache.clear()
        loadFromDisk()
    }

    fun add(playlist: UserPlaylist) {
        ensureLoaded()
        update(_playlists.value.filterNot { it.id == playlist.id } + playlist)
    }

    fun remove(id: String) {
        ensureLoaded()
        channelCache.remove(id)
        update(_playlists.value.filterNot { it.id == id })
    }

    /** Live channels of [playlist]; cached for the session unless [forceRefresh]. */
    suspend fun channels(playlist: UserPlaylist, forceRefresh: Boolean = false): List<UserIptvChannel> {
        if (!forceRefresh) channelCache[playlist.id]?.let { return it }
        val channels = withContext(Dispatchers.Default) {
            when (playlist.kind) {
                UserPlaylist.Kind.M3u -> parseM3u(httpGetText(playlist.url.trim()))
                UserPlaylist.Kind.Xtream -> loadXtreamChannels(playlist)
            }
        }
        channelCache[playlist.id] = channels
        return channels
    }

    /** Now and next for an Xtream channel, or an empty list when the server has no guide. */
    suspend fun guide(playlist: UserPlaylist, channel: UserIptvChannel): List<UserIptvProgramme> {
        val streamId = channel.xtreamStreamId ?: return emptyList()
        if (playlist.kind != UserPlaylist.Kind.Xtream) return emptyList()
        return withContext(Dispatchers.Default) {
            val body = httpGetText(xtreamApiUrl(playlist, "get_short_epg") + "&stream_id=$streamId&limit=2")
            parseXtreamShortEpg(body)
        }
    }

    private suspend fun loadXtreamChannels(playlist: UserPlaylist): List<UserIptvChannel> {
        val categories = runCatching {
            parseXtreamCategories(httpGetText(xtreamApiUrl(playlist, "get_live_categories")))
        }.getOrDefault(emptyMap())
        val streams = httpGetText(xtreamApiUrl(playlist, "get_live_streams"))
        return parseXtreamLiveStreams(streams, playlist, categories)
    }

    private fun update(list: List<UserPlaylist>) {
        _playlists.value = list
        runCatching { SportsRecentStorage.saveExtraPayload(STORAGE_KEY, json.encodeToString(list)) }
    }

    private fun loadFromDisk() {
        hasLoaded = true
        _playlists.value = runCatching {
            SportsRecentStorage.loadExtraPayload(STORAGE_KEY)?.let { json.decodeFromString<List<UserPlaylist>>(it) }
        }.getOrNull().orEmpty()
    }
}

internal fun normalizedXtreamServer(server: String): String {
    val trimmed = server.trim().trimEnd('/')
    return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
    } else {
        "http://$trimmed"
    }
}

internal fun xtreamApiUrl(playlist: UserPlaylist, action: String): String =
    normalizedXtreamServer(playlist.server) + "/player_api.php?username=" +
        playlist.username.encodeURLParameter() + "&password=" + playlist.password.encodeURLParameter() +
        "&action=" + action

private val EXTINF_ATTRIBUTE = Regex("([a-zA-Z0-9_-]+)=\"([^\"]*)\"")

/**
 * Reads an M3U/M3U8 playlist: `#EXTINF` names, `tvg-logo`, `group-title` and `tvg-id`, plus headers from
 * `#EXTVLCOPT:http-user-agent`/`http-referrer` and `#EXTHTTP:{json}`. Entries that are not http(s) links are skipped.
 */
internal fun parseM3u(text: String): List<UserIptvChannel> {
    val channels = mutableListOf<UserIptvChannel>()
    var name: String? = null
    var attributes: Map<String, String> = emptyMap()
    val headers = mutableMapOf<String, String>()
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                attributes = EXTINF_ATTRIBUTE.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                name = line.substringAfterLast(',', "").trim().ifEmpty { attributes["tvg-name"] }
                headers.clear()
            }
            line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                val option = line.substringAfter(':')
                val key = option.substringBefore('=').trim().lowercase()
                val value = option.substringAfter('=', "").trim()
                when (key) {
                    "http-user-agent" -> headers["User-Agent"] = value
                    "http-referrer", "http-referer" -> headers["Referer"] = value
                    "http-origin" -> headers["Origin"] = value
                }
            }
            line.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                runCatching {
                    (Json.parseToJsonElement(line.substringAfter(':')) as? JsonObject)?.forEach { (key, value) ->
                        value.jsonPrimitive.contentOrNull?.let { headers[key] = it }
                    }
                }
            }
            line.startsWith("#") -> Unit
            line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
                val channelName = name?.takeIf { it.isNotBlank() } ?: line.substringAfterLast('/').substringBefore('?')
                channels += UserIptvChannel(
                    id = attributes["tvg-id"]?.takeIf { it.isNotBlank() }?.let { "$it|${channels.size}" } ?: "m3u|${channels.size}",
                    name = channelName,
                    logo = attributes["tvg-logo"]?.takeIf { it.startsWith("http", ignoreCase = true) },
                    group = attributes["group-title"]?.takeIf { it.isNotBlank() },
                    url = line,
                    headers = headers.toMap(),
                )
                name = null
                attributes = emptyMap()
                headers.clear()
            }
            else -> Unit
        }
    }
    return channels
}

private fun JsonObject.str(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }

internal fun parseXtreamCategories(body: String): Map<String, String> =
    (Json.parseToJsonElement(body) as? JsonArray).orEmpty().mapNotNull { element ->
        val category = element as? JsonObject ?: return@mapNotNull null
        val id = category.str("category_id") ?: return@mapNotNull null
        id to (category.str("category_name") ?: return@mapNotNull null)
    }.toMap()

internal fun parseXtreamLiveStreams(
    body: String,
    playlist: UserPlaylist,
    categories: Map<String, String>,
): List<UserIptvChannel> {
    val server = normalizedXtreamServer(playlist.server)
    val user = playlist.username.encodeURLParameter()
    val pass = playlist.password.encodeURLParameter()
    return (Json.parseToJsonElement(body) as? JsonArray).orEmpty().mapNotNull { element ->
        val stream = element as? JsonObject ?: return@mapNotNull null
        val streamId = stream.str("stream_id")?.toIntOrNull() ?: return@mapNotNull null
        UserIptvChannel(
            id = "xtream|$streamId",
            name = stream.str("name") ?: "Channel $streamId",
            logo = stream.str("stream_icon")?.takeIf { it.startsWith("http", ignoreCase = true) },
            group = stream.str("category_id")?.let { categories[it] },
            url = "$server/live/$user/$pass/$streamId.m3u8",
            xtreamStreamId = streamId,
        )
    }
}

internal fun parseXtreamShortEpg(body: String): List<UserIptvProgramme> {
    val listings = (Json.parseToJsonElement(body) as? JsonObject)?.get("epg_listings") as? JsonArray ?: return emptyList()
    return listings.mapNotNull { element ->
        val listing = element as? JsonObject ?: return@mapNotNull null
        val rawTitle = listing.str("title") ?: return@mapNotNull null
        val title = runCatching { Base64.decode(rawTitle).decodeToString() }.getOrDefault(rawTitle)
        UserIptvProgramme(
            title = title.trim(),
            startMs = listing.str("start_timestamp")?.toLongOrNull()?.times(1000),
            endMs = listing.str("stop_timestamp")?.toLongOrNull()?.times(1000),
        )
    }
}
