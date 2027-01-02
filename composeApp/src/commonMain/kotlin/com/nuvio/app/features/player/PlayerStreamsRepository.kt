package com.nuvio.app.features.player

import com.nuvio.app.features.sports.isSportsVideoId
import co.touchlab.kermit.Logger
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.debrid.DebridSettingsRepository
import com.nuvio.app.features.debrid.DebridStreamPresentation
import com.nuvio.app.features.debrid.DirectDebridStreamPreparer
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.plugins.PluginsUiState
import com.nuvio.app.features.streams.CINEMA_ID
import com.nuvio.app.features.streams.PlaybackSources
import com.nuvio.app.features.streams.StreamingMode
import com.nuvio.app.features.streams.cinemaSources
import com.nuvio.app.features.streams.CINEMA_MANIFEST
import com.nuvio.app.features.servers.ServerStreams
import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.InstalledStreamAddonTarget
import com.nuvio.app.features.streams.NativeCinemaSources
import com.nuvio.app.features.streams.StreamAutoPlaySelector
import com.nuvio.app.features.streams.StreamBadgePresentation
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.streams.StreamLoadCompletion
import com.nuvio.app.features.streams.PLAYBACK_STREAM_SEARCH_MAX_AGE_MS
import com.nuvio.app.features.streams.STREAM_SEARCH_MAX_AGE_MS
import com.nuvio.app.features.streams.epochMs
import com.nuvio.app.features.streams.hasFreshSearch
import com.nuvio.app.features.streams.StreamSearchSessions
import com.nuvio.app.features.streams.StreamSearchTargets
import com.nuvio.app.features.streams.withoutPendingGroups
import com.nuvio.app.features.streams.StreamsUiState
import com.nuvio.app.features.streams.sortedForGroupedDisplay
import com.nuvio.app.features.streams.forContent
import com.nuvio.app.features.streams.supportsNativeSources
import com.nuvio.app.features.streams.toTarget
import com.nuvio.app.features.streams.streamAddonInstanceId
import com.nuvio.app.features.streams.supportsStream
import com.nuvio.app.features.streams.toEmptyStateReason
import com.nuvio.app.features.streams.toPluginProviderGroups
import com.nuvio.app.features.usenet.BuiltInUsenetOrder
import com.nuvio.app.features.usenet.UsenetPlayback
import com.nuvio.app.features.usenet.UsenetRepository
import com.nuvio.app.features.usenet.UsenetStreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Dedicated stream fetcher for use inside the player (sources & episodes panels).
 * Uses its own state so it doesn't interfere with the main [StreamsRepository].
 */
object PlayerStreamsRepository {
    private val log = Logger.withTag("PlayerStreamsRepo")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // source panel
    private val _sourceState = MutableStateFlow(StreamsUiState())
    val sourceState: StateFlow<StreamsUiState> = _sourceState.asStateFlow()
    private var sourceJob: Job? = null
    private var sourceRequestKey: String? = null

    // episode streams panel
    private val _episodeStreamsState = MutableStateFlow(StreamsUiState())
    val episodeStreamsState: StateFlow<StreamsUiState> = _episodeStreamsState.asStateFlow()
    private var episodeStreamsJob: Job? = null
    private var episodeStreamsRequestKey: String? = null

    init {
        // A release that just failed for good, or played, is relabelled and moved in both panels.
        scope.launch {
            UsenetPlayback.outcomeChanges.drop(1).collect {
                for (state in listOf(_sourceState, _episodeStreamsState)) {
                    state.update { current ->
                        val groups = UsenetPlayback.arrangeOutcomes(current.groups)
                        if (groups === current.groups) current else current.copy(groups = groups)
                    }
                }
            }
        }
    }

    /** [parentMetaId] is the title's own id, which built-in Usenet maps an anime catalog's episode by. */
    fun loadSources(
        type: String,
        videoId: String,
        season: Int? = null,
        episode: Int? = null,
        forceRefresh: Boolean = false,
        parentMetaId: String? = null,
        forFallback: Boolean = false,
    ) {
        fetchStreams(
            panelName = "sources",
            type = type,
            videoId = videoId,
            season = season,
            episode = episode,
            forceRefresh = forceRefresh,
            parentMetaId = parentMetaId,
            maxCompletedAgeMs = if (forFallback) PLAYBACK_STREAM_SEARCH_MAX_AGE_MS else STREAM_SEARCH_MAX_AGE_MS,
            stateFlow = _sourceState,
            requestKeyHolder = { sourceRequestKey },
            setRequestKey = { sourceRequestKey = it },
            jobHolder = { sourceJob },
            setJob = { sourceJob = it },
        )
    }

    /**
     * Hands the sources the stream screen already fetched to the player's Sources panel, so opening the player does
     * not scrape again. A request with the same title and episode then finds them instead of starting a new search.
     */
    fun seedSources(
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        groups: List<AddonStreamGroup>,
        searchCompletedAtMs: Long?,
    ) {
        if (groups.none { it.streams.isNotEmpty() }) return
        val pluginsGrouped = if (AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.initialize()
            PluginRepository.uiState.value.groupStreamsByRepository
        } else {
            false
        }
        val stillLoading = groups.any { it.isLoading }
        sourceJob?.cancel()
        sourceJob = null
        _sourceState.value = StreamsUiState(
            groups = groups,
            activeAddonIds = groups.map { it.addonId }.toSet(),
            isAnyLoading = stillLoading,
            searchCompletedAtMs = searchCompletedAtMs,
        )
        // A finished search is reused as is; one still running is joined (not seeded) when the panel opens.
        sourceRequestKey = if (stillLoading) {
            null
        } else {
            "$type::$videoId::$season::$episode::pluginsGrouped=$pluginsGrouped::${StreamingMode.sources()}"
        }
    }

    fun loadEpisodeStreams(
        type: String,
        videoId: String,
        season: Int? = null,
        episode: Int? = null,
        forceRefresh: Boolean = false,
        parentMetaId: String? = null,
    ) {
        fetchStreams(
            panelName = "episodeStreams",
            type = type,
            videoId = videoId,
            season = season,
            episode = episode,
            forceRefresh = forceRefresh,
            parentMetaId = parentMetaId,
            stateFlow = _episodeStreamsState,
            requestKeyHolder = { episodeStreamsRequestKey },
            setRequestKey = { episodeStreamsRequestKey = it },
            jobHolder = { episodeStreamsJob },
            setJob = { episodeStreamsJob = it },
        )
    }

    fun stopSourcesLoading() {
        PluginRepository.setLocalPluginSearchPaused(true)
        cancelSourceJob()
    }

    fun pauseSearchForPlayback() {
        PluginRepository.setLocalPluginSearchPaused(true)
        cancelSourceJob()
        cancelEpisodeStreamsJob()
    }

    private fun cancelSourceJob() {
        val job = sourceJob ?: return
        job.cancel()
        sourceJob = null
        // Keep the request key when sources were already found. Clearing it made the next
        // loadSources (every auto-fallback attempt and every Sources panel open) wipe the list and
        // search again, so the panel kept cycling between spinners and results.
        if (_sourceState.value.searchCompletedAtMs == null) sourceRequestKey = null
        _sourceState.update { current ->
            current.copy(
                isAnyLoading = false,
                groups = current.groups.map { group ->
                    if (group.isLoading) group.copy(isLoading = false) else group
                },
            )
        }
    }

    private fun cancelEpisodeStreamsJob() {
        val job = episodeStreamsJob ?: return
        job.cancel()
        episodeStreamsJob = null
        // Keep requestKey and loaded results intact so that a preloaded next
        // episode cache hit is not discarded when the current episode starts
        // playback (pauseSearchForPlayback). Only clear if still loading.
        val current = _episodeStreamsState.value
        if (current.isAnyLoading) {
            episodeStreamsRequestKey = null
            _episodeStreamsState.update {
                it.copy(
                    isAnyLoading = false,
                    groups = it.groups.map { group ->
                        if (group.isLoading) group.copy(isLoading = false) else group
                    },
                )
            }
        }
    }

    fun selectSourceFilter(addonId: String?) {
        _sourceState.update { it.copy(selectedFilter = addonId) }
    }

    fun selectEpisodeStreamsFilter(addonId: String?) {
        _episodeStreamsState.update { it.copy(selectedFilter = addonId) }
    }

    fun clearEpisodeStreams() {
        PluginRepository.setLocalPluginSearchPaused(true)
        episodeStreamsJob?.cancel()
        episodeStreamsRequestKey = null
        _episodeStreamsState.value = StreamsUiState()
    }

    fun clearAll() {
        PluginRepository.setLocalPluginSearchPaused(true)
        sourceJob?.cancel()
        sourceRequestKey = null
        _sourceState.value = StreamsUiState()
        clearEpisodeStreams()
    }

    private fun fetchStreams(
        panelName: String,
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        forceRefresh: Boolean,
        parentMetaId: String?,
        maxCompletedAgeMs: Long = STREAM_SEARCH_MAX_AGE_MS,
        stateFlow: MutableStateFlow<StreamsUiState>,
        requestKeyHolder: () -> String?,
        setRequestKey: (String?) -> Unit,
        jobHolder: () -> Job?,
        setJob: (Job) -> Unit,
    ) {
        val pluginUiState = if (AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.initialize()
            PluginRepository.uiState.value
        } else {
            PluginsUiState(pluginsEnabled = false)
        }
        val playbackSources = StreamingMode.sources()
        val requestKey =
            "$type::$videoId::$season::$episode::pluginsGrouped=${pluginUiState.groupStreamsByRepository}::$playbackSources"
        PluginRepository.setLocalPluginSearchPaused(false)
        val current = stateFlow.value
        val cachedKey = requestKeyHolder()
        if (
            !forceRefresh &&
            cachedKey == requestKey &&
            current.hasFreshSearch(maxCompletedAgeMs)
        ) {
            log.d { "skip $panelName request=$requestKey reason=already-active ${current.streamDiagnostics()}" }
            return
        }

        log.d { "start $panelName request=$requestKey force=$forceRefresh previous=${current.streamDiagnostics()}" }
        setRequestKey(requestKey)
        jobHolder()?.cancel()
        stateFlow.value = StreamsUiState()

        val streamBadgeRules = StreamBadgeSettingsRepository.snapshot()
        val embeddedStreams = MetaDetailsRepository.findEmbeddedStreams(videoId)
        if (embeddedStreams.isNotEmpty()) {
            log.d { "using embedded $panelName request=$requestKey streams=${embeddedStreams.size}" }
            val group = AddonStreamGroup(
                addonName = embeddedStreams.first().addonName,
                addonId = "embedded",
                streams = embeddedStreams,
                isLoading = false,
            )
            val presentedGroup = StreamBadgePresentation.apply(
                groups = listOf(group),
                rules = streamBadgeRules,
            ).firstOrNull() ?: group
            stateFlow.value = StreamsUiState(
                groups = listOf(presentedGroup),
                activeAddonIds = setOf("embedded"),
                isAnyLoading = false,
                searchCompletedAtMs = epochMs(),
            )
            log.d { "finish $panelName request=$requestKey reason=embedded ${stateFlow.value.streamDiagnostics()}" }
            return
        }

        val isNativeServerRequest = ServerStreams.isNativeRequest(videoId)
        val serverSources = ServerStreams.sources(type, videoId, season, episode, forceRefresh)
            .filter { it.addonId != CINEMA_ID || playbackSources != PlaybackSources.UserInstalled }
        val preferredGroupIds = serverSources.filter { it.preferred }.mapTo(mutableSetOf()) { it.addonId }
        val installedAddons = if (isNativeServerRequest) {
            emptyList()
        } else {
            StreamingMode.addons(playbackSources, AddonRepository.uiState.value.addons.enabledAddons(), videoId)
        }
        PlayerSettingsRepository.ensureLoaded()
        val playerSettings = PlayerSettingsRepository.uiState.value
        val debridSettings = DebridSettingsRepository.snapshot()
        val pluginScrapers = if (!isNativeServerRequest && !isSportsVideoId(videoId)) {
            StreamingMode.scrapersForType(playbackSources, type).forContent(videoId)
        } else {
            emptyList()
        }
        val pluginProviderGroups = pluginScrapers.toPluginProviderGroups(
            repositories = pluginUiState.repositories,
            groupByRepository = pluginUiState.groupStreamsByRepository,
        )
        // The same targets as the stream screen, so both share one search.
        val usenetSource = if (isNativeServerRequest) null else UsenetStreamSource.create(type, videoId, season, episode, parentMetaId)

        // Same built-in sources as the stream screen, so both share one search.
        val nativeTargets = if (
            playbackSources != PlaybackSources.UserInstalled && !isNativeServerRequest && supportsNativeSources(type, videoId)
        ) {
            NativeCinemaSources.providers().map { it.toTarget() }
        } else {
            emptyList()
        }

        if (installedAddons.isEmpty() && pluginProviderGroups.isEmpty() && serverSources.isEmpty() && nativeTargets.isEmpty()) {
            stateFlow.value = StreamsUiState(
                isAnyLoading = false,
                searchCompletedAtMs = epochMs(),
                emptyStateReason = com.nuvio.app.features.streams.StreamsEmptyStateReason.NoAddonsInstalled,
            )
            log.d { "finish $panelName request=$requestKey reason=no-addons ${stateFlow.value.streamDiagnostics()}" }
            return
        }

        val streamAddons = installedAddons
            .mapNotNull { addon ->
                val manifest = addon.manifest ?: return@mapNotNull null
                if (manifest.transportUrl == CINEMA_MANIFEST) return@mapNotNull null
                if (!manifest.supportsStream(type, videoId)) return@mapNotNull null

                InstalledStreamAddonTarget(
                    addonName = addon.displayTitle.ifBlank { manifest.name },
                    addonId = addon.streamAddonInstanceId(manifest.id),
                    manifest = manifest,
                    manifestUrl = addon.manifestUrl,
                )
            }

        if (streamAddons.isEmpty() && pluginProviderGroups.isEmpty() && serverSources.isEmpty() && nativeTargets.isEmpty()) {
            stateFlow.value = StreamsUiState(
                isAnyLoading = false,
                searchCompletedAtMs = epochMs(),
                emptyStateReason = com.nuvio.app.features.streams.StreamsEmptyStateReason.NoCompatibleAddons,
            )
            log.d {
                "finish $panelName request=$requestKey reason=no-compatible-addons " +
                    "installed=${installedAddons.size} ${stateFlow.value.streamDiagnostics()}"
            }
            return
        }

        val searchTargets = StreamSearchTargets(
            type = type,
            videoId = videoId,
            season = season,
            episode = episode,
            streamAddons = streamAddons,
            serverSources = serverSources,
            pluginProviderGroups = pluginProviderGroups,
            nativeProviders = nativeTargets,
        )
        val installedAddonOrder = streamAddons.map { it.addonName }
        val initialGroups = StreamAutoPlaySelector.orderAddonStreams(nativeTargets.map { target ->
            AddonStreamGroup(
                addonName = target.addonName,
                addonId = target.addonId,
                streams = emptyList(),
                isLoading = true,
            )
        } + streamAddons.map { addon ->
            AddonStreamGroup(
                addonName = addon.addonName,
                addonId = addon.addonId,
                streams = emptyList(),
                isLoading = true,
            )
        } + pluginProviderGroups.map { providerGroup ->
            AddonStreamGroup(
                addonName = providerGroup.addonName,
                addonId = providerGroup.addonId,
                streams = emptyList(),
                isLoading = true,
            )
        } + serverSources.map { it.loadingGroup() } + listOfNotNull(usenetSource?.loadingGroup()),
            installedAddonOrder, preferredGroupIds)
        val isInitiallyLoading = initialGroups.any { it.isLoading }
        stateFlow.value = StreamsUiState(
            groups = initialGroups,
            activeAddonIds = initialGroups.map { it.addonId }.toSet(),
            isAnyLoading = isInitiallyLoading,
        )
        log.d { "state $panelName request=$requestKey stage=initial ${stateFlow.value.streamDiagnostics()}" }

        val job = scope.launch {
            val installedAddonIds = streamAddons.map { it.addonId }.toSet()
            val installedAddonNames = installedAddonOrder.toSet()
            val pluginRemainingByAddonId = pluginProviderGroups
                .associate { it.addonId to it.scrapers.size }
                .toMutableMap()
            val pluginFirstErrorByAddonId = mutableMapOf<String, String>()

            fun presentStreamGroup(group: AddonStreamGroup): AddonStreamGroup {
                val arrangedGroup = UsenetPlayback.arrangeOutcomes(group)
                val badgeGroup = StreamBadgePresentation.apply(
                    groups = listOf(arrangedGroup),
                    rules = streamBadgeRules,
                ).firstOrNull() ?: arrangedGroup
                return DebridStreamPresentation.apply(
                    groups = listOf(badgeGroup),
                    settings = debridSettings,
                ).firstOrNull() ?: badgeGroup
            }

            fun publishStreamGroup(group: AddonStreamGroup) {
                var nextState: StreamsUiState? = null
                stateFlow.update { current ->
                    val updated = StreamAutoPlaySelector.orderAddonStreams(
                        groups = current.groups.map { currentGroup ->
                            if (currentGroup.addonId == group.addonId) group else currentGroup
                        },
                        installedOrder = installedAddonOrder,
                        preferredGroupIds = preferredGroupIds,
                    )
                    val anyLoading = updated.any { it.isLoading }
                    current.copy(
                        groups = updated,
                        isAnyLoading = anyLoading,
                        emptyStateReason = updated.toEmptyStateReason(anyLoading),
                    ).also { nextState = it }
                }
                nextState?.let { state ->
                    log.d {
                        "state $panelName request=$requestKey stage=publish addon=${group.addonName} " +
                            "streams=${group.streams.size} loading=${group.isLoading} " +
                            "error=${!group.error.isNullOrBlank()} ${state.streamDiagnostics()}"
                    }
                }
            }

            var searchCompletedAtMs: Long? = null
            StreamSearchSessions.search(
                profileId = ProfileRepository.activeProfileId,
                targets = searchTargets,
                forceRefresh = forceRefresh,
                maxCompletedAgeMs = maxCompletedAgeMs,
                onSearchCompleted = { searchCompletedAtMs = it },
            ).collect { completion ->
                when (completion) {
                    is StreamLoadCompletion.Addon -> {
                        publishStreamGroup(presentStreamGroup(completion.group))
                    }

                    is StreamLoadCompletion.PluginScraper -> {
                        val remaining = (pluginRemainingByAddonId[completion.addonId] ?: 1) - 1
                        pluginRemainingByAddonId[completion.addonId] = remaining.coerceAtLeast(0)
                        if (!completion.error.isNullOrBlank() && pluginFirstErrorByAddonId[completion.addonId].isNullOrBlank()) {
                            pluginFirstErrorByAddonId[completion.addonId] = completion.error
                        }

                        stateFlow.update { current ->
                            val updated = StreamAutoPlaySelector.orderAddonStreams(
                                groups = current.groups.map { group ->
                                    if (group.addonId != completion.addonId) {
                                        group
                                    } else {
                                        val mergedStreams = if (completion.streams.isEmpty()) {
                                            group.streams
                                        } else if (group.addonId.startsWith("native:")) {
                                            group.streams + completion.streams
                                        } else {
                                            (group.streams + completion.streams).sortedForGroupedDisplay()
                                        }
                                        val stillLoading = remaining > 0
                                        val finalError = if (mergedStreams.isEmpty() && !stillLoading) {
                                            pluginFirstErrorByAddonId[completion.addonId]
                                        } else {
                                            null
                                        }
                                        presentStreamGroup(
                                            group.copy(
                                                streams = mergedStreams,
                                                isLoading = stillLoading,
                                                error = finalError,
                                            ),
                                        )
                                    }
                                },
                                installedOrder = installedAddonOrder,
                                preferredGroupIds = preferredGroupIds,
                            )
                            val anyLoading = updated.any { it.isLoading }
                            current.copy(
                                groups = updated,
                                isAnyLoading = anyLoading,
                                emptyStateReason = updated.toEmptyStateReason(anyLoading),
                            )
                        }
                    }
                }
            }

            // A search dropped before it finished leaves its remaining sources without a result.
            stateFlow.update { it.withoutPendingGroups().copy(searchCompletedAtMs = searchCompletedAtMs) }

            launch {
                DirectDebridStreamPreparer.prepare(
                    streams = stateFlow.value.groups
                        .filter { it.addonId in installedAddonIds }
                        .flatMap { it.streams },
                    season = season,
                    episode = episode,
                    playerSettings = playerSettings,
                    installedAddonNames = installedAddonNames,
                ) { original, prepared ->
                    stateFlow.update { current ->
                        current.copy(
                            groups = DirectDebridStreamPreparer.replacePreparedStream(
                                groups = current.groups,
                                original = original,
                                prepared = prepared,
                                eligibleGroupIds = installedAddonIds,
                            ),
                        )
                    }
                }
            }
        }
        setJob(job)
    }
}

private fun StreamsUiState.streamDiagnostics(): String {
    val streamCount = groups.sumOf { it.streams.size }
    val loadingCount = groups.count { it.isLoading }
    val errorCount = groups.count { !it.error.isNullOrBlank() }
    val sampleGroups = groups.take(4).joinToString(prefix = "[", postfix = "]") { group ->
        buildString {
            append(group.addonName)
            append(':')
            append(group.streams.size)
            if (group.isLoading) append(":loading")
            if (!group.error.isNullOrBlank()) append(":error")
        }
    }
    val suffix = if (groups.size > 4) "+${groups.size - 4}" else ""
    return "groups=${groups.size} streams=$streamCount isAnyLoading=$isAnyLoading " +
        "loadingGroups=$loadingCount errorGroups=$errorCount empty=${emptyStateReason ?: "none"} " +
        "sample=$sampleGroups$suffix"
}

private fun com.nuvio.app.features.addons.ManagedAddon.streamAddonInstanceId(manifestId: String): String =
    "addon:$manifestId:$manifestUrl"

