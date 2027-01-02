package com.nuvio.app.features.streams

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.sports.isSportsAddonManifest
import com.nuvio.app.features.sports.sanitizeSportsStreams
import com.nuvio.app.features.debrid.LocalDebridAvailabilityService
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.plugins.pluginContentId
import com.nuvio.app.features.servers.ServerStreamSource
import com.nuvio.app.features.usenet.UsenetStreamSource
import com.nuvio.app.features.tmdb.TmdbService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.nuvio.app.features.plugins.CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.streams_failed_to_load_scraper
import org.jetbrains.compose.resources.getString

/** One source search: the same title, episode and source setup for the same profile. */
internal data class StreamSearchKey(
    val profileId: Int,
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val sourceConfiguration: String,
)

/** The addons, servers and plugin scrapers one search queries. */
internal class StreamSearchTargets(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val streamAddons: List<InstalledStreamAddonTarget>,
    val serverSources: List<ServerStreamSource>,
    val pluginProviderGroups: List<PluginProviderGroup>,
    /** The built-in Usenet search, when it is set up and can search this title. */
    val usenetSource: UsenetStreamSource? = null,
    val nativeProviders: List<NativeProviderTarget> = emptyList(),
    /** The debrid account streams are checked with, as the checked streams are kept with the search. */
    val debridConfiguration: String = LocalDebridAvailabilityService.cacheCheckConfiguration(),
) {
    val totalTasks: Int
        get() = streamAddons.size + serverSources.size + pluginProviderGroups.sumOf { it.scrapers.size } +
            (if (usenetSource != null) 1 else 0) +
            nativeProviders.size

    /** Changes whenever the queried sources or the debrid account change, so a search for an older setup is not reused. */
    val sourceConfiguration: String
        get() = buildList {
            streamAddons.forEach { add("addon:${it.addonId}") }
            serverSources.forEach { add("server:${it.addonId}") }
            usenetSource?.let { add("usenet:${it.configurationKey}") }
            pluginProviderGroups.forEach { group ->
                add("plugin:${group.addonId}:${group.scrapers.joinToString(",") { it.id }}")
            }
            nativeProviders.forEach { add("native:${it.provider.id}") }
            add("debrid:$debridConfiguration")
        }.joinToString("|")
}

internal const val STREAM_SEARCH_MAX_AGE_MS = 120_000L
internal const val PLAYBACK_STREAM_SEARCH_MAX_AGE_MS = 60_000L

internal fun StreamsUiState.hasFreshSearch(maxCompletedAgeMs: Long): Boolean =
    isAnyLoading || searchCompletedAtMs?.let { epochMs() - it <= maxCompletedAgeMs } == true

/**
 * Keeps source searches alive independently of the screens that show them, so the stream screen,
 * the player's sources panel and the next-episode search share one search per title and episode.
 * A search in progress is joined, and a finished one is reused for a short time. Results are
 * memory-only because addon links may expire.
 */
internal object StreamSearchSessions {
    private const val MAX_SESSIONS = 12

    private val log = Logger.withTag("StreamSearchSessions")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val sessions = LinkedHashMap<StreamSearchKey, Session>()

    private data class Progress(
        val completions: List<StreamLoadCompletion> = emptyList(),
        val isComplete: Boolean = false,
        val completedAtMs: Long? = null,
    )

    private class Session(val totalTasks: Int) {
        val progress = MutableStateFlow(Progress())
        var job: Job? = null
    }

    /**
     * Emits every result of the search for [targets], first the ones that already arrived and
     * then new ones, and completes when the search ends. A new search starts only when none is
     * held for the same request, the held results are too old, or [forceRefresh] is set.
     */
    fun search(
        profileId: Int,
        targets: StreamSearchTargets,
        forceRefresh: Boolean,
        maxCompletedAgeMs: Long = STREAM_SEARCH_MAX_AGE_MS,
        onSearchCompleted: (Long?) -> Unit = {},
    ): Flow<StreamLoadCompletion> = flow {
        val key = StreamSearchKey(
            profileId = profileId,
            type = targets.type,
            videoId = targets.videoId,
            season = targets.season,
            episode = targets.episode,
            sourceConfiguration = targets.sourceConfiguration,
        )
        val session = acquire(key, targets, forceRefresh, maxCompletedAgeMs)
        var emitted = 0
        emitAll(
            session.progress.transformWhile { progress ->
                while (emitted < progress.completions.size) {
                    emit(progress.completions[emitted])
                    emitted++
                }
                !progress.isComplete
            },
        )
        onSearchCompleted(session.progress.value.completedAtMs)
    }

    /** Drops every held search, for example after the source setup or the profile changed. */
    suspend fun clear() = mutex.withLock {
        sessions.values.forEach { it.cancel() }
        sessions.clear()
    }

    private suspend fun acquire(
        key: StreamSearchKey,
        targets: StreamSearchTargets,
        forceRefresh: Boolean,
        maxCompletedAgeMs: Long,
    ): Session {
        var created: Session? = null
        val selected = mutex.withLock {
            val completedAtMs = sessions[key]?.progress?.value?.completedAtMs
            val expired = completedAtMs != null &&
                epochMs() - completedAtMs > maxCompletedAgeMs.coerceAtMost(STREAM_SEARCH_MAX_AGE_MS)
            removeExpiredLocked()
            removeObsoleteLocked(key)
            if (forceRefresh || expired) {
                sessions.remove(key)?.cancel()
            } else {
                sessions[key]?.let { existing ->
                    log.d { "Joining source search for ${key.type} ${key.videoId}" }
                    return@withLock existing
                }
            }
            val refreshLinks = forceRefresh || expired || maxCompletedAgeMs < STREAM_SEARCH_MAX_AGE_MS
            Session(targets.totalTasks).also { session ->
                session.job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        coroutineScope {
                            launchStreamSearchTasks(targets, refreshLinks) { completion ->
                                session.progress.update { it.copy(completions = it.completions + completion) }
                            }
                        }
                    } finally {
                        withContext(NonCancellable) { complete(key, session) }
                    }
                }
                sessions[key] = session
                trimLocked()
                created = session
            }
        }
        withContext(NonCancellable) { created?.job?.start() }
        return selected
    }

    private suspend fun complete(key: StreamSearchKey, session: Session) = mutex.withLock {
        if (sessions[key] !== session) return@withLock
        val hasResults = session.progress.value.completions.any { completion ->
            when (completion) {
                is StreamLoadCompletion.Addon -> completion.group.streams.isNotEmpty()
                is StreamLoadCompletion.PluginScraper -> completion.streams.isNotEmpty()
            }
        }
        val completedAtMs = if (hasResults) epochMs() else null
        session.progress.update { it.copy(isComplete = true, completedAtMs = completedAtMs) }
        if (!hasResults) sessions.remove(key)
        Unit
    }

    private fun removeExpiredLocked() {
        val now = epochMs()
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            val completedAt = session.progress.value.completedAtMs ?: continue
            if (now - completedAt > STREAM_SEARCH_MAX_AGE_MS) {
                iterator.remove()
                session.cancel()
            }
        }
    }

    /** Another profile's searches, and searches for the same episode with an older source setup, are dropped. */
    private fun removeObsoleteLocked(requested: StreamSearchKey) {
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val (existing, session) = iterator.next()
            val otherProfile = existing.profileId != requested.profileId
            val sameEpisode = existing.type == requested.type &&
                existing.videoId == requested.videoId &&
                existing.season == requested.season &&
                existing.episode == requested.episode
            if (otherProfile || (sameEpisode && existing.sourceConfiguration != requested.sourceConfiguration)) {
                iterator.remove()
                session.cancel()
            }
        }
    }

    private fun trimLocked() {
        while (sessions.size > MAX_SESSIONS) {
            val oldest = sessions.entries.iterator()
            if (!oldest.hasNext()) return
            val session = oldest.next().value
            oldest.remove()
            session.cancel()
        }
    }

    private fun Session.cancel() {
        progress.update { it.copy(isComplete = true, completedAtMs = null) }
        job?.cancel()
    }
}

/** The built-in sources that answer for anime; every other built-in source is for movies and TV. */
private val ANIME_NATIVE_IDS = setOf("cinemaos-animesalt", "cinemaos-anizone")

/**
 * Asks a built-in source again when it found nothing while every source was being asked at once: slow sites run out
 * of time in that crowd and others turn requests away. The second ask waits for the first round to end and only a
 * few go out together, so they are not a crowd of their own.
 */
private class SecondAsk(sources: Int) {
    private val firstRoundLeft = MutableStateFlow(sources)
    private val turns = Semaphore(MAX_AT_ONCE)

    fun finishedFirstRound() = firstRoundLeft.update { it - 1 }

    suspend fun <T> ask(fetch: suspend () -> List<T>): List<T> {
        withTimeoutOrNull(FIRST_ROUND_WAIT_MS) { firstRoundLeft.first { it <= 0 } }
        return withTimeoutOrNull(LIMIT_MS) { turns.withPermit { fetch() } }.orEmpty()
    }

    private companion object {
        const val MAX_AT_ONCE = 4
        const val FIRST_ROUND_WAIT_MS = 10_000L
        const val LIMIT_MS = 12_000L
    }
}

/** Start CinemaOS first, without blocking other providers on its network or probe results. */
private fun CoroutineScope.launchStreamSearchTasks(
    targets: StreamSearchTargets,
    forceRefresh: Boolean,
    onCompletion: (StreamLoadCompletion) -> Unit,
) {
    val log = Logger.withTag("StreamSearch")
    targets.serverSources.firstOrNull { it.addonId == CINEMA_ID }?.let { source ->
        launch(start = CoroutineStart.UNDISPATCHED) { onCompletion(StreamLoadCompletion.Addon(source.load())) }
    }
    val contentId = pluginContentId(targets.videoId, targets.season, targets.episode)
    val tmdbId = async(start = CoroutineStart.LAZY) {
        runCatchingUnlessCancelled { TmdbService.ensureTmdbId(contentId, targets.type) }.getOrNull()
    }
    targets.streamAddons.forEach { addon ->
        launch {
            val url = buildAddonResourceUrl(
                manifestUrl = addon.manifest.transportUrl,
                resource = "stream",
                type = targets.type,
                id = targets.videoId,
            )
            log.d { "Fetching streams from: $url" }
            val group = runCatchingUnlessCancelled {
                val payload = fetchAddonResponseText(url = url, forceRefresh = forceRefresh)
                StreamParser.parse(
                    payload = payload,
                    addonName = addon.addonName,
                    addonId = addon.addonId,
                    addonLogo = addon.manifest.logoUrl,
                ).let { streams ->
                    // Built-in Live Sports streams: no addon name/logo and no donation (external-only) entries.
                    if (addon.manifest.isSportsAddonManifest()) streams.sanitizeSportsStreams() else streams
                }
            }.fold(
                onSuccess = { streams ->
                    log.d { "Got ${streams.size} streams from ${addon.addonName}" }
                    AddonStreamGroup(addon.addonName, addon.addonId, streams, isLoading = false)
                },
                onFailure = { error ->
                    log.w(error) { "Failed to fetch streams from ${addon.addonName}" }
                    AddonStreamGroup(addon.addonName, addon.addonId, emptyList(), isLoading = false, error = error.message)
                },
            )
            onCompletion(StreamLoadCompletion.Addon(group.withDebridAvailability()))
        }
    }

    targets.serverSources.filterNot { it.addonId == CINEMA_ID }.forEach { source ->
        launch { onCompletion(StreamLoadCompletion.Addon(source.load())) }
    }

    if (targets.nativeProviders.isNotEmpty()) {
        // One provider after the other in priority order (Movy > HdHub > Wing > MovieBox > Hindmoviez > 4KHDHub > VegaMovies > HDhub4u > Movies4u), each result is
        // reported as soon as it arrives so the best source can start while the rest still loads.
        launch {
            val nativeId = tmdbId.await() ?: contentId
            if (!nativeId.all(Char::isDigit)) log.w { "No TMDB id for $contentId; built-in sources need one" }
            val anime = if (nativeId.all(Char::isDigit)) {
                async { runCatchingUnlessCancelled { NativeCinemaSources.isAnimeTmdb(nativeId, targets.type) }.getOrNull() }
            } else {
                null
            }
            // Desktop: every built-in source runs at the same time, so one slow site (Movy) cannot hold up the rest.
            val secondAsk = SecondAsk(targets.nativeProviders.size)
            for (target in targets.nativeProviders) launch {
                // Anime titles belong to the anime sources: a movie / TV source is not even asked for one.
                if (anime?.await() == true && target.provider.id !in ANIME_NATIVE_IDS) {
                    secondAsk.finishedFirstRound()
                    onCompletion(StreamLoadCompletion.PluginScraper(addonId = target.addonId, streams = emptyList(), error = null))
                    return@launch
                }
                suspend fun fetchLinks() = NativeCinemaSources.fetch(
                    providerId = target.provider.id,
                    tmdbId = nativeId,
                    mediaType = targets.type,
                    season = targets.season,
                    episode = targets.episode,
                )
                val firstResults = try {
                    runCatchingUnlessCancelled {
                        withTimeoutOrNull(target.provider.budgetMs) { fetchLinks() }
                    }.getOrElse { error ->
                        log.w(error) { "Native source failed: ${target.addonName}" }
                        null
                    }.orEmpty()
                } finally {
                    secondAsk.finishedFirstRound()
                }
                val results = if (firstResults.isNotEmpty()) {
                    firstResults
                } else {
                    runCatchingUnlessCancelled { secondAsk.ask { fetchLinks() } }.getOrElse { emptyList() }
                        .also { if (it.isNotEmpty()) log.i { "Native source ${target.addonName}: answered when asked again" } }
                }
                log.i { "Native source ${target.addonName}: ${results.size} links" }
                onCompletion(
                    StreamLoadCompletion.PluginScraper(
                        addonId = target.addonId,
                        streams = results.map { result ->
                            result.toNativeStreamItem(target.addonName, target.addonId)
                        },
                        error = null,
                    ),
                )
            }
        }
    }
    targets.usenetSource?.let { source ->
        // Each update replaces the group; it stays loading until every indexer answered.
        launch { source.search().collect { group -> onCompletion(StreamLoadCompletion.Addon(group)) } }
    }

    val usesTmdbResolution = targets.nativeProviders.isNotEmpty() ||
        (contentId.startsWith("tt", ignoreCase = true) && targets.pluginProviderGroups.any { group ->
            group.scrapers.any { it.repositoryUrl == CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL }
        })
    val needsAnimeCheck = !isAnimeVideoId(contentId) && targets.pluginProviderGroups.any { group ->
        group.scrapers.any { it.isAnimeScraper() }
    }
    if (!usesTmdbResolution && !needsAnimeCheck) tmdbId.cancel()
    targets.pluginProviderGroups.forEach { providerGroup ->
        providerGroup.scrapers.forEach { scraper ->
            launch {
                // Anime scrapers only answer for anime: kitsu/anilist ids, or TMDB titles that ARM maps to anime.
                // When ARM cannot be reached they are asked anyway: each of them looks the title up itself.
                if (scraper.isAnimeScraper() && !isAnimeVideoId(contentId)) {
                    val id = tmdbId.await()
                    val anime = id != null && id.all(Char::isDigit) &&
                        runCatchingUnlessCancelled { NativeCinemaSources.isAnimeTmdb(id, targets.type) }.getOrNull() != false
                    if (!anime) {
                        onCompletion(StreamLoadCompletion.PluginScraper(providerGroup.addonId, emptyList(), null))
                        return@launch
                    }
                }
                val completion = PluginRepository.executeScraper(
                    scraper = scraper,
                    tmdbId = if (scraper.repositoryUrl == CINEMAOS_DEFAULT_PLUGIN_MANIFEST_URL &&
                        contentId.startsWith("tt", ignoreCase = true)
                    ) {
                        tmdbId.await() ?: contentId
                    } else {
                        contentId
                    },
                    mediaType = targets.type,
                    season = targets.season,
                    episode = targets.episode,
                ).fold(
                    onSuccess = { results ->
                        StreamLoadCompletion.PluginScraper(
                            addonId = providerGroup.addonId,
                            streams = results.map { result ->
                                result.toStreamItem(
                                    scraper = scraper,
                                    addonName = providerGroup.addonName,
                                    addonId = providerGroup.addonId,
                                    includeScraperNameInSubtitle = false,
                                )
                            },
                            error = null,
                        )
                    },
                    onFailure = { error ->
                        log.w(error) { "Plugin scraper failed: ${scraper.name}" }
                        StreamLoadCompletion.PluginScraper(
                            addonId = providerGroup.addonId,
                            streams = emptyList(),
                            error = error.message ?: getString(Res.string.streams_failed_to_load_scraper, scraper.name),
                        )
                    },
                )
                onCompletion(completion)
            }
        }
    }
}

/**
 * Checks which torrents of an installed addon are cached with the debrid service, once per search
 * as on TV, so every screen joining the search gets the checked streams instead of asking again.
 * A failed check leaves the streams unchecked rather than ending the whole search.
 */
private suspend fun AddonStreamGroup.withDebridAvailability(): AddonStreamGroup {
    if (streams.isEmpty()) return this
    val eligibleGroupIds = setOf(addonId)
    if (!LocalDebridAvailabilityService.hasPendingCacheCheck(listOf(this), eligibleGroupIds)) return this
    val checking = LocalDebridAvailabilityService.markChecking(listOf(this), eligibleGroupIds).firstOrNull() ?: this
    return runCatchingUnlessCancelled {
        LocalDebridAvailabilityService.annotateCachedAvailability(listOf(checking), eligibleGroupIds).firstOrNull()
    }.getOrNull() ?: this
}

/** Ends the loading state of sources a dropped search never reported. */
internal fun StreamsUiState.withoutPendingGroups(): StreamsUiState {
    if (groups.none { it.isLoading } && !isAnyLoading) return this
    val settled = groups.map { group -> if (group.isLoading) group.copy(isLoading = false) else group }
    return copy(
        groups = settled,
        isAnyLoading = false,
        emptyStateReason = settled.toEmptyStateReason(anyLoading = false),
    )
}
