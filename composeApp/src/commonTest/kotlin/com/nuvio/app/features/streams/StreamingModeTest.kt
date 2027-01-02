package com.nuvio.app.features.streams

import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.plugins.CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL
import com.nuvio.app.features.plugins.PluginScraper
import com.nuvio.app.features.sports.SportsAddon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamingModeTest {
    private val torrentio = ManagedAddon(manifestUrl = "https://torrentio.example/manifest.json")
    private val sports = ManagedAddon(manifestUrl = SportsAddon.MANIFEST_URL)
    private val builtIn = scraper("anikoto", CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL)
    private val users = scraper("mine", "https://example.com/manifest.json")

    @Test
    fun onLeavesTheUsersAddonsAndPluginsOut() {
        assertEquals(listOf(sports), addons(PlaybackSources.BuiltIn, "tt1234567"))
        assertEquals(listOf(sports), addons(PlaybackSources.BuiltIn, "tmdb:550"))
        assertEquals(listOf(builtIn), scrapers(PlaybackSources.BuiltIn))
    }

    @Test
    fun offUsesOnlyTheUsersAddonsAndPlugins() {
        assertEquals(listOf(torrentio, sports), addons(PlaybackSources.UserInstalled, "tt1234567"))
        assertEquals(listOf(users), scrapers(PlaybackSources.UserInstalled))
    }

    @Test
    fun anIdOnlyItsAddonKnowsStillGoesToThatAddon() {
        assertEquals(listOf(torrentio, sports), addons(PlaybackSources.BuiltIn, "iptv-channel-5"))
    }

    @Test
    fun aBuildWithoutItsOwnSourcesUsesEverything() {
        assertEquals(listOf(torrentio, sports), addons(PlaybackSources.Everything, "tt1234567"))
        assertEquals(listOf(builtIn, users), scrapers(PlaybackSources.Everything))
    }

    @Test
    fun thePluginSwitchCoversOnlyTheUsersPlugins() {
        assertEquals(listOf(builtIn), scrapers(PlaybackSources.BuiltIn, pluginsEnabled = false))
        assertEquals(emptyList(), scrapers(PlaybackSources.UserInstalled, pluginsEnabled = false))
    }

    @Test
    fun rememberedLinksOfTheOtherSourcesAreNotReplayed() {
        assertTrue(replay(PlaybackSources.BuiltIn, "native:moviebox", "CinemaOS · MovieBox"))
        assertFalse(replay(PlaybackSources.UserInstalled, "native:moviebox", "CinemaOS · MovieBox"))
        assertFalse(replay(PlaybackSources.BuiltIn, "https://torrentio.example", "Torrentio"))
        assertTrue(replay(PlaybackSources.UserInstalled, "https://torrentio.example", "Torrentio"))
        assertFalse(replay(PlaybackSources.BuiltIn, "plugin:mine", "Mine"))
        assertTrue(replay(PlaybackSources.BuiltIn, "server:jellyfin", "Jellyfin"))
    }

    private fun addons(sources: PlaybackSources, videoId: String) =
        StreamingMode.addons(sources, listOf(torrentio, sports), videoId)

    private fun scrapers(sources: PlaybackSources, pluginsEnabled: Boolean = true) =
        StreamingMode.scrapers(sources, listOf(builtIn, users), pluginsEnabled)

    private fun replay(sources: PlaybackSources, addonId: String, addonName: String) =
        StreamingMode.mayReplay(sources, addonId, addonName, "tt1234567", setOf("Torrentio"))

    private fun scraper(id: String, repositoryUrl: String) = PluginScraper(
        id = id,
        repositoryUrl = repositoryUrl,
        name = id,
        description = "",
        version = "1.0.0",
        filename = "$id.js",
        supportedTypes = listOf("movie", "tv"),
        enabled = true,
        manifestEnabled = true,
        code = "",
    )
}
