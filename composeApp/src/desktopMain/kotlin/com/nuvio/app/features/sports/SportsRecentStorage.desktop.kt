package com.nuvio.app.features.sports

import com.nuvio.app.core.storage.DesktopStorage

internal actual object SportsRecentStorage {
    private const val payloadKey = "sports_recent_payload"
    private val store = DesktopStorage.store("cinemaos_sports")

    actual fun loadPayload(): String? = store.getString(payloadKey)

    actual fun savePayload(payload: String) {
        store.putString(payloadKey, payload)
    }

    actual fun loadExtraPayload(key: String): String? = store.getString(key)

    actual fun saveExtraPayload(key: String, payload: String) {
        store.putString(key, payload)
    }
}
