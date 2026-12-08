package com.nuvio.app.core.storage

internal actual object CinemaPrefs {
    private val store = DesktopStorage.store("cinemaos_prefs")

    actual fun getBoolean(key: String, default: Boolean): Boolean = store.getBoolean(key) ?: default

    actual fun putBoolean(key: String, value: Boolean) {
        store.putBoolean(key, value)
    }

    actual fun getString(key: String): String? = store.getString(key)

    actual fun putString(key: String, value: String) {
        store.putString(key, value)
    }
}
