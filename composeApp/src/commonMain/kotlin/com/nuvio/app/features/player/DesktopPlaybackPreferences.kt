package com.nuvio.app.features.player

import kotlinx.serialization.Serializable

/** Playback choices that apply to the desktop player. */
@Serializable
data class DesktopPlaybackPreferences(
    val showNowPlaying: Boolean = true,
    val loadingArtwork: Boolean = false,
    val streamingCache: DesktopStreamingCacheSettings = DesktopStreamingCacheSettings(),
)

@Serializable
data class DesktopStreamingCacheSettings(
    val readAheadSeconds: Int = 30,
    val maxBufferMb: Int = 150,
    val backBufferMb: Int = 50,
    val stallWaitHalfSeconds: Int = 2,
    val pauseAtStart: Boolean = false,
    val probeSizeMb: Int = 2,
    val networkTimeoutSeconds: Int = 20,
) {
    internal fun normalized() = copy(
        readAheadSeconds = readAheadSeconds.coerceIn(10, 120),
        maxBufferMb = maxBufferMb.coerceIn(50, 1_000),
        backBufferMb = backBufferMb.coerceIn(0, 500),
        stallWaitHalfSeconds = stallWaitHalfSeconds.coerceIn(1, 20),
        probeSizeMb = probeSizeMb.takeIf { it == 1 || it == 2 || it == 5 } ?: 2,
        networkTimeoutSeconds = networkTimeoutSeconds.coerceIn(5, 60),
    )
}
