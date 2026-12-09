package com.nuvio.app.features.releasecalendar

import co.touchlab.kermit.Logger
import com.nuvio.app.features.discovercalendar.CalendarMonth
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

    suspend fun cached(month: CalendarMonth): List<ReleaseEntry>? = mutex.withLock { cache[month.key] }

    suspend fun month(month: CalendarMonth): List<ReleaseEntry> {
        cached(month)?.let { return it }
        val (entries, complete) = build(month)
        if (complete) mutex.withLock { cache[month.key] = entries }
        return entries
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
        val perShow = shows.map { show ->
            async {
                gate.withPermit {
                    val detail = tmdb<TvDetail>("tv/${show.id}", mapOf("language" to "en-US"))
                    if (detail == null) { failures++; return@withPermit emptyList() }
                    val lastAir = detail.lastEpisode?.airDate
                    if ((detail.status == "Ended" || detail.status == "Canceled") && lastAir != null && lastAir < start) {
                        return@withPermit emptyList()
                    }
                    val seasons = detail.seasons.filter { it.seasonNumber > 0 }
                    val picked = sortedSetOf<Int>()
                    seasons.filter { it.airDate != null && it.airDate <= end }.maxOfOrNull { it.seasonNumber }?.let(picked::add)
                    seasons.filter { inMonth(it.airDate) }.forEach { picked.add(it.seasonNumber) }
                    detail.nextEpisode?.let { next ->
                        val sn = next.seasonNumber
                        if (sn != null && sn > 0 && next.airDate != null && next.airDate <= end) picked.add(sn)
                    }
                    val name = show.name ?: show.title.orEmpty()
                    picked.toList().takeLast(MAX_SEASONS).flatMap { n ->
                        val season = tmdb<SeasonDetail>("tv/${show.id}/season/$n", mapOf("language" to "en-US"))
                        if (season == null) { failures++; return@flatMap emptyList() }
                        season.episodes.filter { inMonth(it.airDate) }.groupBy { it.airDate!!.take(10) }.map { (date, eps) ->
                            val sorted = eps.sortedBy { it.episodeNumber }
                            ReleaseEntry(
                                key = "tv:${show.id}:$date:$n", date = date, tmdbId = show.id, isTv = true,
                                title = name, poster = img("w342", show.posterPath), backdrop = img("w780", show.backdropPath),
                                seasonNumber = n, episodeNumbers = sorted.map { it.episodeNumber },
                                episodeTitle = if (sorted.size == 1) sorted[0].name?.trim()?.ifBlank { null } else null,
                                popularity = show.popularity ?: 0.0,
                            )
                        }
                    }
                }
            }
        }.awaitAll().flatten()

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
