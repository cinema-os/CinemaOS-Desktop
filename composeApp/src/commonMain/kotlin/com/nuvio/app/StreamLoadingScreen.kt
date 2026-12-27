package com.nuvio.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.nuvio.app.features.details.MetaDetailsRepository
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.player.OpeningOverlay
import com.nuvio.app.features.player.SourceSearchProgress
import com.nuvio.app.features.player.subtitleLoadingStatusMessage
import com.nuvio.app.features.streams.StreamLaunch
import com.nuvio.app.features.streams.StreamsUiState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.debrid_resolving_stream
import nuvio.composeapp.generated.resources.player_loading_preparing
import nuvio.composeapp.generated.resources.streams_fetching_from
import nuvio.composeapp.generated.resources.streams_finding_source
import nuvio.composeapp.generated.resources.streams_loading_subtitles
import nuvio.composeapp.generated.resources.youtube_resolving_stream
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StreamLoadingScreen(
    launch: StreamLaunch,
    state: StreamsUiState,
    showStatus: Boolean,
    resolvingDebridStream: Boolean,
    resolvingYouTubeStream: Boolean = false,
    onBack: () -> Unit,
    preparingPlayback: Boolean = false,
    /** Replaces the generic preparing text, such as the release automatic fallback is trying. */
    preparingMessage: String? = null,
) {
    val type = launch.parentMetaType ?: launch.type
    val id = launch.parentMetaId ?: launch.videoId
    val metadata by produceState(MetaDetailsRepository.peek(type, id), type, id) {
        if (value == null && (launch.logo.isNullOrBlank() || launch.poster.isNullOrBlank() || launch.background.isNullOrBlank())) {
            try {
                value = MetaDetailsRepository.fetch(type, id)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Playback does not depend on optional artwork.
            }
        }
    }
    val currentFetcher = state.groups.firstOrNull { it.addonId == "native:com.cinemaos.stremio" && it.isLoading }?.addonName
        ?: state.groups.singleOrNull { it.isLoading }?.addonName?.takeIf { it.isNotBlank() }
    val searchProgress = if (showStatus && state.groups.size > 1) {
        SourceSearchProgress(
            segments = state.groups.map { group ->
                when {
                    group.streams.isNotEmpty() -> SourceSearchProgress.Segment.Found
                    group.isLoading -> SourceSearchProgress.Segment.Searching
                    else -> SourceSearchProgress.Segment.Empty
                }
            },
            links = state.groups.sumOf { it.streams.size },
        )
    } else {
        null
    }
    val message = when {
        !showStatus -> null
        resolvingDebridStream -> stringResource(Res.string.debrid_resolving_stream)
        resolvingYouTubeStream -> stringResource(Res.string.youtube_resolving_stream)
        preparingPlayback -> preparingMessage ?: stringResource(Res.string.player_loading_preparing)
        state.overlayMessage == stringResource(Res.string.streams_loading_subtitles) -> subtitleLoadingStatusMessage()
        state.overlayMessage != null -> state.overlayMessage
        state.autoPlayStream != null -> stringResource(Res.string.player_loading_preparing)
        currentFetcher != null -> stringResource(Res.string.streams_fetching_from, currentFetcher)
        else -> stringResource(Res.string.streams_finding_source)
    }
    OpeningOverlay(
        artwork = launch.background ?: metadata?.background ?: launch.poster ?: metadata?.poster,
        logo = launch.logo?.takeIf { it.isNotBlank() } ?: metadata?.logo,
        title = launch.title,
        onBack = onBack,
        horizontalSafePadding = 0.dp,
        message = message,
        searchProgress = searchProgress,
        poster = launch.poster ?: metadata?.poster,
        detail = listOfNotNull(launch.seasonNumber?.let { "S$it" }, launch.episodeNumber?.let { "E$it" },
            launch.episodeTitle).joinToString(" · "),
        providers = if (!showStatus) emptyList() else state.groups.filter { if (currentFetcher == "CinemaOS") it.addonName == "CinemaOS" else it.isLoading || it.streams.isNotEmpty() }
            .map { it.addonName + if (it.isLoading) " …" else " · ${it.streams.size}" },
    )
}
