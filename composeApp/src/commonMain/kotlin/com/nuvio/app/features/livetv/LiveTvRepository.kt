package com.nuvio.app.features.livetv

import com.nuvio.app.core.network.createApiHttpClient
import com.nuvio.app.core.network.readBoundedResponseBody
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.sports.SportsRecentStorage
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Profile-scoped Live TV state. Playlist URLs and parsed channel URLs stay on-device;
 * this repository does not upload them or include them in account sync.
 */
object LiveTvRepository {
    private const val CHANNELS_KEY = "livetv_custom_channels_v1"
    private const val PLAYLISTS_KEY = "livetv_playlists_v1"
    private const val FAVORITES_KEY = "livetv_favorites_v1"
    private const val HISTORY_KEY = "livetv_history_v1"
    private const val DEFAULT_CATALOGUE_URL =
        "https://raw.githubusercontent.com/remRADAR/iPMan/main/public/channels-snapshot.json"
    private const val MAX_HISTORY = 50
    private const val REQUEST_TIMEOUT_MS = 30_000L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var loadedProfileId: Int? = null
    private var customChannels: List<LiveTvChannel> = emptyList()
    private var defaultChannels: List<LiveTvChannel> = emptyList()

    private val _channels = MutableStateFlow<List<LiveTvChannel>>(emptyList())
    val channels: StateFlow<List<LiveTvChannel>> = _channels.asStateFlow()

    private val _playlists = MutableStateFlow<List<LiveTvPlaylist>>(emptyList())
    val playlists: StateFlow<List<LiveTvPlaylist>> = _playlists.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _history = MutableStateFlow<List<LiveTvChannel>>(emptyList())
    val history: StateFlow<List<LiveTvChannel>> = _history.asStateFlow()

    private val _isLoadingCatalogue = MutableStateFlow(false)
    val isLoadingCatalogue: StateFlow<Boolean> = _isLoadingCatalogue.asStateFlow()

    private val _isSyncingPlaylists = MutableStateFlow(false)
    val isSyncingPlaylists: StateFlow<Boolean> = _isSyncingPlaylists.asStateFlow()

    private val _catalogueError = MutableStateFlow<String?>(null)
    val catalogueError: StateFlow<String?> = _catalogueError.asStateFlow()

    private val _catalogueUpdatedAt = MutableStateFlow<Long?>(null)
    val catalogueUpdatedAt: StateFlow<Long?> = _catalogueUpdatedAt.asStateFlow()

    @Serializable
    private data class CatalogueSnapshot(
        val channels: List<LiveTvChannel> = emptyList(),
        val lastUpdated: Long = 0L,
    )

    fun ensureLoaded() {
        val profileId = ProfileRepository.activeProfileId
        if (loadedProfileId == profileId) return
        loadedProfileId = profileId
        customChannels = decode(CHANNELS_KEY, emptyList())
        _playlists.value = decode(PLAYLISTS_KEY, emptyList())
        _favorites.value = decode(FAVORITES_KEY, emptySet())
        _history.value = decode(HISTORY_KEY, emptyList<LiveTvChannel>()).take(MAX_HISTORY)
        publishChannels()
    }

    suspend fun loadDefaultCatalogue(force: Boolean = false): Boolean {
        ensureLoaded()
        if (defaultChannels.isNotEmpty() && !force) return true
        if (_isLoadingCatalogue.value) return false
        _isLoadingCatalogue.value = true
        _catalogueError.value = null
        val client = createApiHttpClient()
        return try {
            val response = withTimeout(REQUEST_TIMEOUT_MS) { client.get(DEFAULT_CATALOGUE_URL) }
            if (response.status.value !in 200..299) {
                throw IllegalStateException("Channel catalogue request failed (${response.status.value}).")
            }
            val body = readBoundedResponseBody(
                channel = response.bodyAsChannel(),
                contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull(),
            )
            val snapshot = json.decodeFromString<CatalogueSnapshot>(body)
            if (snapshot.channels.isEmpty()) {
                throw IllegalStateException("The channel catalogue returned no channels.")
            }
            defaultChannels = snapshot.channels
            _catalogueUpdatedAt.value = snapshot.lastUpdated.takeIf { it > 0L }
            publishChannels()
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _catalogueError.value = error.message ?: "Unable to load the channel catalogue."
            false
        } finally {
            client.close()
            _isLoadingCatalogue.value = false
        }
    }

    fun importPlaylistContent(content: String, name: String): Int {
        ensureLoaded()
        val parsed = M3uPlaylistParser.parse(content)
        if (parsed.isEmpty()) return 0
        return upsertPlaylist(parsed, name, null)
    }

    suspend fun loadPlaylistUrl(url: String, name: String): Int {
        ensureLoaded()
        val normalizedUrl = url.trim()
        val scheme = normalizedUrl.substringBefore("://", "").lowercase()
        val host = normalizedUrl.substringAfter("://", "").substringBefore('/').substringBefore('?').trim()
        require(scheme == "http" || scheme == "https") { "Playlist URL must use HTTP or HTTPS." }
        require(host.isNotBlank() && !normalizedUrl.any { it.isWhitespace() }) { "Enter a valid playlist URL." }

        _isSyncingPlaylists.value = true
        val client = createApiHttpClient()
        try {
            val response = withTimeout(REQUEST_TIMEOUT_MS) { client.get(normalizedUrl) }
            if (response.status.value !in 200..299) {
                throw IllegalStateException("Playlist request failed (${response.status.value}).")
            }
            val body = readBoundedResponseBody(
                channel = response.bodyAsChannel(),
                contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull(),
            )
            val parsed = M3uPlaylistParser.parse(body)
            if (parsed.isEmpty()) throw IllegalStateException("No supported channels were found in that playlist.")
            return upsertPlaylist(parsed, name, normalizedUrl)
        } finally {
            client.close()
            _isSyncingPlaylists.value = false
        }
    }

    suspend fun refreshPlaylist(playlistId: String): Int {
        ensureLoaded()
        val playlist = _playlists.value.firstOrNull { it.id == playlistId } ?: return 0
        val url = playlist.url ?: return 0
        return loadPlaylistUrl(url, playlist.name)
    }

    suspend fun refreshAllPlaylists(): Int {
        ensureLoaded()
        var refreshed = 0
        _playlists.value.filter { it.isActive && !it.url.isNullOrBlank() }.forEach { playlist ->
            try {
                refreshed += refreshPlaylist(playlist.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep the last good playlist data when one remote source is unavailable.
            }
        }
        return refreshed
    }

    fun removePlaylist(playlistId: String) {
        ensureLoaded()
        customChannels = customChannels.filterNot { it.playlistId == playlistId }
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        val remainingIds = customChannels.mapTo(mutableSetOf()) { it.id }
        _favorites.value = _favorites.value.filterTo(mutableSetOf()) { favoriteId ->
            favoriteId in remainingIds || defaultChannels.any { it.id == favoriteId }
        }
        persistCustomState()
        persistFavorites()
        publishChannels()
    }

    fun toggleFavorite(channelId: String) {
        ensureLoaded()
        _favorites.value = if (channelId in _favorites.value) {
            _favorites.value - channelId
        } else {
            _favorites.value + channelId
        }
        persistFavorites()
        publishChannels()
    }

    fun recordPlayed(channel: LiveTvChannel) {
        ensureLoaded()
        _history.value = (listOf(channel) + _history.value.filterNot { it.id == channel.id }).take(MAX_HISTORY)
        persistHistory()
    }

    fun clearHistory() {
        ensureLoaded()
        _history.value = emptyList()
        persistHistory()
    }

    fun clearCustomPlaylists() {
        ensureLoaded()
        customChannels = emptyList()
        _playlists.value = emptyList()
        _favorites.value = _favorites.value.filterTo(mutableSetOf()) { id ->
            defaultChannels.any { it.id == id }
        }
        persistCustomState()
        persistFavorites()
        publishChannels()
    }

    private fun upsertPlaylist(
        parsed: List<LiveTvChannel>,
        name: String,
        url: String?,
    ): Int {
        val cleanName = name.trim().ifBlank { "My Playlist" }
        val identity = url ?: cleanName
        val playlistId = "custom-${identity.hashCode()}"
        val tagged = parsed.distinctBy { it.id }.map { channel ->
            channel.copy(
                id = "$playlistId:${channel.id}",
                playlistId = playlistId,
            )
        }
        val previous = _playlists.value.firstOrNull { it.id == playlistId }
        customChannels = customChannels.filterNot { it.playlistId == playlistId } + tagged
        _playlists.value = (
            _playlists.value.filterNot { it.id == playlistId } +
                LiveTvPlaylist(
                    id = playlistId,
                    name = cleanName,
                    url = url,
                    channelCount = tagged.size,
                    addedAtEpochMs = previous?.addedAtEpochMs ?: 0L,
                    isActive = true,
                )
            ).sortedBy { it.name.lowercase() }
        persistCustomState()
        publishChannels()
        return tagged.size
    }

    private fun publishChannels() {
        _channels.value = (customChannels + defaultChannels)
            .distinctBy { it.id }
            .map { it.copy(isFavorite = it.id in _favorites.value) }
    }

    private inline fun <reified T> decode(key: String, fallback: T): T =
        runCatching {
            SportsRecentStorage.loadExtraPayload(key)?.let { json.decodeFromString<T>(it) } ?: fallback
        }.getOrDefault(fallback)

    private fun persistCustomState() {
        runCatching {
            SportsRecentStorage.saveExtraPayload(CHANNELS_KEY, json.encodeToString(customChannels))
            SportsRecentStorage.saveExtraPayload(PLAYLISTS_KEY, json.encodeToString(_playlists.value))
        }
    }

    private fun persistFavorites() {
        runCatching { SportsRecentStorage.saveExtraPayload(FAVORITES_KEY, json.encodeToString(_favorites.value)) }
    }

    private fun persistHistory() {
        runCatching { SportsRecentStorage.saveExtraPayload(HISTORY_KEY, json.encodeToString(_history.value)) }
    }
}
