package com.nuvio.app.features.livetv

import kotlinx.serialization.Serializable

/** Native representation of an iPMan Live TV channel. */
@Serializable
data class LiveTvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val sourceHeaders: Map<String, String> = emptyMap(),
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
    val playlistId: String? = null,
    val isOffline: Boolean = false,
    val isVerifiedLive: Boolean = false,
)

@Serializable
data class LiveTvPlaylist(
    val id: String,
    val name: String,
    val sourceUrl: String? = null,
    val channelCount: Int = 0,
    val addedAtEpochMs: Long,
    val isActive: Boolean = true,
)

@Serializable
data class LiveTvCategory(
    val id: String,
    val name: String,
    val count: Int,
    val icon: String? = null,
)


/** iPMan's published channel catalogue snapshot format. */
@Serializable
data class LiveTvChannelSnapshot(
    val version: Int = 1,
    val lastUpdated: Long = 0L,
    val totalChannels: Int = 0,
    val verifiedLiveCount: Int = 0,
    val offlineCount: Int = 0,
    val verifiedLiveChannelIds: List<String> = emptyList(),
    val offlineChannelIds: List<String> = emptyList(),
    val channels: List<LiveTvSnapshotChannel> = emptyList(),
)

@Serializable
data class LiveTvSnapshotChannel(
    val id: String,
    val name: String,
    val group: String = "Popular",
    val url: String,
    val logo: String? = null,
    val quality: String? = null,
    val country: String? = null,
    val language: String? = null,
    val featured: Boolean = false,
    val description: String? = null,
    val backdrop: String? = null,
    val website: String? = null,
    val network: String? = null,
)
