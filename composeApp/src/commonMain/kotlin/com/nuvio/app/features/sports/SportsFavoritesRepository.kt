package com.nuvio.app.features.sports

import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SportsFavoriteEntry(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val logo: String? = null,
)

/** Live TV channels the user starred, per profile, newest first. */
object SportsFavoritesRepository {
    private const val MAX_ENTRIES = 200
    private const val STORAGE_KEY = "sports_favorites_payload"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _entries = MutableStateFlow<List<SportsFavoriteEntry>>(emptyList())
    val entries: StateFlow<List<SportsFavoriteEntry>> = _entries.asStateFlow()
    private var hasLoaded = false

    fun ensureLoaded() {
        if (!hasLoaded) loadFromDisk()
    }

    fun onProfileChanged() = loadFromDisk()

    fun isFavorite(id: String, type: String): Boolean =
        _entries.value.any { it.id == id && it.type == type }

    fun toggle(item: MetaPreview) {
        ensureLoaded()
        if (isFavorite(item.id, item.type)) {
            update(_entries.value.filterNot { it.id == item.id && it.type == item.type })
        } else {
            val entry = SportsFavoriteEntry(
                id = item.id,
                type = item.type,
                name = item.name,
                poster = item.poster?.takeIf { it.isNotBlank() },
                logo = item.logo?.takeIf { it.isNotBlank() },
            )
            update((listOf(entry) + _entries.value).take(MAX_ENTRIES))
        }
    }

    private fun update(list: List<SportsFavoriteEntry>) {
        _entries.value = list
        runCatching { SportsRecentStorage.saveExtraPayload(STORAGE_KEY, json.encodeToString(list)) }
    }

    private fun loadFromDisk() {
        hasLoaded = true
        _entries.value = runCatching {
            SportsRecentStorage.loadExtraPayload(STORAGE_KEY)
                ?.let { json.decodeFromString<List<SportsFavoriteEntry>>(it) }
                ?.take(MAX_ENTRIES)
        }.getOrNull().orEmpty()
    }
}

internal fun SportsFavoriteEntry.toMetaPreview(): MetaPreview =
    MetaPreview(id = id, type = type, name = name, poster = poster ?: logo, logo = logo)
