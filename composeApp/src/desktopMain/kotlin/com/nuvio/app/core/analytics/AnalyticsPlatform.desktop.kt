package com.nuvio.app.core.analytics

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.storage.DesktopStorage
import java.util.Locale

internal actual object AnalyticsPlatform {
    private val store get() = DesktopStorage.store("cinemaos_analytics")
    private val systemName = System.getProperty("os.name").orEmpty()
    private val isWindowsSystem = systemName.startsWith("Windows")

    actual val platform: String = "desktop"
    actual val appVersion: String get() = AppVersionConfig.DESKTOP_VERSION_NAME
    actual val os: String = when {
        isWindowsSystem -> "Windows"
        systemName.startsWith("Mac") -> "macOS"
        else -> systemName
    }
    // Java calls Windows 11 "Windows 11", version "10.0".
    actual val osVersion: String =
        if (isWindowsSystem) systemName.removePrefix("Windows").trim() else System.getProperty("os.version").orEmpty()
    actual val device: String = System.getProperty("os.arch").orEmpty()
    actual val language: String get() = Locale.getDefault().language

    actual fun load(key: String): String? = store.getString(key)

    actual fun save(key: String, value: String?) {
        if (value == null) store.remove(key) else store.putString(key, value)
    }
}
