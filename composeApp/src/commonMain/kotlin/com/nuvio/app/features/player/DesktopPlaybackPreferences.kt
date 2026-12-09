package com.nuvio.app.features.player

import kotlinx.serialization.Serializable

/** Playback choices that apply to the desktop player. */
@Serializable
data class DesktopPlaybackPreferences(
    val showNowPlaying: Boolean = true,
    val loadingArtwork: Boolean = false,
)
