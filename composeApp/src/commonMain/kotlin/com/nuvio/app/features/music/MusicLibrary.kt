package com.nuvio.app.features.music

import com.nuvio.app.features.sports.SportsRecentStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// The listener's own music library — liked songs, playlists they make, albums/artists/playlists
// they save, and what they recently played. Kept per profile on this device, through the same
// storage the Live TV feature uses. The catalogue and playback never touch this; it is all local.

@Serializable
data class LikedSong(val track: MusicItem, val addedAt: Long = 0)

@Serializable
data class MyPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val isPublic: Boolean = true,
    val cover: String? = null,
    val tracks: List<MusicItem> = emptyList(),
    val updatedAt: Long = 0,
) {
    /** Up to four covers for a mosaic when no explicit cover is set. */
    val covers: List<String> get() = tracks.mapNotNull { it.thumbnail }.distinct().take(4)
}

/** A saved album, artist or playlist from YouTube Music (opened by its browse id). */
@Serializable
data class SavedRef(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnail: String? = null,
    val savedAt: Long = 0,
)

@Serializable
private data class LibrarySnapshot(
    val likes: List<LikedSong> = emptyList(),
    val playlists: List<MyPlaylist> = emptyList(),
    val saved: List<SavedRef> = emptyList(),
    val history: List<LikedSong> = emptyList(),
)

object MusicLibrary {
    private const val STORAGE_KEY = "music_library_payload"
    private const val MAX_HISTORY = 120
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _likes = MutableStateFlow<List<LikedSong>>(emptyList())
    val likes: StateFlow<List<LikedSong>> = _likes.asStateFlow()

    private val _playlists = MutableStateFlow<List<MyPlaylist>>(emptyList())
    val playlists: StateFlow<List<MyPlaylist>> = _playlists.asStateFlow()

    private val _saved = MutableStateFlow<List<SavedRef>>(emptyList())
    val saved: StateFlow<List<SavedRef>> = _saved.asStateFlow()

    private val _history = MutableStateFlow<List<LikedSong>>(emptyList())
    val history: StateFlow<List<LikedSong>> = _history.asStateFlow()

    private var hasLoaded = false

    fun ensureLoaded() {
        if (!hasLoaded) loadFromDisk()
    }

    fun onProfileChanged() = loadFromDisk()

    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    // ── likes ──────────────────────────────────────────────────────────────
    fun isLiked(id: String): Boolean = _likes.value.any { it.track.id == id }

    fun setLiked(track: MusicItem, liked: Boolean) {
        ensureLoaded()
        val without = _likes.value.filterNot { it.track.id == track.id }
        _likes.value = if (liked) listOf(LikedSong(track, now())) + without else without
        save()
    }

    fun toggleLike(track: MusicItem) = setLiked(track, !isLiked(track.id))

    // ── history ────────────────────────────────────────────────────────────
    fun remember(track: MusicItem) {
        ensureLoaded()
        _history.value = (listOf(LikedSong(track, now())) +
            _history.value.filterNot { it.track.id == track.id }).take(MAX_HISTORY)
        save()
    }

    fun clearHistory() {
        ensureLoaded()
        _history.value = emptyList()
        save()
    }

    // ── playlists ──────────────────────────────────────────────────────────
    fun playlist(id: String): MyPlaylist? = _playlists.value.firstOrNull { it.id == id }

    fun createPlaylist(
        name: String,
        description: String = "",
        isPublic: Boolean = true,
        tracks: List<MusicItem> = emptyList(),
    ): String {
        ensureLoaded()
        val id = "pl_${now()}_${(0..9999).random()}"
        _playlists.value = listOf(
            MyPlaylist(id, name.ifBlank { "New playlist" }, description, isPublic, tracks = tracks, updatedAt = now()),
        ) + _playlists.value
        save()
        return id
    }

    fun editPlaylist(id: String, name: String, description: String, isPublic: Boolean) {
        update(id) { it.copy(name = name.ifBlank { it.name }, description = description, isPublic = isPublic, updatedAt = now()) }
    }

    fun deletePlaylist(id: String) {
        ensureLoaded()
        _playlists.value = _playlists.value.filterNot { it.id == id }
        save()
    }

    /** Adds [tracks] not already in the playlist; returns how many were new. */
    fun addToPlaylist(id: String, tracks: List<MusicItem>): Int {
        var added = 0
        update(id) { p ->
            val have = p.tracks.map { it.id }.toMutableSet()
            val extra = tracks.filter { it.isPlayable && have.add(it.id) }
            added = extra.size
            p.copy(tracks = p.tracks + extra, updatedAt = now())
        }
        return added
    }

    fun removeFromPlaylist(id: String, index: Int) =
        update(id) { p -> p.copy(tracks = p.tracks.filterIndexed { i, _ -> i != index }, updatedAt = now()) }

    fun reorderPlaylist(id: String, from: Int, to: Int) = update(id) { p ->
        val list = p.tracks.toMutableList()
        if (from in list.indices && to in list.indices) list.add(to, list.removeAt(from))
        p.copy(tracks = list, updatedAt = now())
    }

    private fun update(id: String, change: (MyPlaylist) -> MyPlaylist) {
        ensureLoaded()
        _playlists.value = _playlists.value.map { if (it.id == id) change(it) else it }
        save()
    }

    // ── saved albums / artists / playlists ───────────────────────────────────
    fun isSaved(id: String): Boolean = _saved.value.any { it.id == id }

    fun toggleSaved(ref: SavedRef) {
        ensureLoaded()
        _saved.value = if (isSaved(ref.id)) _saved.value.filterNot { it.id == ref.id }
        else listOf(ref.copy(savedAt = now())) + _saved.value
        save()
    }

    fun savedOf(kind: String): List<SavedRef> = _saved.value.filter { it.kind == kind }

    // ── persistence ──────────────────────────────────────────────────────────
    private fun save() {
        val snapshot = LibrarySnapshot(_likes.value, _playlists.value, _saved.value, _history.value)
        runCatching { SportsRecentStorage.saveExtraPayload(STORAGE_KEY, json.encodeToString(snapshot)) }
    }

    private fun loadFromDisk() {
        hasLoaded = true
        val snapshot = runCatching {
            SportsRecentStorage.loadExtraPayload(STORAGE_KEY)?.let { json.decodeFromString<LibrarySnapshot>(it) }
        }.getOrNull() ?: LibrarySnapshot()
        _likes.value = snapshot.likes
        _playlists.value = snapshot.playlists
        _saved.value = snapshot.saved
        _history.value = snapshot.history
    }
}
