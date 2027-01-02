package com.nuvio.app.features.player

import co.touchlab.kermit.Logger
import com.nuvio.app.core.analytics.AppAnalytics
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.debrid.DebridSettingsRepository
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.streams.AutoPlayRanking
import com.nuvio.app.features.streams.StreamAutoPlaySelector
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamAutoPlaySource
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.usenet.UsenetPlayback
import com.nuvio.app.isDesktop
import com.nuvio.app.isIos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

private const val SOURCE_FALLBACK_SEARCH_TIMEOUT_MS = 45_000L

private val SourceLogUrl = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
private val log = Logger.withTag("PlayerSourceFallback")

/**
 * Plays [stream] at [url] in place of the current source. Before playback has started the
 * pending resume position is kept, otherwise playback continues from the current position.
 */
internal fun PlayerScreenRuntime.playReplacementSource(
    stream: StreamItem,
    url: String,
    videoId: String,
    resumePositionMs: Long? = null,
) {
    if (isDesktop && !initialLoadCompleted && resumePositionMs == null) {
        val failedName = activeProviderName.ifBlank { activeStreamTitle }.trim()
        val nextName = sourceStatusName(stream)
        sourceStartNote = if (failedName.isBlank()) "Trying $nextName…" else "$failedName failed – trying $nextName…"
        sourceStartNoteUrl = url
    } else if (isDesktop) {
        sourceStartNote = "Switching to ${sourceStatusName(stream)}…"
        sourceStartNoteUrl = url
    }
    if (playerSettingsUiState.streamReuseLastLinkEnabled) {
        saveDirectStreamForReuse(stream, url, videoId, activeSeasonNumber, activeEpisodeNumber)
    }
    if (activeSourceUrl == autoSelectedSourceUrl) autoSelectedSourceUrl = url
    if (resumePositionMs != null || initialLoadCompleted) {
        activeInitialPositionMs = resumePositionMs ?: playbackSnapshot.positionMs.coerceAtLeast(0L)
        activeInitialProgressFraction = null
        initialSeekApplied = activeInitialPositionMs == 0L
    }
    flushWatchProgress()
    stopActiveP2pStream()
    // A newer engine session has already replaced it; otherwise the source it played is left.
    UsenetPlayback.release(activeSourceUrl)
    externalSubtitles = stream.externalSubtitles
    activeSourceUrl = url
    activeSourceAudioUrl = null
    activeSourceHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request)
    activeSourceResponseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response)
    activeStreamType = stream.streamType
    activeSourceIdentityKey = stream.playerSourceIdentityKey() ?: activeSourceIdentityKey
    activeSourceFilename = stream.behaviorHints.filename
    activeStreamTitle = stream.streamLabel
    activeStreamSubtitle = stream.streamSubtitle
    activeStreamFilename = streamPlaybackFilename(stream, url)
    activeProviderName = stream.addonName
    activeProviderAddonId = stream.addonId
    activeStream = stream
    currentStreamBingeGroup = stream.behaviorHints.bingeGroup
    activeSubtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints, url)
    currentStreamFilename = stream.behaviorHints.filename
    currentStreamInfoHash = stream.infoHash
    showSourcesPanel = false
    controlsVisible = true
}

/** What was playing when the user picked another source, so a pick that never starts does not cost them the film. */
internal class PlayerSourceBeforePick(
    val videoId: String,
    val stream: StreamItem,
    val url: String,
    val positionMs: Long,
)

/**
 * Called when the user picks [picked] at [pickedUrl] from the sources list, before it replaces the
 * current source. Their choice also starts the fallback count over.
 */
internal fun PlayerScreenRuntime.rememberSourceBeforePick(picked: StreamItem, pickedUrl: String, positionMs: Long) {
    sourceFallbackJob?.cancel()
    sourceFallbackAttempts = 0
    picked.playerSourceIdentityKey()?.let(sourceFallbackTriedKeys::remove)
    val videoId = activeVideoId
    val playingUrl = activeSourceUrl
    if (playedSourceKey == sourcePlaybackKey && errorMessage == null && videoId != null && playingUrl != pickedUrl) {
        val playing = activeStream
            ?: PlayerStreamsRepository.sourceState.value.allStreams.firstOrNull { it.playableDirectUrl == playingUrl }
        sourceBeforePick = playing
            ?.takeIf { it.infoHash == null && it.p2pInfoHash == null }
            ?.let { PlayerSourceBeforePick(videoId, it, playingUrl, positionMs) }
    } else {
        // Nothing was playing yet, or a second pick before the first one started: keep the older source.
        sourceBeforePick = sourceBeforePick?.takeIf { it.videoId == videoId && it.url != pickedUrl }
    }
    sourceStartNote = "Switching to ${sourceStatusName(picked)}…"
    sourceStartNoteUrl = pickedUrl
}

/** Goes back to the source that was playing when the picked one never started. Once per pick. */
private fun PlayerScreenRuntime.returnToSourceBeforePick(): Boolean {
    val before = sourceBeforePick ?: return false
    sourceBeforePick = null
    if (before.videoId != activeVideoId || before.url == activeSourceUrl || playedSourceKey == sourcePlaybackKey) return false
    val failedName = activeStream?.let(::sourceStatusName) ?: activeProviderName
    log.i { "Picked source did not start, going back to ${before.stream.addonName}" }
    NuvioToastController.show("$failedName didn't start. Back to ${sourceStatusName(before.stream)}.")
    errorMessage = null
    playReplacementSource(before.stream, before.url, before.videoId, resumePositionMs = before.positionMs)
    return true
}

/** Provider name plus resolution, such as "HDHub 4K", for the loading status line. */
private fun sourceStatusName(stream: StreamItem): String =
    listOf(stream.addonName, stream.parsedInfo().qualityLabel.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
        .ifBlank { stream.streamLabel }

internal fun PlayerScreenRuntime.logDesktopSourceFailure(message: String?) {
    log.w {
        "source_failed provider=$activeProviderName label=$activeStreamTitle " +
            "linkHash=${activeSourceUrl.hashCode()} reason=${message.orEmpty().replace(SourceLogUrl, "<url>")}"
    }
}

/** Shows [message] as the playback error unless the next matching source is tried instead. */
internal fun PlayerScreenRuntime.showErrorUnlessSourceFallback(message: String?) {
    if (isDesktop) logDesktopSourceFailure(message)
    if (tryNextUsenetReleaseAfterError(message)) return
    if (tryFallbackToNextSourceAfterError(message)) return
    AppAnalytics.onSourceFailed(activeSourceUrl, activeProviderName)
    errorMessage = message
    controlsVisible = !playerControlsLocked
}

/**
 * When the engine gave up on the Usenet release playing now, plays the next release of its
 * automatic Usenet fallback, from the current position. It applies to releases the user picked
 * too, and only while Automatic Usenet fallback is on.
 *
 * Returns `true` when a fallback was started and the error must not be shown yet.
 */
internal fun PlayerScreenRuntime.tryNextUsenetReleaseAfterError(message: String?): Boolean {
    if (usenetFallbackJob?.isActive == true) return true
    val failedUrl = activeSourceUrl
    if (!UsenetPlayback.failedForGood(failedUrl)) return false
    val session = usenetFallbackSession?.takeIf { it.ownsPlayback(failedUrl) }
        ?: UsenetPlayback.takeFallback(failedUrl)?.also { usenetFallbackSession = it }
        ?: return false
    if (!session.canFallbackFrom(failedUrl)) return false
    val videoId = activeVideoId ?: return false
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    session.playbackFailed()
    errorMessage = null

    usenetFallbackJob = scope.launch {
        val next = session.resolveNext { candidate, attempt ->
            NuvioToastController.show(UsenetPlayback.nextReleaseMessage(attempt, session.lastFailureReason))
            UsenetPlayback.prepare(candidate, season, episode)
        }
        // The user switched source or left meanwhile; that choice wins.
        if (activeSourceUrl != failedUrl || usenetFallbackSession !== session) return@launch
        val url = next?.playableDirectUrl
        if (next == null || url.isNullOrBlank()) {
            errorMessage = UsenetPlayback.exhaustedMessage(session, otherwise = message)
            controlsVisible = !playerControlsLocked
            return@launch
        }
        log.i { "Usenet release failed, falling back to the next release from ${next.addonName}" }
        playReplacementSource(next, url, videoId)
    }
    return true
}

private val PlayerScreenRuntime.canRecoverSource: Boolean
    get() = !isLivePlayback && liveSourceKey != sourcePlaybackKey &&
        activeTorrentInfoHash == null && currentStreamInfoHash == null && activeStream?.p2pInfoHash == null &&
        playerSettingsUiState.streamAutoPlayFallbackOnFailure

internal val PlayerScreenRuntime.canRecoverStalledSource: Boolean
    get() = playedSourceKey == sourcePlaybackKey && canRecoverSource

internal val PlayerScreenRuntime.isRecoveringPlaybackSource: Boolean
    get() = canRecoverSource && (playedSourceKey == sourcePlaybackKey || recoverySourceKey == sourcePlaybackKey)

private fun PlayerScreenRuntime.sourceRecoveryPositionMs(): Long =
    if (initialSeekApplied) playbackSnapshot.positionMs.coerceAtLeast(0L) else activeInitialPositionMs.coerceAtLeast(0L)

internal fun PlayerScreenRuntime.reopenStalledSource() {
    val positionMs = sourceRecoveryPositionMs()
    flushWatchProgress()
    stallRetriedSourceKey = sourcePlaybackKey
    activeInitialPositionMs = positionMs
    activeInitialProgressFraction = null
    initialSeekApplied = positionMs == 0L
    sourceRetryGeneration++
}

/**
 * Starts the next eligible source after a startup failure or playback stall, up to the
 * configured limit. A source that had played is replaced at its current position.
 */
internal fun PlayerScreenRuntime.tryFallbackToNextSourceAfterError(message: String?): Boolean {
    if (sourceFallbackJob?.isActive == true) return true
    if (isDesktop && returnToSourceBeforePick()) return true
    val settings = playerSettingsUiState
    val failedUrl = activeSourceUrl
    if (failedUrl.isBlank()) return false
    val recoveringPlayback = isRecoveringPlaybackSource
    if (!recoveringPlayback) {
        if (initialLoadCompleted || playedSourceKey == sourcePlaybackKey || recoverySourceKey == sourcePlaybackKey) return false
        if (!settings.streamAutoPlayFallbackActive) return false
        if (!isIos && !isDesktop && settings.autoSwitchPlaybackEngineOnError) return false
        if (failedUrl != autoSelectedSourceUrl && !isDesktop) return false
    }
    val maxSources = settings.streamAutoPlayFallbackMaxSources
    if (sourceFallbackAttempts >= maxSources) return false
    val videoId = activeVideoId ?: return false
    val failedKey = sourcePlaybackKey
    val failedGeneration = sourceRetryGeneration
    val resumePositionMs = if (recoveringPlayback) sourceRecoveryPositionMs() else null

    val failedStreamKey = activeStream?.playerSourceIdentityKey()
    sourceFallbackTriedKeys += failedStreamKey ?: "url:$failedUrl"
    AppAnalytics.onSourceFailed(failedUrl, activeProviderName)
    val failedInfoHash = activeStream?.p2pInfoHash ?: currentStreamInfoHash
    val failedAddonId = activeProviderAddonId
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    errorMessage = null
    if (isDesktop) {
        val failedName = activeProviderName.ifBlank { activeStreamTitle }.trim()
        sourceStartNote = if (failedName.isBlank()) "Source failed – trying another…" else "$failedName failed – trying another…"
        sourceStartNoteUrl = failedUrl
    }

    val failedQualityHeight = activeStream?.let { AutoPlayRanking.declaredHeight(it) }?.takeIf { it > 0 }
        ?: playbackSnapshot.videoHeight

    sourceFallbackJob = scope.launch {
        try {
            val searchStarted = TimeSource.Monotonic.markNow()
            PlayerStreamsRepository.loadSources(
                type = contentType ?: parentMetaType,
                parentMetaId = parentMetaId,
                videoId = videoId,
                season = season,
                episode = episode,
                forFallback = true,
            )
            val sourceState = PlayerStreamsRepository.sourceState
            while (sourceFallbackAttempts < maxSources) {
                if (sourcePlaybackKey != failedKey || sourceRetryGeneration != failedGeneration) return@launch
                val state = sourceState.value
                val candidates = state.groups.flatMap { it.streams }.filter { stream ->
                    stream.playableDirectUrl != failedUrl &&
                        (!recoveringPlayback || (stream.infoHash == null && stream.p2pInfoHash == null))
                }
                val remainingMs = SOURCE_FALLBACK_SEARCH_TIMEOUT_MS - searchStarted.elapsedNow().inWholeMilliseconds
                // Allow other providers to finish before settling for a different quality.
                val waitForQuality = recoveringPlayback && failedQualityHeight > 0 && state.isAnyLoading && remainingMs > 0
                val eligibleCandidates = if (waitForQuality) {
                    candidates.filter { AutoPlayRanking.declaredHeight(it) == failedQualityHeight }
                } else {
                    candidates
                }
                val next = nextSourceFallbackCandidate(
                    streams = eligibleCandidates,
                    settings = playerSettingsUiState,
                    triedKeys = sourceFallbackTriedKeys,
                    failedAddonId = failedAddonId,
                    failedInfoHash = failedInfoHash,
                    recoveringPlayback = recoveringPlayback,
                    preferredQualityHeight = failedQualityHeight,
                )
                if (next == null) {
                    if (!state.isAnyLoading || remainingMs <= 0L) break
                    withTimeoutOrNull(remainingMs) { sourceState.first { it != state } }
                    continue
                }
                next.playerSourceIdentityKey()?.let(sourceFallbackTriedKeys::add)
                sourceFallbackAttempts++

                val playable = if (next.needsUsenetPreparation) {
                    try {
                        UsenetPlayback.prepare(next, season, episode)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The engine remembered a release that cannot play; the next one is tried.
                        null
                    }
                } else {
                    when (val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(next, season, episode)) {
                        is DirectDebridPlayableResult.Success -> resolved.stream
                        else -> null
                    }
                }
                val url = playable?.playableDirectUrl
                if (sourcePlaybackKey != failedKey || sourceRetryGeneration != failedGeneration) return@launch
                if (playable == null || url.isNullOrBlank() || url == failedUrl) {
                    log.d { "Fallback source from ${next.addonName} has no playable link, trying the next one" }
                    continue
                }
                log.i { "Falling back to ${playable.streamLabel} from ${playable.addonName}" }
                if (recoveringPlayback) NuvioToastController.show("Source stalled, switching…")
                playReplacementSource(playable, url, videoId, resumePositionMs)
                if (recoveringPlayback) recoverySourceKey = sourcePlaybackKey
                return@launch
            }
        } finally {
            PlayerStreamsRepository.stopSourcesLoading()
        }
        if (sourcePlaybackKey != failedKey || sourceRetryGeneration != failedGeneration) return@launch
        // The last source that failed may have been saved for reuse.
        removeFailedStreamFromCache()
        errorMessage = message
        controlsVisible = !playerControlsLocked
    }
    return true
}

/**
 * The best stream auto source selection would pick from [streams], leaving out the sources
 * already tried and other copies of the torrent that failed.
 */
internal fun nextSourceFallbackCandidate(
    streams: List<StreamItem>,
    settings: PlayerSettingsUiState,
    triedKeys: Set<String>,
    failedAddonId: String?,
    failedInfoHash: String?,
    installedAddonNames: Set<String> = AddonRepository.uiState.value.addons.enabledAddons().map { it.displayTitle }.toSet() +
        UsenetPlayback.autoPlayAddonNames(),
    debridEnabled: Boolean = DebridSettingsRepository.snapshot().canResolvePlayableLinks,
    activeResolverProviderId: String? = DebridSettingsRepository.snapshot().activeResolverProviderId,
    recoveringPlayback: Boolean = false,
    preferredQualityHeight: Int = 0,
): StreamItem? {
    val untried = streams.filterNot { stream ->
        val key = stream.playerSourceIdentityKey()
        (key != null && key in triedKeys) ||
            (failedInfoHash != null && stream.addonId == failedAddonId &&
                stream.p2pInfoHash.equals(failedInfoHash, ignoreCase = true))
    }
    val ranked = StreamAutoPlaySelector.evaluateAutoPlayStream(
        streams = untried,
        mode = if (recoveringPlayback) StreamAutoPlayMode.FIRST_STREAM else settings.streamAutoPlayMode,
        regexPattern = settings.streamAutoPlayRegex,
        source = if (recoveringPlayback) StreamAutoPlaySource.ALL_SOURCES else settings.streamAutoPlaySource,
        installedAddonNames = installedAddonNames,
        selectedAddons = if (recoveringPlayback) emptySet() else settings.streamAutoPlaySelectedAddons,
        selectedPlugins = if (recoveringPlayback) emptySet() else settings.streamAutoPlaySelectedPlugins,
        debridEnabled = debridEnabled,
        activeResolverProviderId = activeResolverProviderId,
    ).readyStreams
    if (recoveringPlayback && preferredQualityHeight > 0) {
        ranked.firstOrNull { AutoPlayRanking.declaredHeight(it) == preferredQualityHeight }?.let { return it }
    }
    return ranked.firstOrNull()
}
