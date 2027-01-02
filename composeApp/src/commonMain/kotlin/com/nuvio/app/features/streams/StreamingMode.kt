package com.nuvio.app.features.streams

import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.isBuiltInAddon
import com.nuvio.app.features.plugins.CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.plugins.PluginScraper
import com.nuvio.app.features.settings.CinemaSettingsRepository

/** Where videos come from. */
internal enum class PlaybackSources {
    /** Streaming mode on: CinemaOS's own sources. */
    BuiltIn,

    /** Streaming mode off: the addons and plugins the user installed. */
    UserInstalled,

    /** This build has no sources of its own (iPhone and iPad), so there is nothing to switch between. */
    Everything,
}

/**
 * Streaming mode picks between CinemaOS's own sources (on, the default) and the user's addons and plugins (off), as in
 * the TV app. Installing addons and plugins is always possible; catalogs, metadata, subtitles, media servers and the
 * built-in live sports work the same either way.
 */
internal object StreamingMode {
    val isAvailable: Boolean
        get() = NativeCinemaSources.providers().isNotEmpty() || CINEMA_MANIFEST.isNotBlank()

    fun sources(): PlaybackSources = when {
        !isAvailable -> PlaybackSources.Everything
        CinemaSettingsRepository.streamingMode.value -> PlaybackSources.BuiltIn
        else -> PlaybackSources.UserInstalled
    }

    /** Ids CinemaOS's sources can look up. Anything else (an addon's own channel, say) only its addon can play. */
    fun canLookUp(videoId: String): Boolean = KNOWN_ID.containsMatchIn(videoId.trim())

    fun addons(sources: PlaybackSources, addons: List<ManagedAddon>, videoId: String): List<ManagedAddon> =
        if (sources != PlaybackSources.BuiltIn || !canLookUp(videoId)) addons else addons.filter { it.isBuiltInAddon() }

    /** [pluginsEnabled] is the user's plugin switch: it covers their own plugins, not the built-in ones. */
    fun scrapers(sources: PlaybackSources, scrapers: List<PluginScraper>, pluginsEnabled: Boolean): List<PluginScraper> =
        scrapers.filter { scraper ->
            val builtIn = scraper.repositoryUrl == CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL
            scraper.enabled && when (sources) {
                PlaybackSources.BuiltIn -> builtIn
                PlaybackSources.UserInstalled -> !builtIn && pluginsEnabled
                PlaybackSources.Everything -> pluginsEnabled
            }
        }

    fun scrapersForType(sources: PlaybackSources, type: String): List<PluginScraper> {
        if (!AppFeaturePolicy.pluginsEnabled) return emptyList()
        PluginRepository.initialize()
        val state = PluginRepository.uiState.value
        return scrapers(sources, state.scrapers, state.pluginsEnabled).filter { it.supportsType(type) }
    }

    /** False for a remembered link of the sources that are switched off now. */
    fun mayReplay(addonId: String, addonName: String, videoId: String): Boolean = mayReplay(
        sources = sources(),
        addonId = addonId,
        addonName = addonName,
        videoId = videoId,
        userAddonNames = AddonRepository.uiState.value.addons
            .filterNot { it.isBuiltInAddon() }
            .mapTo(mutableSetOf()) { it.displayTitle },
    )

    fun mayReplay(
        sources: PlaybackSources,
        addonId: String,
        addonName: String,
        videoId: String,
        userAddonNames: Set<String>,
    ): Boolean {
        val isPlugin = addonId.startsWith("plugin:") || addonId.startsWith("plugin-repo:")
        val builtIn = addonId.startsWith("native:") || (isPlugin && addonName.startsWith("CinemaOS"))
        return when (sources) {
            PlaybackSources.Everything -> true
            PlaybackSources.UserInstalled -> !builtIn
            PlaybackSources.BuiltIn -> builtIn || !canLookUp(videoId) || (!isPlugin && addonName !in userAddonNames)
        }
    }

    private val KNOWN_ID = Regex(
        "^(tt\\d+|\\d+(:|$)|(tmdb|imdb|tvdb|kitsu|anilist|mal|myanimelist|anidb|anime)[:/])",
        RegexOption.IGNORE_CASE,
    )
}
