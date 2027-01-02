package com.nuvio.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.debrid.toastMessage
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.p2p.P2pConsentDialog
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.player.PlayerLaunchStore
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.player.SubtitleRequestExtras
import com.nuvio.app.features.player.resolveContentLanguage
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.player.sanitizePlaybackResponseHeaders
import com.nuvio.app.features.servers.ServerPlayback
import com.nuvio.app.features.servers.serverPlaybackMessage
import com.nuvio.app.features.streams.StreamAutoPlayPolicy
import com.nuvio.app.features.streams.StreamingMode
import com.nuvio.app.features.usenet.UsenetPlayback
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamLaunchStore
import com.nuvio.app.features.streams.PLAYBACK_STREAM_SEARCH_MAX_AGE_MS
import com.nuvio.app.features.streams.STREAM_SEARCH_MAX_AGE_MS
import com.nuvio.app.features.streams.hasFreshSearch
import com.nuvio.app.features.streams.StreamLinkCacheRepository
import com.nuvio.app.features.streams.StreamsRepository
import com.nuvio.app.features.streams.resolveStreamResumeState
import com.nuvio.app.features.streams.shouldShowAutoPlayLoading
import com.nuvio.app.features.streams.shouldUseLandscapeAutoPlayLoading
import com.nuvio.app.features.streams.StreamsUiState
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.navigation.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private const val CONTINUE_WATCHING_REUSE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L

private data class PendingP2pStreamOpen(
    val stream: StreamItem,
    val resumePositionMs: Long?,
    val resumeProgressFraction: Float?,
    val forceExternal: Boolean,
    val forceInternal: Boolean,
    val isAutoPlay: Boolean,
)

@Composable
internal fun StreamDestination(
    route: StreamRoute,
    navController: NuvioNavigator,
    p2pEnabled: Boolean,
    openExternalPlayback: suspend (PlayerLaunch) -> Boolean,
    openExternalStreamUrl: (String) -> Boolean,
    onLandscapeLoadingChanged: (Boolean) -> Unit,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    val launch = remember(route.launchId) {
        StreamLaunchStore.get(route.launchId)
    }
    if (launch == null) {
        LaunchedEffect(route.launchId) {
            onBack()
        }
        return
    }
    val pauseDescription = launch.pauseDescription
    val streamRouteScope = rememberCoroutineScope()
    var autoPlayNavigationStarted by remember(route.launchId) { mutableStateOf(false) }
    var preparingServerStream by remember(route.launchId) { mutableStateOf(false) }
    /** What automatic Usenet fallback is trying, shown while it prepares the next release. */
    var usenetFallbackMessage by remember(route.launchId) { mutableStateOf<String?>(null) }
    var pendingP2pStreamOpen by remember { mutableStateOf<PendingP2pStreamOpen?>(null) }
    val shouldResolveEpisodeVideoId =
        launch.parentMetaId != null &&
            launch.seasonNumber != null &&
            launch.episodeNumber != null
    var effectiveVideoId by rememberSaveable(
        launch.videoId,
        launch.parentMetaId,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        mutableStateOf(launch.videoId)
    }
    var hasResolvedVideoId by rememberSaveable(
        launch.videoId,
        launch.parentMetaId,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        mutableStateOf(!shouldResolveEpisodeVideoId)
    }

    LaunchedEffect(
        launch.videoId,
        launch.parentMetaId,
        launch.parentMetaType,
        launch.type,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        effectiveVideoId = launch.videoId
        if (!shouldResolveEpisodeVideoId) {
            hasResolvedVideoId = true
            return@LaunchedEffect
        }

        hasResolvedVideoId = false
        val metaType = launch.parentMetaType ?: launch.type
        val metaId = launch.parentMetaId ?: return@LaunchedEffect
        val resolvedVideoId = runCatching {
            MetaDetailsRepository.fetch(metaType, metaId)
        }.getOrNull()
            ?.videos
            ?.firstOrNull { video ->
                video.season == launch.seasonNumber &&
                    video.episode == launch.episodeNumber
            }
            ?.id
            ?.takeIf { it.isNotBlank() }

        effectiveVideoId = resolvedVideoId ?: launch.videoId
        hasResolvedVideoId = true
    }

    val playerSettings by PlayerSettingsRepository.uiState.collectAsStateWithLifecycle()

    fun p2pSentinelUrl(infoHash: String, fileIdx: Int?): String =
        "torrent://$infoHash${fileIdx?.let { "?index=$it" }.orEmpty()}"

    fun resolveLaunchContentLanguage(fallbackLanguage: String? = null): String? {
        val meta = MetaDetailsRepository.peek(
            type = launch.parentMetaType ?: launch.type,
            id = launch.parentMetaId ?: effectiveVideoId,
        )
        return resolveContentLanguage(
            language = meta?.language?.takeIf { it.isNotBlank() } ?: fallbackLanguage,
            country = meta?.country,
        )
    }

    suspend fun serverResumePositionMs(stream: StreamItem): Long? {
        if (stream.serverTarget == null || launch.startFromBeginning) return null
        val saved = WatchProgressRepository.progressForVideo(
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
        )
        return ServerPlayback.newerResumePositionMs(stream.playableDirectUrl, saved?.lastUpdatedEpochMs)
    }

    fun openP2pStream(
        stream: StreamItem,
        resolvedResumePositionMs: Long?,
        resolvedResumeProgressFraction: Float?,
        replaceStreamRoute: Boolean,
    ) {
        val infoHash = stream.p2pInfoHash ?: return
        val sentinelUrl = p2pSentinelUrl(infoHash, stream.p2pFileIdx)
        run {
            val cacheKey = StreamLinkCacheRepository.contentKey(
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                season = launch.seasonNumber,
                episode = launch.episodeNumber,
            )
            StreamLinkCacheRepository.save(
                contentKey = cacheKey,
                url = "",
                streamName = stream.streamLabel,
                addonName = stream.addonName,
                addonId = stream.addonId,
                requestHeaders = emptyMap(),
                responseHeaders = emptyMap(),
                filename = stream.behaviorHints.filename,
                videoHash = stream.behaviorHints.videoHash,
                videoSize = stream.behaviorHints.videoSize,
                infoHash = infoHash,
                fileIdx = stream.p2pFileIdx,
                sources = stream.sources,
                bingeGroup = stream.behaviorHints.bingeGroup,
                contentLanguage = resolveLaunchContentLanguage(),
                addonLogo = stream.addonLogo,
                streamDescription = stream.streamSubtitle,
            )
        }
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = sentinelUrl,
            sourceHeaders = emptyMap(),
            sourceResponseHeaders = emptyMap(),
            streamType = stream.streamType,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = stream.streamLabel,
            streamSubtitle = stream.streamSubtitle,
            bingeGroup = stream.behaviorHints.bingeGroup,
            pauseDescription = pauseDescription,
            providerName = stream.addonName,
            providerAddonId = stream.addonId,
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            torrentInfoHash = infoHash,
            torrentFileIdx = stream.p2pFileIdx,
            torrentFilename = stream.behaviorHints.filename,
            torrentTrackers = stream.p2pTrackers,
            subtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints),
            initialPositionMs = resolvedResumePositionMs ?: 0L,
            initialProgressFraction = resolvedResumeProgressFraction,
            contentLanguage = resolveLaunchContentLanguage(),
            sourceFilename = stream.behaviorHints.filename,
            stream = stream,
        )

        autoPlayNavigationStarted = replaceStreamRoute
        val launchId = PlayerLaunchStore.put(playerLaunch)
        StreamsRepository.cancelLoading()
        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
            if (replaceStreamRoute) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    }

    fun requestOrOpenP2pStream(
        stream: StreamItem,
        resolvedResumePositionMs: Long?,
        resolvedResumeProgressFraction: Float?,
        forceExternal: Boolean,
        forceInternal: Boolean,
        isAutoPlay: Boolean,
    ) {
        if (stream.p2pInfoHash == null) {
            if (isAutoPlay) StreamsRepository.skipAutoPlayStream(stream)
            return
        }
        if (!P2pSettingsRepository.isVisible) {
            if (isAutoPlay) StreamsRepository.skipAutoPlayStream(stream)
            return
        }
        if (!p2pEnabled) {
            pendingP2pStreamOpen = PendingP2pStreamOpen(
                stream = stream,
                resumePositionMs = resolvedResumePositionMs,
                resumeProgressFraction = resolvedResumeProgressFraction,
                forceExternal = forceExternal,
                forceInternal = forceInternal,
                isAutoPlay = isAutoPlay,
            )
            return
        }
        openP2pStream(
            stream = stream,
            resolvedResumePositionMs = resolvedResumePositionMs,
            resolvedResumeProgressFraction = resolvedResumeProgressFraction,
            replaceStreamRoute = isAutoPlay,
        )
    }

    var reuseHandled by rememberSaveable(launch.videoId, effectiveVideoId) { mutableStateOf(false) }
    var reuseNavigated by remember { mutableStateOf(false) }
    LaunchedEffect(effectiveVideoId, hasResolvedVideoId, playerSettings.streamReuseLastLinkEnabled, launch.manualSelection) {
        if (!hasResolvedVideoId) return@LaunchedEffect
        if (reuseHandled) return@LaunchedEffect
        reuseHandled = true
        if (launch.manualSelection) return@LaunchedEffect
        if (!playerSettings.streamReuseLastLinkEnabled && !launch.fromContinueWatching) return@LaunchedEffect
        val cacheKey = StreamLinkCacheRepository.contentKey(
            type = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId,
            season = launch.seasonNumber,
            episode = launch.episodeNumber,
        )
        val configuredMaxAgeMs = playerSettings.streamReuseLastLinkCacheHours * 60L * 60L * 1000L
        // Continue Watching resumes keep reusing the last picked stream for up to 7 days.
        val maxAgeMs = if (launch.fromContinueWatching) {
            maxOf(configuredMaxAgeMs, CONTINUE_WATCHING_REUSE_MAX_AGE_MS)
        } else {
            configuredMaxAgeMs
        }
        val cached = StreamLinkCacheRepository.getValid(cacheKey, maxAgeMs)
            ?.takeIf { StreamingMode.mayReplay(it.addonId, it.addonName, effectiveVideoId) }
        if (cached != null && !cached.nzbUrl.isNullOrBlank()) {
            // A built-in Usenet release opens again with today's providers, unless it cannot or has
            // failed for good since; the list then shows as usual.
            val restored = UsenetPlayback.restoreForReuse(cached, series = !launch.type.equals("movie", ignoreCase = true))
                ?: return@LaunchedEffect
            reuseNavigated = true
            preparingServerStream = true
            // The engine opens it on the route's scope: resolving the video ID can restart this effect.
            streamRouteScope.launch {
                usenetFallbackMessage = getString(Res.string.usenet_opening)
                val prepared = try {
                    UsenetPlayback.prepare(restored, launch.seasonNumber, launch.episodeNumber)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    NuvioToastController.show(UsenetPlayback.failureMessage(error))
                    null
                } finally {
                    preparingServerStream = false
                    usenetFallbackMessage = null
                }
                val sourceUrl = prepared?.playableDirectUrl
                if (prepared == null || sourceUrl == null) {
                    StreamLinkCacheRepository.remove(cacheKey)
                    reuseNavigated = false
                    return@launch
                }
                UsenetPlayback.rememberForReuse(cacheKey, restored, resolveLaunchContentLanguage(cached.contentLanguage))
                val playerLaunch = PlayerLaunch(
                    profileId = launch.profileId,
                    title = launch.title,
                    sourceUrl = sourceUrl,
                    sourceHeaders = emptyMap(),
                    sourceResponseHeaders = emptyMap(),
                    externalSubtitles = prepared.externalSubtitles,
                    streamType = prepared.streamType,
                    logo = launch.logo,
                    poster = launch.poster,
                    background = launch.background,
                    seasonNumber = launch.seasonNumber,
                    episodeNumber = launch.episodeNumber,
                    episodeTitle = launch.episodeTitle,
                    episodeThumbnail = launch.episodeThumbnail,
                    streamTitle = prepared.streamLabel,
                    streamSubtitle = prepared.streamSubtitle,
                    bingeGroup = prepared.behaviorHints.bingeGroup,
                    pauseDescription = pauseDescription,
                    providerName = prepared.addonName,
                    providerAddonId = prepared.addonId,
                    contentType = launch.type,
                    videoId = effectiveVideoId,
                    parentMetaId = launch.parentMetaId ?: effectiveVideoId,
                    parentMetaType = launch.parentMetaType ?: launch.type,
                    initialPositionMs = launch.resumePositionMs ?: 0L,
                    initialProgressFraction = launch.resumeProgressFraction,
                    subtitleExtras = SubtitleRequestExtras.from(prepared.behaviorHints, sourceUrl),
                    contentLanguage = resolveLaunchContentLanguage(cached.contentLanguage),
                    sourceFilename = prepared.behaviorHints.filename,
                    stream = prepared,
                    sourceAutoSelected = true,
                )
                if (playerSettings.externalPlayerEnabled) {
                    val launched = openExternalPlayback(playerLaunch)
                    StreamsRepository.cancelLoading()
                    StreamsRepository.setOverlayVisible(false)
                    if (launched) onBack() else reuseNavigated = false
                    return@launch
                }
                StreamsRepository.clear()
                autoPlayNavigationStarted = true
                val launchId = PlayerLaunchStore.put(playerLaunch)
                navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
                    popUpTo<StreamRoute> { inclusive = true }
                }
            }
            return@LaunchedEffect
        }
        if (cached != null) {
            if (cached.url.isBlank() && !cached.infoHash.isNullOrBlank()) {
                val cachedStream = StreamItem(
                    name = cached.streamName,
                    description = cached.streamDescription,
                    url = null,
                    infoHash = cached.infoHash,
                    fileIdx = cached.fileIdx,
                    sources = cached.sources,
                    addonName = cached.addonName,
                    addonId = cached.addonId,
                    addonLogo = cached.addonLogo,
                    behaviorHints = StreamBehaviorHints(
                        filename = cached.filename,
                        videoSize = cached.videoSize,
                        bingeGroup = cached.bingeGroup,
                    ),
                )
                requestOrOpenP2pStream(
                    stream = cachedStream,
                    resolvedResumePositionMs = launch.resumePositionMs,
                    resolvedResumeProgressFraction = launch.resumeProgressFraction,
                    forceExternal = false,
                    forceInternal = true,
                    isAutoPlay = true,
                )
                reuseNavigated = true
                return@LaunchedEffect
            }
            val playerLaunch = PlayerLaunch(
                profileId = launch.profileId,
                title = launch.title,
                sourceUrl = cached.url,
                sourceHeaders = sanitizePlaybackHeaders(cached.requestHeaders),
                sourceResponseHeaders = sanitizePlaybackResponseHeaders(cached.responseHeaders),
                externalSubtitles = cached.subtitles,
                streamType = cached.streamType,
                logo = launch.logo,
                poster = launch.poster,
                background = launch.background,
                seasonNumber = launch.seasonNumber,
                episodeNumber = launch.episodeNumber,
                episodeTitle = launch.episodeTitle,
                episodeThumbnail = launch.episodeThumbnail,
                streamTitle = cached.streamName,
                streamSubtitle = cached.streamDescription,
                bingeGroup = cached.bingeGroup,
                pauseDescription = pauseDescription,
                providerName = cached.addonName,
                providerAddonId = cached.addonId,
                contentType = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId ?: effectiveVideoId,
                parentMetaType = launch.parentMetaType ?: launch.type,
                initialPositionMs = launch.resumePositionMs ?: 0L,
                initialProgressFraction = launch.resumeProgressFraction,
                subtitleExtras = SubtitleRequestExtras.from(
                    StreamBehaviorHints(filename = cached.filename, videoHash = cached.videoHash, videoSize = cached.videoSize),
                ),
                contentLanguage = resolveLaunchContentLanguage(cached.contentLanguage),
                sourceFilename = cached.filename,
                stream = StreamItem(
                    name = cached.streamName,
                    description = cached.streamDescription,
                    url = cached.url,
                    infoHash = cached.infoHash,
                    fileIdx = cached.fileIdx,
                    addonName = cached.addonName,
                    addonId = cached.addonId,
                    addonLogo = cached.addonLogo,
                    streamType = cached.streamType,
                    behaviorHints = StreamBehaviorHints(
                        filename = cached.filename,
                        videoSize = cached.videoSize,
                        bingeGroup = cached.bingeGroup,
                        clearKeys = cached.clearKeys,
                    ),
                ),
                sourceFromLinkCache = true,
                sourceAutoSelected = true,
            )
            if (externalPlayerSupported && playerSettings.externalPlayerEnabled && cached.clearKeys == null) {
                reuseNavigated = true
                val launched = openExternalPlayback(playerLaunch)
                StreamsRepository.cancelLoading()
                StreamsRepository.setOverlayVisible(false)
                if (launched) onBack() else reuseNavigated = false
                return@LaunchedEffect
            }
            StreamsRepository.clear()
            reuseNavigated = true
            autoPlayNavigationStarted = true
            val launchId = PlayerLaunchStore.put(playerLaunch)
            navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    }

    val streamsUiState by StreamsRepository.uiState.collectAsStateWithLifecycle()

    // The player's Sources panel starts from the links this screen already fetched instead of scraping again.
    fun seedPlayerSources() {
        com.nuvio.app.features.player.PlayerStreamsRepository.seedSources(
            type = launch.type,
            videoId = effectiveVideoId,
            season = launch.seasonNumber,
            episode = launch.episodeNumber,
            groups = streamsUiState.groups,
            searchCompletedAtMs = streamsUiState.searchCompletedAtMs,
        )
    }
    // The player opens with its Sources panel; this route never shows a list of its own.
    fun forwardToSources() {
        if (autoPlayNavigationStarted) return
        autoPlayNavigationStarted = true
        val resume = resolveStreamResumeState(
            progress = WatchProgressRepository.progressForVideo(
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                seasonNumber = launch.seasonNumber,
                episodeNumber = launch.episodeNumber,
            ),
            initialPositionMs = launch.resumePositionMs,
            initialProgressFraction = launch.resumeProgressFraction,
            startFromBeginning = launch.startFromBeginning,
        )
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = "",
            streamType = null,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = "",
            pauseDescription = pauseDescription,
            providerName = "",
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            initialPositionMs = resume.positionMs ?: 0L,
            initialProgressFraction = resume.progressFraction,
            contentLanguage = resolveLaunchContentLanguage(),
            openSourcesOnStart = true,
        )
        seedPlayerSources()
        StreamsRepository.cancelLoading()
        StreamsRepository.setOverlayVisible(false)
        val launchId = PlayerLaunchStore.put(playerLaunch)
        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
            popUpTo<StreamRoute> { inclusive = true }
        }
    }

    val expectedStreamsRequestToken = StreamsRepository.requestToken(
        type = launch.type,
        videoId = effectiveVideoId,
        season = launch.seasonNumber,
        episode = launch.episodeNumber,
        manualSelection = launch.manualSelection,
    )
    val showLoadingScreen = autoPlayNavigationStarted || preparingServerStream || streamsUiState.shouldShowAutoPlayLoading(
        expectedRequestToken = expectedStreamsRequestToken,
        settings = playerSettings,
        manualSelection = launch.manualSelection,
    )
    val useLandscapeLoading = autoPlayNavigationStarted || streamsUiState.shouldUseLandscapeAutoPlayLoading(
        expectedRequestToken = expectedStreamsRequestToken,
        settings = playerSettings,
        manualSelection = launch.manualSelection,
    )
    SideEffect { onLandscapeLoadingChanged(useLandscapeLoading) }

    val searchMaxAgeMs = if (launch.fromContinueWatching) PLAYBACK_STREAM_SEARCH_MAX_AGE_MS else STREAM_SEARCH_MAX_AGE_MS
    val hasFreshSearch = streamsUiState.hasFreshSearch(searchMaxAgeMs)
    var autoPlayHandled by rememberSaveable(launch.videoId, effectiveVideoId) { mutableStateOf(false) }
    LaunchedEffect(
        streamsUiState.autoPlayStream,
        streamsUiState.requestToken,
        expectedStreamsRequestToken,
        hasFreshSearch,
        reuseHandled,
        reuseNavigated,
        launch.manualSelection,
    ) {
        if (!reuseHandled) return@LaunchedEffect
        if (launch.manualSelection) return@LaunchedEffect
        if (reuseNavigated) return@LaunchedEffect
        if (autoPlayHandled) return@LaunchedEffect
        if (!streamsUiState.hasFreshSearch(searchMaxAgeMs) || streamsUiState.requestToken != expectedStreamsRequestToken) {
            return@LaunchedEffect
        }
        val selectedStream = streamsUiState.autoPlayStream ?: return@LaunchedEffect
        val stream = if (selectedStream.needsUsenetPreparation) {
            StreamsRepository.setOverlayVisible(true, getString(Res.string.usenet_opening))
            runCatching { UsenetPlayback.prepare(selectedStream, launch.seasonNumber, launch.episodeNumber) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { error ->
                    if (!StreamsRepository.skipAutoPlayStream(selectedStream)) {
                        NuvioToastController.show(UsenetPlayback.failureMessage(error))
                    }
                    return@LaunchedEffect
                }
        } else if (selectedStream.needsServerPreparation) {
            StreamsRepository.setOverlayVisible(true, getString(Res.string.player_loading_preparing))
            runCatching { ServerPlayback.prepare(selectedStream) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { error ->
                    if (!StreamsRepository.skipAutoPlayStream(selectedStream)) {
                        NuvioToastController.show(error.serverPlaybackMessage())
                    }
                    return@LaunchedEffect
                }
        } else if (DirectDebridPlaybackResolver.shouldResolveToPlayableStream(selectedStream)) {
            StreamsRepository.setOverlayVisible(true, getString(Res.string.debrid_resolving_stream))
            when (
                val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(
                    stream = selectedStream,
                    season = launch.seasonNumber,
                    episode = launch.episodeNumber,
                )
            ) {
                is DirectDebridPlayableResult.Success -> resolved.stream
                else -> {
                    val hasNextCandidate = StreamsRepository.skipAutoPlayStream(selectedStream)
                    if (!hasNextCandidate) {
                        resolved.toastMessage()?.let { NuvioToastController.show(it) }
                    }
                    if (!hasNextCandidate && resolved == DirectDebridPlayableResult.Stale) {
                        StreamsRepository.reload(
                            type = launch.type,
                            videoId = effectiveVideoId,
                            parentMetaId = launch.parentMetaId,
                            season = launch.seasonNumber,
                            episode = launch.episodeNumber,
                            manualSelection = launch.manualSelection,
                        )
                    }
                    return@LaunchedEffect
                }
            }
        } else {
            selectedStream
        }
        val sourceUrl = stream.playableDirectUrl
        if (sourceUrl == null && stream.needsLocalDebridResolve && stream.p2pInfoHash != null) {
            autoPlayHandled = true
            if (!P2pSettingsRepository.isVisible) {
                StreamsRepository.consumeAutoPlay()
                forwardToSources()
                return@LaunchedEffect
            }
            requestOrOpenP2pStream(
                stream = stream,
                resolvedResumePositionMs = launch.resumePositionMs,
                resolvedResumeProgressFraction = launch.resumeProgressFraction,
                forceExternal = false,
                forceInternal = true,
                isAutoPlay = true,
            )
            StreamsRepository.consumeAutoPlay()
            return@LaunchedEffect
        }
        if (sourceUrl == null) {
            StreamsRepository.skipAutoPlayStream(selectedStream)
            return@LaunchedEffect
        }
        autoPlayHandled = true
        val serverResumeMs = serverResumePositionMs(stream)
        if (stream.serverTarget == null) {
            val cacheKey = StreamLinkCacheRepository.contentKey(
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                season = launch.seasonNumber,
                episode = launch.episodeNumber,
            )
            StreamLinkCacheRepository.save(
                contentKey = cacheKey,
                url = sourceUrl,
                streamName = stream.streamLabel,
                addonName = stream.addonName,
                addonId = stream.addonId,
                requestHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
                subtitles = stream.externalSubtitles,
                responseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
                filename = stream.behaviorHints.filename,
                videoHash = stream.behaviorHints.videoHash,
                videoSize = stream.behaviorHints.videoSize,
                infoHash = stream.p2pInfoHash,
                fileIdx = stream.p2pFileIdx,
                bingeGroup = stream.behaviorHints.bingeGroup,
                streamType = stream.streamType,
                contentLanguage = resolveLaunchContentLanguage(),
                addonLogo = stream.addonLogo,
                streamDescription = stream.streamSubtitle,
                clearKeys = stream.behaviorHints.clearKeys,
            )
        }
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = sourceUrl,
            sourceHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
            sourceResponseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
            externalSubtitles = stream.externalSubtitles,
            streamType = stream.streamType,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = stream.streamLabel,
            streamSubtitle = stream.streamSubtitle,
            bingeGroup = stream.behaviorHints.bingeGroup,
            pauseDescription = pauseDescription,
            providerName = stream.addonName,
            providerAddonId = stream.addonId,
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            initialPositionMs = serverResumeMs ?: launch.resumePositionMs ?: 0L,
            initialProgressFraction = launch.resumeProgressFraction.takeIf { serverResumeMs == null },
            subtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints, sourceUrl),
            contentLanguage = resolveLaunchContentLanguage(),
            sourceFilename = stream.behaviorHints.filename,
            stream = stream,
            sourceAutoSelected = true,
        )
        if (externalPlayerSupported && playerSettings.externalPlayerEnabled && stream.serverTarget == null && stream.behaviorHints.clearKeys == null) {
            val launched = openExternalPlayback(playerLaunch)
            StreamsRepository.consumeAutoPlay()
            StreamsRepository.cancelLoading()
            if (launched) onBack() else forwardToSources()
            return@LaunchedEffect
        }
        StreamsRepository.consumeAutoPlay()
        StreamsRepository.cancelLoading()
        autoPlayNavigationStarted = true
        seedPlayerSources()
        val launchId = PlayerLaunchStore.put(playerLaunch)
        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
            popUpTo<StreamRoute> { inclusive = true }
        }
    }

    val autoPickEnabled = !launch.manualSelection && StreamAutoPlayPolicy.isEffectivelyEnabled(playerSettings)
    LaunchedEffect(
        effectiveVideoId,
        hasResolvedVideoId,
        autoPickEnabled,
        launch.type,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        if (!hasResolvedVideoId || !autoPickEnabled) return@LaunchedEffect
        StreamsRepository.load(
            type = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            season = launch.seasonNumber,
            episode = launch.episodeNumber,
            manualSelection = launch.manualSelection,
            fromContinueWatching = launch.fromContinueWatching,
        )
    }
    // Nothing will be picked automatically: manual choice, auto-play off, or no playable link.
    val showSourcesNow = hasResolvedVideoId && reuseHandled && !reuseNavigated && pendingP2pStreamOpen == null &&
        (
            !autoPickEnabled || (
                !autoPlayHandled &&
                    streamsUiState.requestToken == expectedStreamsRequestToken &&
                    streamsUiState.autoPlayDecided &&
                    !streamsUiState.isDirectAutoPlayFlow &&
                    streamsUiState.autoPlayStream == null
                )
            )
    LaunchedEffect(showSourcesNow) {
        if (showSourcesNow) forwardToSources()
    }

    if (!hasResolvedVideoId) {
        // Desktop: anime (and anything still resolving its episode id) gets the same backdrop +
        // logo screen as movies instead of a bare spinner, so there is no extra screen in between.
        if (showLoadingScreen || isDesktop) {
            StreamLoadingScreen(
                launch = launch,
                state = StreamsUiState(),
                showStatus = playerSettings.showPlayerLoadingStatus,
                resolvingDebridStream = false,
                onBack = onBack,
            )
            return
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            NuvioLoadingIndicator()
        }
        return
    }

    LaunchedEffect(reuseNavigated) {
        if (reuseNavigated) {
            StreamsRepository.setOverlayVisible(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        pendingP2pStreamOpen?.let { pending ->
            P2pConsentDialog(
                onEnableP2p = {
                    P2pSettingsRepository.setP2pEnabled(true)
                    pendingP2pStreamOpen = null
                    openP2pStream(
                        stream = pending.stream,
                        resolvedResumePositionMs = pending.resumePositionMs,
                        resolvedResumeProgressFraction = pending.resumeProgressFraction,
                        replaceStreamRoute = pending.isAutoPlay,
                    )
                },
                onDismiss = {
                    pendingP2pStreamOpen = null
                    if (pending.isAutoPlay) {
                        StreamsRepository.skipAutoPlayStream(pending.stream)
                        StreamsRepository.consumeAutoPlay()
                        forwardToSources()
                    }
                },
            )
        }
        StreamLoadingScreen(
            launch = launch,
            state = streamsUiState.takeIf { it.requestToken == expectedStreamsRequestToken } ?: StreamsUiState(),
            showStatus = playerSettings.showPlayerLoadingStatus,
            resolvingDebridStream = false,
            onBack = onBack,
            preparingPlayback = preparingServerStream,
            preparingMessage = usenetFallbackMessage,
        )
    }
}
