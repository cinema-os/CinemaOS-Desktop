package com.nuvio.app.features.releasecalendar

import co.touchlab.kermit.Logger
import com.nuvio.app.features.discovercalendar.CalendarMonth
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.notifications.isSeriesLibraryType
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.fetchTmdbText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One calendar row: a show's episodes on one day, or a movie release. Same shape as the website's. */
data class ReleaseEntry(
    val key: String,
    val date: String,
    val tmdbId: Int,
    val isTv: Boolean,
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val seasonNumber: Int?,
    val episodeNumbers: List<Int>,
    val episodeTitle: String?,
    val popularity: Double,
    val sourceId: String? = null,
)

/**
 * Port of the website's lib/calendar/build-month.ts: TMDB discover for shows airing and movies
 * releasing this month, then each show's seasons for the exact episode dates.
 */
internal object ReleaseCalendarRepository {
    private val log = Logger.withTag("ReleaseCalendar")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val cache = mutableMapOf<String, List<ReleaseEntry>>()
    private const val MAX_SHOWS = 40
    private const val MAX_SEASONS = 3
    private const val EXCLUDED_GENRES = "10763,10764,10766,10767"

    internal data class FollowedShow(
        val id: String, val title: String, val poster: String?, val backdrop: String?,
        val tmdbId: Int? = null, val imdbId: String? = null,
    )

    val followedShows = combine(LibraryRepository.uiState, WatchProgressRepository.uiState) { library, progress ->
        val saved = library.items.filter { isSeriesLibraryType(it.type) }
            .map { FollowedShow(it.id, it.name, it.poster, it.banner, it.tmdbId, it.imdbId) }
        val watched = progress.entries.filter { isSeriesLibraryType(it.parentMetaType) }
            .map { FollowedShow(it.parentMetaId, it.title, it.poster, it.background) }
        (saved + watched).distinctBy { it.id }
    }.distinctUntilChanged()

    fun ensureSourcesLoaded() {
        LibraryRepository.ensureLoaded()
        WatchProgressRepository.ensureLoaded()
    }

    private val personalCache = mutableMapOf<Pair<String, List<FollowedShow>>, List<ReleaseEntry>>()

    suspend fun cached(month: CalendarMonth, followed: List<FollowedShow>? = null): List<ReleaseEntry>? =
        mutex.withLock { if (followed == null) cache[month.key] else personalCache[month.key to followed] }

    suspend fun month(month: CalendarMonth, followed: List<FollowedShow>? = null): List<ReleaseEntry> {
        cached(month, followed)?.let { return it }
        val (entries, complete) = if (followed == null) build(month) else buildPersonal(month, followed)
        if (complete) mutex.withLock {
            if (followed == null) {
                if (cache.size >= 12) cache.keys.firstOrNull()?.let { cache.remove(it) }
                cache[month.key] = entries
            } else {
                if (personalCache.size >= 12) personalCache.keys.firstOrNull()?.let { personalCache.remove(it) }
                personalCache[month.key to followed] = entries
            }
        }
        return entries
    }

    private suspend fun buildPersonal(month: CalendarMonth, followed: List<FollowedShow>): Pair<List<ReleaseEntry>, Boolean> =
        coroutineScope {
            val gate = Semaphore(6)
            val shows = followed.map { followedShow ->
                async {
                    gate.withPermit {
                        val nativeId = followedShow.id
                        followedShow.tmdbId?.let { return@withPermit it to followedShow }
                        val imdbFallback = followedShow.imdbId ?: if (nativeId.startsWith("kitsu:", ignoreCase = true)) {
                            try {
                                MetaDetailsRepository.fetch(type = "series", id = nativeId, cacheResult = true)?.imdbId
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                null
                            }
                        } else null
                        TmdbService.ensureTmdbId(nativeId, "series", imdbFallback)?.toIntOrNull()?.let { it to followedShow }
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.first }
            val schedules = shows.map { (id, show) ->
                async { gate.withPermit { showSchedule(month, id, show.title, show.poster, show.backdrop, 0.0, show.id) } }
            }.awaitAll()
            schedules.flatMap { it.first }.sortedBy { it.date } to schedules.all { it.second }
        }

    private suspend inline fun <reified T> tmdb(path: String, query: Map<String, String>): T? {
        val key = TmdbSettingsRepository.effectiveApiKey()
        repeat(3) { attempt ->
            try {
                return json.decodeFromString<T>(fetchTmdbText(path, key, query))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 2) log.w { "TMDB $path failed: ${e.message}" }
                kotlinx.coroutines.delay(if (attempt == 0) 400L else 1200L)
            }
        }
        return null
    }

    private fun img(size: String, path: String?) = path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/$size$it" }

    private suspend fun build(month: CalendarMonth): Pair<List<ReleaseEntry>, Boolean> = coroutineScope {
        var failures = 0
        val start = month.startIso
        val end = month.endIso
        fun inMonth(d: String?) = d != null && d.length >= 10 && d >= start && d <= end
        val tvBase = mapOf(
            "language" to "en-US", "sort_by" to "popularity.desc",
            "without_genres" to EXCLUDED_GENRES, "include_adult" to "false",
        )
        val movieBase = mapOf(
            "language" to "en-US", "sort_by" to "popularity.desc",
            "primary_release_date.gte" to start, "primary_release_date.lte" to end,
            "include_adult" to "false", "with_release_type" to "2|3|4",
        )
        val calls = listOf(
            async { tmdb<Discover>("discover/tv", tvBase + mapOf("air_date.gte" to start, "air_date.lte" to end, "page" to "1")) },
            async { tmdb<Discover>("discover/tv", tvBase + mapOf("air_date.gte" to start, "air_date.lte" to end, "page" to "2")) },
            async { tmdb<Discover>("discover/tv", tvBase + mapOf("first_air_date.gte" to start, "first_air_date.lte" to end, "page" to "1")) },
            async { tmdb<Discover>("discover/movie", movieBase + ("page" to "1")) },
            async { tmdb<Discover>("discover/movie", movieBase + ("page" to "2")) },
        ).awaitAll()
        failures += calls.count { it == null }
        fun results(i: Int) = calls[i]?.results.orEmpty()

        val shows = (results(0) + results(1) + results(2))
            .filter { !it.adult }
            .distinctBy { it.id }
            .sortedByDescending { it.popularity ?: 0.0 }
            .take(MAX_SHOWS)

        val gate = Semaphore(6)
        val schedules = shows.map { show ->
            async {
                gate.withPermit {
                    showSchedule(month, show.id, show.name ?: show.title.orEmpty(),
                        img("w342", show.posterPath), img("w780", show.backdropPath), show.popularity ?: 0.0)
                }
            }
        }.awaitAll()
        val perShow = schedules.flatMap { it.first }
        failures += schedules.count { !it.second }

        val movies = (results(3) + results(4))
            .filter { !it.adult && inMonth(it.releaseDate) }
            .distinctBy { it.id }
            .map { m ->
                val date = m.releaseDate!!.take(10)
                ReleaseEntry(
                    key = "movie:${m.id}:$date", date = date, tmdbId = m.id, isTv = false,
                    title = m.title ?: m.name.orEmpty(), poster = img("w342", m.posterPath), backdrop = img("w780", m.backdropPath),
                    seasonNumber = null, episodeNumbers = emptyList(), episodeTitle = null, popularity = m.popularity ?: 0.0,
                )
            }

        val entries = (perShow + movies)
            .filter { it.poster != null }
            .sortedWith(compareBy<ReleaseEntry> { it.date }.thenByDescending { it.popularity })
        entries to (failures == 0)
    }

    private suspend fun showSchedule(
        month: CalendarMonth,
        id: Int,
        title: String,
        poster: String?,
        backdrop: String?,
        popularity: Double,
        sourceId: String? = null,
    ): Pair<List<ReleaseEntry>, Boolean> {
        val query = mapOf("language" to "en-US")
        val detail = tmdb<TvDetail>("tv/$id", query) ?: return emptyList<ReleaseEntry>() to false
        val lastAir = detail.lastEpisode?.airDate
        if (detail.status in setOf("Ended", "Canceled") && lastAir != null && lastAir < month.startIso) {
            return emptyList<ReleaseEntry>() to true
        }
        fun inMonth(date: String?) = date != null && month.contains(date.take(10))
        val seasons = detail.seasons.filter { it.seasonNumber > 0 }
        val picked = buildSet {
            seasons.filter { it.airDate != null && it.airDate <= month.startIso }
                .maxOfOrNull { it.seasonNumber }?.let(::add)
            seasons.filter { inMonth(it.airDate) }.forEach { add(it.seasonNumber) }
            val upcoming = detail.nextEpisode
            if (inMonth(upcoming?.airDate)) upcoming?.seasonNumber?.takeIf { it > 0 }?.let(::add)
        }.sorted().takeLast(MAX_SEASONS)
        var complete = true
        val entries = picked.flatMap { number ->
            val season = tmdb<SeasonDetail>("tv/$id/season/$number", query)
            if (season == null) {
                complete = false
                emptyList()
            } else season.episodes.filter { inMonth(it.airDate) }.groupBy { it.airDate!!.take(10) }.map { (date, episodes) ->
                val sorted = episodes.sortedBy { it.episodeNumber }
                ReleaseEntry(
                    key = "tv:$id:$date:$number", date = date, tmdbId = id, isTv = true,
                    title = detail.name ?: title, poster = img("w342", detail.posterPath) ?: poster,
                    backdrop = img("w780", detail.backdropPath) ?: backdrop,
                    seasonNumber = number, episodeNumbers = sorted.map { it.episodeNumber },
                    episodeTitle = sorted.singleOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() },
                    popularity = popularity,
                    sourceId = sourceId,
                )
            }
        }
        return entries to complete
    }

    @Serializable private data class Discover(val results: List<Item> = emptyList())

    @Serializable private data class Item(
        val id: Int,
        val adult: Boolean = false,
        val name: String? = null,
        val title: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        val popularity: Double? = null,
        @SerialName("release_date") val releaseDate: String? = null,
    )

    @Serializable private data class TvDetail(
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        val status: String? = null,
        @SerialName("last_episode_to_air") val lastEpisode: Air? = null,
        @SerialName("next_episode_to_air") val nextEpisode: Air? = null,
        val seasons: List<Season> = emptyList(),
    )

    @Serializable private data class Air(
        @SerialName("air_date") val airDate: String? = null,
        @SerialName("season_number") val seasonNumber: Int? = null,
    )

    @Serializable private data class Season(
        @SerialName("season_number") val seasonNumber: Int = 0,
        @SerialName("air_date") val airDate: String? = null,
    )

    @Serializable private data class SeasonDetail(val episodes: List<Episode> = emptyList())

    @Serializable private data class Episode(
        @SerialName("episode_number") val episodeNumber: Int = 0,
        val name: String? = null,
        @SerialName("air_date") val airDate: String? = null,
    )
}
