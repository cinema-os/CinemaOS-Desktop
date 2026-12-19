package com.nuvio.app.features.music

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import co.touchlab.kermit.Logger
import com.nuvio.app.features.player.desktop.NativeMusicSink
import com.nuvio.app.features.player.desktop.NativePlayerBridge

actual object MusicEngine {
    private val log = Logger.withTag("MusicEngine")

    actual val isSupported: Boolean
        get() = runCatching { NativePlayerBridge.ensureLoaded() }.isSuccess

    actual val playsInOwnWindow: Boolean = true

    private var listener: ((String) -> Unit)? = null
    private val sink = object : NativeMusicSink {
        override fun onMusicMessage(message: String) {
            listener?.invoke(message)
        }
    }

    actual fun start(html: String, baseUrl: String, onMessage: (String) -> Unit): Boolean {
        if (!isSupported) return false
        listener = onMessage
        return try {
            NativePlayerBridge.musicOpen(html, baseUrl, "CinemaOS Music", 480, 270, sink)
        } catch (error: UnsatisfiedLinkError) {
            log.w { "music window is not in this build's player bridge" }
            false
        } catch (error: Throwable) {
            log.e(error) { "music window failed to open" }
            false
        }
    }

    actual fun run(script: String) {
        runCatching { NativePlayerBridge.musicEval(script) }
    }

    actual fun reveal() {
        runCatching { NativePlayerBridge.musicPresent() }
    }

    actual fun stop() {
        runCatching { NativePlayerBridge.musicClose() }
        listener = null
    }
}

@Composable
actual fun MusicPlayerSurface(modifier: Modifier) = Unit
