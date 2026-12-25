package com.nuvio.app.features.livetv

import com.nuvio.app.core.storage.CinemaPrefs
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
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
 * Profile-local Live TV state. The repository deliberately uses CinemaOS' existing
 * preference storage so imported playlists, favorites and history survive app restarts.
 */
object LiveTvRepository {
    private const val CHANNELS_KEY = "ipman_live_tv_channels_v1"
    private const val PLAYLISTS_KEY = "ipman_live_tv_playlists_v1"
    private const val FAVORITES_KEY = "ipman_live_tv_favorites_v1"
    private const val HISTORY_KEY = "ipman_live_tv_history_v1"
    private const val SNAPSHOT_LAST_UPDATED_KEY = "ipman_live_tv_snapshot_last_updated_v1"
    private const val SNAPSHOT_URL = "https://raw.githubusercontent.com/remRADAR/iPMan/main/public/channels-snapshot.json"
    private const val SNAPSHOT_REFRESH_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val MAX_HISTORY = 100

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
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

    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteIds: StateFlow<Set<String>> = _favoriteIds.asStateFlow()

    private val _watchHistory = MutableStateFlow<List<String>>(emptyList())
    val watchHistory: StateFlow<List<String>> = _watchHistory.asStateFlow()

    private var loaded = false

        fun ensureLoaded() {
        if (loaded) return
        loaded = true
        _channels.value = decode(CHANNELS_KEY, emptyList<LiveTvChannel>()).ifEmpty { DefaultLiveTvChannels.channels }
        _playlists.value = decode(PLAYLISTS_KEY, emptyList<LiveTvPlaylist>())
        _favoriteIds.value = decode(FAVORITES_KEY, emptySet<String>())
        _watchHistory.value = decode(HISTORY_KEY, emptyList<String>())
    }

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
        suspend fun importPlaylist(
        content: String,
        name: String,
        sourceUrl: String? = null,
        addedAtEpochMs: Long = kotlin.time.Clock.System.now().toEpochMilliseconds(),
    ): Boolean {
        ensureLoaded()
        val cleanName = name.trim().ifBlank { "Imported playlist" }
        val playlistId = "playlist-${stableId(sourceUrl ?: cleanName + addedAtEpochMs)}"
        val parsed = withContext(Dispatchers.Default) { M3uPlaylistParser.parse(content, playlistId) }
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
        persistChannels()
        persistPlaylists()
        return true
    }

    /**
     * Refreshes the native catalogue from iPMan's published channel snapshot.
     * The source dataset is ~2 MB and contains the full channel directory, including
     * verified-live/offline annotations. A successful snapshot is cached per profile.
     */
    suspend fun syncChannelSnapshot(force: Boolean = false): Boolean {
        ensureLoaded()
        val previousSync = CinemaPrefs.getString(scopedKey(SNAPSHOT_LAST_UPDATED_KEY))
            ?.toLongOrNull() ?: 0L
        if (!force && kotlin.time.Clock.System.now().toEpochMilliseconds() - previousSync < SNAPSHOT_REFRESH_INTERVAL_MS) {
            return false
        }

        val client = HttpClient {
            expectSuccess = true
            install(HttpTimeout) {
                requestTimeoutMillis = 45_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 45_000
            }
        }
        return try {
            val body = client.get(SNAPSHOT_URL).bodyAsText()
            if (body.isBlank() || body.length > 20_000_000) return false
            // Decode and normalize the large channel directory away from the UI dispatcher.
            val snapshot = withContext(Dispatchers.Default) {
                json.decodeFromString<LiveTvChannelSnapshot>(body)
            }
            if (snapshot.channels.isEmpty()) return false

            val verified = snapshot.verifiedLiveChannelIds.toSet()
            val offline = snapshot.offlineChannelIds.toSet()
            val favorites = _favoriteIds.value
            val snapshotChannels = withContext(Dispatchers.Default) {
                snapshot.channels.map { item ->
                LiveTvChannel(
                    id = item.id,
                    name = item.name,
                    streamUrl = item.url,
                    group = item.group,
                    logoUrl = item.logo,
                    country = item.country,
                    language = item.language ?: "English",
                    quality = item.quality ?: "HD",
                    isFavorite = item.id in favorites,
                    featured = item.featured,
                    description = item.description,
                    backdropUrl = item.backdrop,
                    website = item.website,
                    network = item.network,
                    isOffline = item.id in offline,
                    isVerifiedLive = item.id in verified,
                )
                }
            }
            val importedChannels = _channels.value.filter { it.playlistId != null }
            _channels.value = (snapshotChannels + importedChannels).distinctBy { it.id }
            CinemaPrefs.putString(scopedKey(SNAPSHOT_LAST_UPDATED_KEY), kotlin.time.Clock.System.now().toEpochMilliseconds().toString())
            persistChannels()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            client.close()
        }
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

        fun removePlaylist(playlistId: String) {
        ensureLoaded()
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        val removedIds = _channels.value.filter { it.playlistId == playlistId }.map { it.id }.toSet()
        _channels.value = _channels.value.filterNot { it.playlistId == playlistId }
        _favoriteIds.value = _favoriteIds.value - removedIds
        _watchHistory.value = _watchHistory.value.filterNot { it in removedIds }
        persistChannels()
        persistPlaylists()
        persistFavorites()
        persistHistory()
    }

        fun toggleFavorite(channelId: String) {
        ensureLoaded()
        _favoriteIds.value = if (channelId in _favoriteIds.value) {
            _favoriteIds.value - channelId
        } else {
            _favoriteIds.value + channelId
        }
        persistFavorites()
    }

        fun recordPlayback(channelId: String) {
        ensureLoaded()
        if (_channels.value.none { it.id == channelId }) return
        _watchHistory.value = (listOf(channelId) + _watchHistory.value.filterNot { it == channelId })
            .take(MAX_HISTORY)
        persistHistory()
    }

    fun categories(): List<LiveTvCategory> {
        ensureLoaded()
        val counts = mutableMapOf<String, Int>()
        _channels.value.forEach { channel ->
            splitCategories(channel.group).forEach { category ->
                counts[category] = (counts[category] ?: 0) + 1
            }
        }
        return counts.map { (name, count) ->
            LiveTvCategory(
                id = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "-").trim('-'),
                name = name,
                count = count,
            )
        }.sortedWith(compareByDescending<LiveTvCategory> { it.count }.thenBy { it.name.lowercase() })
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
        val normalizedCountry = country?.let(::normalizeCountry)
        val normalizedLanguage = language?.let(::normalizeLanguage)
        return _channels.value.filter { channel ->
            (needle.isBlank() || listOf(channel.name, channel.group, channel.country.orEmpty(),
                channel.language, channel.network.orEmpty()).any { it.lowercase().contains(needle) }) &&
                (category.isNullOrBlank() || splitCategories(channel.group).any { it.equals(category, ignoreCase = true) }) &&
                (normalizedCountry == null || normalizeCountry(channel.country.orEmpty()) == normalizedCountry) &&
                (normalizedLanguage == null || channel.language.split(Regex("[;,/]"))
                    .map(::normalizeLanguage).any { it.equals(normalizedLanguage, ignoreCase = true) }) &&
                (quality.isNullOrBlank() || channel.quality.equals(quality, ignoreCase = true)) &&
                (!favoritesOnly || channel.id in _favoriteIds.value)
        }.sortedWith(
            compareBy<LiveTvChannel> { it.isOffline }
                .thenByDescending { it.isVerifiedLive }
                .thenByDescending { it.logoUrl?.isNotBlank() == true && it.backdropUrl?.isNotBlank() == true }
                .thenByDescending { it.logoUrl?.isNotBlank() == true }
                .thenByDescending { it.featured }
                .thenBy { it.name.lowercase() },
        )
    }

    private fun splitCategories(raw: String): List<String> {
        val values = raw.split(Regex("[;,/]"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return values.ifEmpty { listOf("Popular") }.distinctBy { it.lowercase() }
    }

    private fun normalizeCountry(raw: String): String {
        val value = raw.trim()
        return when (value.lowercase()) {
            "us", "usa", "united states of america" -> "United States"
            "uk", "gb", "great britain" -> "United Kingdom"
            "uae" -> "United Arab Emirates"
            else -> value
        }
    }

    private fun normalizeLanguage(raw: String): String {
        val value = raw.trim()
        val key = value.lowercase()
        return when (key) {
            "eng", "en" -> "English"
            "urd", "ur" -> "Urdu"
            "hin", "hi" -> "Hindi"
            "ara", "ar" -> "Arabic"
            "fra", "fre", "fr" -> "French"
            "deu", "ger", "de" -> "German"
            "spa", "es" -> "Spanish"
            "ita", "it" -> "Italian"
            "por", "pt" -> "Portuguese"
            "tur", "tr" -> "Turkish"
            "rus", "ru" -> "Russian"
            "zho", "chi", "zh" -> "Chinese"
            "jpn", "ja" -> "Japanese"
            "kor", "ko" -> "Korean"
            "ben", "bn" -> "Bengali"
            "pan", "pa" -> "Punjabi"
            else -> value
        }
    }

    // Keep the large channel catalogue out of hot-path preference writes. Playback and
    // favourites update only their small state records, avoiding multi-megabyte re-encoding.
    private fun persistChannels() {
        CinemaPrefs.putString(scopedKey(CHANNELS_KEY), json.encodeToString(_channels.value))
    }

    private fun persistPlaylists() {
        CinemaPrefs.putString(scopedKey(PLAYLISTS_KEY), json.encodeToString(_playlists.value))
    }

    private fun persistFavorites() {
        CinemaPrefs.putString(scopedKey(FAVORITES_KEY), json.encodeToString(_favoriteIds.value))
    }

    private fun persistHistory() {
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
