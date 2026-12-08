package com.nuvio.app.features.cinemaos

import androidx.compose.ui.graphics.ImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

internal data class CinemaOsStoredSession(
    val label: String,
    val uid: String,
    val refreshToken: String,
    val idToken: String,
    val idTokenExpiresAtMs: Long,
    val displayName: String? = null,
)

/** Where the signed-in CinemaOS session is kept (encrypted by the platform). */
internal interface CinemaOsSessionStore {
    fun load(): CinemaOsStoredSession?
    fun save(session: CinemaOsStoredSession)
    fun clear()
}

/** Plain key-value storage for the sync queue and bookkeeping. */
internal interface CinemaOsPrefs {
    fun getString(key: String, default: String?): String?
    fun getLong(key: String, default: Long): Long
    fun edit(): CinemaOsPrefsEditor
}

internal interface CinemaOsPrefsEditor {
    fun putString(key: String, value: String?): CinemaOsPrefsEditor
    fun putLong(key: String, value: Long): CinemaOsPrefsEditor
    fun remove(key: String): CinemaOsPrefsEditor
    fun apply()
}

/** The few things [JvmCinemaOsAccountService] needs from the host platform. */
internal interface CinemaOsPlatform {
    /** Sent to the website as the device name on the device-login screen. */
    val deviceName: String
    val sessionStore: CinemaOsSessionStore
    val syncPrefs: CinemaOsPrefs
    fun logWarning(tag: String, message: String, error: Throwable?)

    /** QR code image for [content], or null when it cannot be drawn. */
    fun qrCode(content: String): ImageBitmap?
}

/** Black-on-white ARGB pixels (size x size) of a QR code, shared by the platform bitmap builders. */
internal fun cinemaOsQrPixels(content: String, size: Int = 512): IntArray? = runCatching {
    val matrix = QRCodeWriter().encode(
        content,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(EncodeHintType.MARGIN to 2),
    )
    IntArray(size * size) { index ->
        if (matrix.get(index % size, index / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
}.getOrNull()
