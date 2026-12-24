package com.nuvio.app.features.sports

internal expect object SportsRecentStorage {
    fun loadPayload(): String?
    fun savePayload(payload: String)
    /** Other Live TV data (favourites, the user's own playlists), stored per profile under [key]. */
    fun loadExtraPayload(key: String): String?
    fun saveExtraPayload(key: String, payload: String)
}
