package com.nuvio.app.features.livetv

/**
 * Native representation of an iPMan Live TV channel.
 *
 * The stream URL is kept as source data; playback is delegated to the existing
 * CinemaOS player pipeline rather than a browser or WebView.
 */
data class LiveTvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val group: String = "Popular",
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val city: String? = null,
    val region: String? = null,
    val language: String = "English",
    val quality: String = "HD",
    val isFavorite: Boolean = false,
    val featured: Boolean = false,
    val description: String? = null,
    val backdropUrl: String? = null,
    val website: String? = null,
    val network: String? = null,
)

data class LiveTvPlaylist(
    val id: String,
    val name: String,
    val sourceUrl: String? = null,
    val channelCount: Int = 0,
    val addedAtEpochMs: Long,
    val isActive: Boolean = true,
)

data class LiveTvCategory(
    val id: String,
    val name: String,
    val count: Int,
)
