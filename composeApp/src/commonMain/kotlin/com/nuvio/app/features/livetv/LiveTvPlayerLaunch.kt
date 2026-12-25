package com.nuvio.app.features.livetv

import com.nuvio.app.features.player.PlayerLaunch

/** Preserve the iPMan channel URL and live metadata when entering CinemaOS' native player. */
internal fun LiveTvChannel.toPlayerLaunch(profileId: Int): PlayerLaunch = PlayerLaunch(
    profileId = profileId,
    title = name,
    sourceUrl = streamUrl,
    sourceHeaders = sourceHeaders,
    logo = logoUrl,
    background = backdropUrl,
    streamTitle = group,
    streamSubtitle = country,
    providerName = network ?: "iPMAN Live TV",
    contentType = "live",
    parentMetaId = id,
    parentMetaType = "live",
    contentLanguage = language,
)
