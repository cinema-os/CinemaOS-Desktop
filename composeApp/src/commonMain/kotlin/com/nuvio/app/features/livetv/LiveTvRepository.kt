package com.nuvio.app.features.livetv

import com.nuvio.app.core.storage.CinemaPrefs
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Profile-local Live TV state. The repository deliberately uses CinemaOS' existing
 * preference storage so imported playlists, favorites and history survive app restarts.
 */
object LiveTvRepository {
    private const val CHANNELS_KEY = "ipman_live_tv_channels_v1"
    private const val PLAYLISTS_KEY = "ipman_live_tv_playlists_v1"
    private const val FAVORITES_KEY = "ipman_live_tv_favorites_v1"
    private const val HISTORY_KEY = "ipman_live_tv_history_v1"
    private const val MAX_HISTORY = 100

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _channels = MutableStateFlow<List<LiveTvChannel>>(emptyList())
    val channels: StateFlow<List<LiveTvChannel>> = _channels.asStateFlow()

    private val _playlists = MutableStateFlow<List<LiveTvPlaylist>>(emptyList())
    val playlists: StateFlow<List<LiveTvPlaylist>> = _playlists.asStateFlow()

    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteIds: StateFlow<Set<String>> = _favoriteIds.asStateFlow()

    private val _watchHistory = MutableStateFlow<List<String>>(emptyList())
    val watchHistory: StateFlow<List<String>> = _watchHistory.asStateFlow()

    private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        _channels.value = decode(CHANNELS_KEY, emptyList<LiveTvChannel>()).ifEmpty { DefaultLiveTvChannels.channels }
        _playlists.value = decode(PLAYLISTS_KEY, emptyList<LiveTvPlaylist>())
        _favoriteIds.value = decode(FAVORITES_KEY, emptySet<String>())
        _watchHistory.value = decode(HISTORY_KEY, emptyList<String>())
    }

    @Synchronized
    fun onProfileChanged() {
        loaded = false
        _channels.value = emptyList()
        _playlists.value = emptyList()
        _favoriteIds.value = emptySet()
        _watchHistory.value = emptyList()
        ensureLoaded()
    }

    /**
     * Imports a complete M3U/M3U8 document. A playlist is only committed when at
     * least one supported stream is parsed, so malformed imports never erase data.
     */
    @Synchronized
    fun importPlaylist(
        content: String,
        name: String,
        sourceUrl: String? = null,
        addedAtEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        ensureLoaded()
        val cleanName = name.trim().ifBlank { "Imported playlist" }
        val playlistId = "playlist-${stableId(sourceUrl ?: cleanName + addedAtEpochMs)}"
        val parsed = M3uPlaylistParser.parse(content, playlistId)
        if (parsed.isEmpty()) return false

        val nextChannels = (_channels.value.filterNot { it.playlistId == playlistId } + parsed)
            .distinctBy { it.id }
        val playlist = LiveTvPlaylist(
            id = playlistId,
            name = cleanName,
            sourceUrl = sourceUrl?.trim()?.takeIf { it.isNotBlank() },
            channelCount = parsed.size,
            addedAtEpochMs = addedAtEpochMs,
            isActive = true,
        )
        _channels.value = nextChannels
        _playlists.value = (_playlists.value.filterNot { it.id == playlistId } + playlist)
            .sortedByDescending { it.addedAtEpochMs }
        persist()
        return true
    }

    /** Fetches and imports a remote M3U/M3U8 URL using the current platform's native Ktor engine. */
    suspend fun importPlaylistFromUrl(url: String, name: String): Boolean {
        val normalizedUrl = url.trim()
        if (!normalizedUrl.startsWith("https://", ignoreCase = true) &&
            !normalizedUrl.startsWith("http://", ignoreCase = true)
        ) return false

        val client = HttpClient {
            expectSuccess = true
            install(HttpTimeout) {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 25_000
            }
        }
        return try {
            val response = client.get(normalizedUrl)
            val body = response.bodyAsText()
            if (body.isBlank() || body.length > 25_000_000) {
                false
            } else {
                importPlaylist(body, name, normalizedUrl)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            client.close()
        }
    }

    @Synchronized
    fun removePlaylist(playlistId: String) {
        ensureLoaded()
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        val removedIds = _channels.value.filter { it.playlistId == playlistId }.map { it.id }.toSet()
        _channels.value = _channels.value.filterNot { it.playlistId == playlistId }
        _favoriteIds.value = _favoriteIds.value - removedIds
        _watchHistory.value = _watchHistory.value.filterNot { it in removedIds }
        persist()
    }

    @Synchronized
    fun toggleFavorite(channelId: String) {
        ensureLoaded()
        _favoriteIds.value = if (channelId in _favoriteIds.value) {
            _favoriteIds.value - channelId
        } else {
            _favoriteIds.value + channelId
        }
        persist()
    }

    @Synchronized
    fun recordPlayback(channelId: String) {
        ensureLoaded()
        if (_channels.value.none { it.id == channelId }) return
        _watchHistory.value = (listOf(channelId) + _watchHistory.value.filterNot { it == channelId })
            .take(MAX_HISTORY)
        persist()
    }

    fun categories(): List<LiveTvCategory> {
        ensureLoaded()
        return _channels.value.groupingBy { it.group.ifBlank { "Popular" } }
            .eachCount()
            .map { (name, count) ->
                LiveTvCategory(
                    id = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "-").trim('-'),
                    name = name,
                    count = count,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun filterChannels(
        query: String = "",
        category: String? = null,
        country: String? = null,
        language: String? = null,
        quality: String? = null,
        favoritesOnly: Boolean = false,
    ): List<LiveTvChannel> {
        ensureLoaded()
        val needle = query.trim().lowercase()
        return _channels.value.filter { channel ->
            (needle.isBlank() || listOf(channel.name, channel.group, channel.country.orEmpty(),
                channel.language, channel.network.orEmpty()).any { it.lowercase().contains(needle) }) &&
                (category.isNullOrBlank() || channel.group.equals(category, ignoreCase = true)) &&
                (country.isNullOrBlank() || channel.country.equals(country, ignoreCase = true)) &&
                (language.isNullOrBlank() || channel.language.equals(language, ignoreCase = true)) &&
                (quality.isNullOrBlank() || channel.quality.equals(quality, ignoreCase = true)) &&
                (!favoritesOnly || channel.id in _favoriteIds.value)
        }
    }

    private fun persist() {
        CinemaPrefs.putString(scopedKey(CHANNELS_KEY), json.encodeToString(_channels.value))
        CinemaPrefs.putString(scopedKey(PLAYLISTS_KEY), json.encodeToString(_playlists.value))
        CinemaPrefs.putString(scopedKey(FAVORITES_KEY), json.encodeToString(_favoriteIds.value))
        CinemaPrefs.putString(scopedKey(HISTORY_KEY), json.encodeToString(_watchHistory.value))
    }

    private inline fun <reified T> decode(key: String, fallback: T): T {
        val payload = CinemaPrefs.getString(scopedKey(key))?.takeIf { it.isNotBlank() } ?: return fallback
        return runCatching { json.decodeFromString<T>(payload) }.getOrDefault(fallback)
    }

    private fun scopedKey(key: String): String = "profile_${ProfileRepository.activeProfileId}_$key"

    private fun stableId(value: String): String {
        var hash = 0
        value.forEach { hash = (hash shl 5) - hash + it.code }
        val safe = if (hash == Int.MIN_VALUE) Int.MAX_VALUE else kotlin.math.abs(hash)
        return safe.toString(36)
    }
}
