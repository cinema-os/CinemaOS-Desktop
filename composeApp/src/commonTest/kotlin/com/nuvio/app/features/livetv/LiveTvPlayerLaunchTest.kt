package com.nuvio.app.features.livetv

import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTvPlayerLaunchTest {
    @Test
    fun mapsOriginalChannelSourceIntoNativeLivePlayerLaunch() {
        val channel = LiveTvChannel(
            id = "al-jazeera-en",
            name = "Al Jazeera English",
            streamUrl = "https://live.example.net/channel/master.m3u8?token=abc",
            group = "News",
            logoUrl = "https://cdn.example.net/aljazeera.png",
            backdropUrl = "https://cdn.example.net/aljazeera-backdrop.jpg",
            country = "Qatar",
            language = "English",
            network = "Al Jazeera",
            sourceHeaders = mapOf("User-Agent" to "RADAR Player/1.0"),
        )

        val launch = channel.toPlayerLaunch(profileId = 7)

        assertEquals(7, launch.profileId)
        assertEquals(channel.streamUrl, launch.sourceUrl)
        assertEquals(channel.sourceHeaders, launch.sourceHeaders)
        assertEquals(channel.name, launch.title)
        assertEquals(channel.logoUrl, launch.logo)
        assertEquals(channel.backdropUrl, launch.background)
        assertEquals(channel.group, launch.streamTitle)
        assertEquals(channel.country, launch.streamSubtitle)
        assertEquals("Al Jazeera", launch.providerName)
        assertEquals("live", launch.contentType)
        assertEquals("live", launch.parentMetaType)
        assertEquals(channel.id, launch.parentMetaId)
        assertEquals(channel.language, launch.contentLanguage)
    }

    @Test
    fun usesIpmAnProviderLabelWhenChannelHasNoNetworkName() {
        val channel = LiveTvChannel(
            id = "channel-1",
            name = "Channel 1",
            streamUrl = "https://stream.example.net/live.m3u8",
        )

        assertEquals("iPMAN Live TV", channel.toPlayerLaunch(1).providerName)
    }
}
