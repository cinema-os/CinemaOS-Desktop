package com.nuvio.app.features.cinemaos

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.DesktopStorage
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Desktop host of the shared CinemaOS account service: the session is stored AES-GCM encrypted in
 * the app data folder, and the sync queue in the app's plain preference files.
 */
class DesktopCinemaOsAccountService : JvmCinemaOsAccountService(DesktopCinemaOsPlatform())

private class DesktopCinemaOsPlatform : CinemaOsPlatform {
    private val log = Logger.withTag("CinemaOsAccount")

    override val deviceName: String = "CinemaOS Desktop"
    override val sessionStore: CinemaOsSessionStore = DesktopSessionStore()
    override val syncPrefs: CinemaOsPrefs = DesktopPrefs(DesktopStorage.store("cinemaos_sync"))

    override fun logWarning(tag: String, message: String, error: Throwable?) {
        log.w(error) { "$tag: $message" }
    }

    override fun qrCode(content: String): ImageBitmap? {
        val size = 512
        val pixels = cinemaOsQrPixels(content, size) ?: return null
        return runCatching {
            val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            image.setRGB(0, 0, size, size, pixels, 0, size)
            image.toComposeImageBitmap()
        }.getOrNull()
    }
}

private class DesktopPrefs(private val store: DesktopStorage.Store) : CinemaOsPrefs {
    override fun getString(key: String, default: String?): String? = store.getString(key) ?: default

    override fun getLong(key: String, default: Long): Long = store.getString(key)?.toLongOrNull() ?: default

    override fun edit(): CinemaOsPrefsEditor = object : CinemaOsPrefsEditor {
        private val puts = linkedMapOf<String, String?>()

        override fun putString(key: String, value: String?): CinemaOsPrefsEditor {
            puts[key] = value
            return this
        }

        override fun putLong(key: String, value: Long): CinemaOsPrefsEditor {
            puts[key] = value.toString()
            return this
        }

        override fun remove(key: String): CinemaOsPrefsEditor {
            puts[key] = null
            return this
        }

        override fun apply() {
            puts.forEach { (key, value) -> store.putString(key, value) }
        }
    }
}

private class DesktopSessionStore : CinemaOsSessionStore {
    private val store = DesktopStorage.store("cinemaos_account")
    private val keyFile = DesktopStorage.rootDir.resolve("cinemaos_account.key")

    override fun load(): CinemaOsStoredSession? = runCatching {
        CinemaOsStoredSession(
            label = store.getString(K_EMAIL)?.let(::decrypt) ?: return null,
            displayName = store.getString(K_NAME)?.let(::decrypt),
            uid = store.getString(K_UID)?.let(::decrypt) ?: return null,
            refreshToken = store.getString(K_REFRESH)?.let(::decrypt) ?: return null,
            idToken = store.getString(K_ID)?.let(::decrypt) ?: "",
            idTokenExpiresAtMs = store.getString(K_EXP)?.toLongOrNull() ?: 0L,
        )
    }.getOrNull()

    override fun save(session: CinemaOsStoredSession) {
        runCatching {
            store.putString(K_EMAIL, encrypt(session.label))
            store.putString(K_NAME, session.displayName?.let(::encrypt))
            store.putString(K_UID, encrypt(session.uid))
            store.putString(K_REFRESH, encrypt(session.refreshToken))
            store.putString(K_ID, encrypt(session.idToken))
            store.putString(K_EXP, session.idTokenExpiresAtMs.toString())
        }
    }

    override fun clear() {
        store.removeAll(listOf(K_EMAIL, K_NAME, K_UID, K_REFRESH, K_ID, K_EXP))
    }

    /** A random per-install AES key kept next to the session, readable by the current user only. */
    private fun key(): SecretKeySpec {
        if (!Files.exists(keyFile)) {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            Files.createDirectories(keyFile.parent)
            Files.write(keyFile, Base64.getEncoder().encode(bytes), StandardOpenOption.CREATE_NEW)
            runCatching {
                Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"))
            }
        }
        return SecretKeySpec(Base64.getDecoder().decode(Files.readAllBytes(keyFile)), "AES")
    }

    private fun encrypt(plain: String): String {
        val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return Base64.getEncoder().encodeToString(iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    private fun decrypt(encoded: String): String {
        val raw = Base64.getDecoder().decode(encoded)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, IV_LEN))
        return String(cipher.doFinal(raw, IV_LEN, raw.size - IV_LEN), Charsets.UTF_8)
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        const val K_EMAIL = "email"
        const val K_NAME = "display_name"
        const val K_UID = "uid"
        const val K_REFRESH = "refresh"
        const val K_ID = "id"
        const val K_EXP = "exp"
    }
}
