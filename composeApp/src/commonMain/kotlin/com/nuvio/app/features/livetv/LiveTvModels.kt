package com.nuvio.app.features.livetv

data class LiveTvChannel(
    val id: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val country: String? = null,
    val language: String = "English",
    val quality: String = "HD",
    val isFavorite: Boolean = false,
    val featured: Boolean = false,
    val description: String? = null,
    val network: String? = null,
)

data class LiveTvPlaylist(
    val id: String,
    val name: String,
    val url: String? = null,
    val channelCount: Int = 0,
    val addedAtEpochMs: Long = 0L,
    val isActive: Boolean = true,
)

data class LiveTvCategory(
    val id: String,
    val name: String,
    val count: Int,
)
