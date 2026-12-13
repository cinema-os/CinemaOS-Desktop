package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** One pickable entry of the "Second subtitle" list; [key] is `b:<track index>` or `a:<addon url>`. */
data class PlayerControlSecondarySubtitleItem(
    val key: String = "",
    val label: String = "",
)

private const val SECONDARY_BUILT_IN_PREFIX = "b:"
private const val SECONDARY_ADDON_PREFIX = "a:"

@Composable
internal fun PlayerScreenRuntime.buildSecondarySubtitleItems(): List<PlayerControlSecondarySubtitleItem> {
    val selectedAddonUrl = selectedAddonSubtitle?.url
    val items = ArrayList<PlayerControlSecondarySubtitleItem>()
    val allowBuiltIn = playerController?.supportsSecondaryBuiltInSubtitle != false
    subtitleTracks.forEach { track ->
        if (!allowBuiltIn || track.index == selectedSubtitleIndex) return@forEach
        val language = languageLabelForCode(track.language)
        val label = if (track.label.isBlank() || track.label.equals(language, ignoreCase = true)) {
            language
        } else {
            "$language - ${track.label}"
        }
        items += PlayerControlSecondarySubtitleItem(
            key = "$SECONDARY_BUILT_IN_PREFIX${track.index}",
            label = label,
        )
    }
    visibleAddonSubtitles.forEach { addon ->
        if (addon.url == selectedAddonUrl) return@forEach
        val language = languageLabelForCode(addon.language)
        val source = addon.addonName?.takeIf { it.isNotBlank() }
        items += PlayerControlSecondarySubtitleItem(
            key = "$SECONDARY_ADDON_PREFIX${addon.url}",
            label = if (source != null) "$language - $source" else language,
        )
    }
    return items
}

/** Shows [key] as the second subtitle, or turns it off when [key] is blank. Returns the track's language. */
internal fun PlayerScreenRuntime.applySecondarySubtitle(key: String): String? {
    val controller = playerController ?: return null
    when {
        key.startsWith(SECONDARY_BUILT_IN_PREFIX) -> {
            val index = key.removePrefix(SECONDARY_BUILT_IN_PREFIX).toIntOrNull() ?: return null
            controller.selectSecondarySubtitleTrack(index)
            secondarySubtitleKey = key
            return subtitleTracks.firstOrNull { it.index == index }?.language
        }
        key.startsWith(SECONDARY_ADDON_PREFIX) -> {
            val url = key.removePrefix(SECONDARY_ADDON_PREFIX)
            controller.setSecondarySubtitleUri(url)
            secondarySubtitleKey = key
            return addonSubtitles.firstOrNull { it.url == url }?.language
        }
        else -> {
            controller.selectSecondarySubtitleTrack(-1)
            secondarySubtitleKey = ""
            return null
        }
    }
}

/** Handles the controls page's "selectSecondarySubtitle" command; [value] indexes the items list, -1 is Off. */
internal fun PlayerScreenRuntime.handleSecondarySubtitleSelection(items: List<PlayerControlSecondarySubtitleItem>, value: Int) {
    val item = items.getOrNull(value)
    val language = applySecondarySubtitle(item?.key.orEmpty())
    PlayerSettingsRepository.setSecondaryPreferredSubtitleLanguage(if (item == null) null else language)
}

/** Picks the remembered second-subtitle language again on each new video once the main subtitle is chosen. */
@Composable
internal fun PlayerScreenRuntime.BindSecondarySubtitleEffects() {
    val secondaryLanguage = playerSettingsUiState.secondaryPreferredSubtitleLanguage
    var lastSourceUrl by remember { mutableStateOf<String?>(null) }
    var appliedForSource by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        playerController,
        activeSourceUrl,
        playbackSnapshot.isLoading,
        subtitleTracks,
        addonSubtitles,
        selectedSubtitleIndex,
        selectedAddonSubtitleId,
        preferredSubtitleSelectionApplied,
        secondaryLanguage,
    ) {
        if (lastSourceUrl != activeSourceUrl) {
            lastSourceUrl = activeSourceUrl
            appliedForSource = null
            secondarySubtitleKey = ""
        }
        val controller = playerController ?: return@LaunchedEffect
        if (!controller.supportsSecondarySubtitle || playbackSnapshot.isLoading) return@LaunchedEffect
        if (appliedForSource == activeSourceUrl) return@LaunchedEffect
        if (secondarySubtitleKey.isNotEmpty()) {
            appliedForSource = activeSourceUrl
            return@LaunchedEffect
        }
        val target = secondaryLanguage ?: return@LaunchedEffect
        if (!preferredSubtitleSelectionApplied) return@LaunchedEffect

        val primaryTrack = subtitleTracks.firstOrNull { it.index == selectedSubtitleIndex }
        val primaryAddon = selectedAddonSubtitle
        val primaryLanguage = primaryTrack?.language ?: primaryAddon?.language
        if (primaryTrack == null && primaryAddon == null) return@LaunchedEffect
        // Same language on both lines adds nothing.
        if (languageMatchesPreference(primaryLanguage, target)) return@LaunchedEffect

        val builtIn = subtitleTracks
            .filter { controller.supportsSecondaryBuiltInSubtitle && it.index != selectedSubtitleIndex && languageMatchesPreference(it.language, target) }
            .let { matches -> matches.firstOrNull { !it.isForced } ?: matches.firstOrNull() }
        val key = when {
            builtIn != null -> "$SECONDARY_BUILT_IN_PREFIX${builtIn.index}"
            else -> visibleAddonSubtitles
                .firstOrNull { it.url != primaryAddon?.url && languageMatchesPreference(it.language, target) }
                ?.let { "$SECONDARY_ADDON_PREFIX${it.url}" }
        } ?: return@LaunchedEffect
        applySecondarySubtitle(key)
        appliedForSource = activeSourceUrl
    }
}
