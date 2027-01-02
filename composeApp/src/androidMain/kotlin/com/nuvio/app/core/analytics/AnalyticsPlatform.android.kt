package com.nuvio.app.core.analytics

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.nuvio.app.core.build.AppVersionConfig
import java.util.Locale

internal actual object AnalyticsPlatform {
    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences("cinemaos_analytics", Context.MODE_PRIVATE)
    }

    actual val platform: String = "android_phone"
    actual val appVersion: String get() = AppVersionConfig.VERSION_NAME
    actual val os: String = "Android"
    actual val osVersion: String get() = Build.VERSION.RELEASE.orEmpty()
    actual val device: String get() = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim()
    actual val language: String get() = Locale.getDefault().language

    actual fun load(key: String): String? = preferences?.getString(key, null)

    actual fun save(key: String, value: String?) {
        preferences?.edit()?.putString(key, value)?.apply()
    }
}
