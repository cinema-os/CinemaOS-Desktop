package com.nuvio.app.features.music

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The iPhone app has no music player yet. */
actual object MusicEngine {
    actual val isSupported: Boolean = false
    actual val playsInOwnWindow: Boolean = false
    actual fun start(html: String, baseUrl: String, onMessage: (String) -> Unit): Boolean = false
    actual fun run(script: String) = Unit
    actual fun reveal() = Unit
    actual fun stop() = Unit
}

@Composable
actual fun MusicPlayerSurface(modifier: Modifier) = Unit
