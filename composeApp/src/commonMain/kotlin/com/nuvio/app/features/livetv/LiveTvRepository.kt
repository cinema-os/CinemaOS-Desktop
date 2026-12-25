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
    }
}
