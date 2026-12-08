package com.nuvio.app.features.cinemaos

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Android host of the shared CinemaOS account service (Keystore-backed session, SharedPreferences queue). */
class AndroidCinemaOsAccountService(context: Context) :
    JvmCinemaOsAccountService(AndroidCinemaOsPlatform(context.applicationContext))

private class AndroidCinemaOsPlatform(private val context: Context) : CinemaOsPlatform {
    override val deviceName: String = "CinemaOS Mobile"
    override val sessionStore: CinemaOsSessionStore = CinemaOsAccountStore(context)
    override val syncPrefs: CinemaOsPrefs = SharedPrefsAdapter(
        context.getSharedPreferences("cinemaos_sync", Context.MODE_PRIVATE),
    )

    override fun logWarning(tag: String, message: String, error: Throwable?) {
        if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
    }

    override fun qrCode(content: String): ImageBitmap? {
        val size = 512
        val pixels = cinemaOsQrPixels(content, size) ?: return null
        return runCatching {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
}

private class SharedPrefsAdapter(private val prefs: SharedPreferences) : CinemaOsPrefs {
    override fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)

    override fun edit(): CinemaOsPrefsEditor = object : CinemaOsPrefsEditor {
        private val editor = prefs.edit()

        override fun putString(key: String, value: String?) = apply { editor.putString(key, value) }

        override fun putLong(key: String, value: Long) = apply { editor.putLong(key, value) }

        override fun remove(key: String) = apply { editor.remove(key) }

        override fun apply() = editor.apply()
    }
}
