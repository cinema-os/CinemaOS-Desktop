package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult

/** One movie / episode lookup. [mediaType] is "movie" or "tv". */
data class CinemaScrapeRequest(
    val tmdbId: String,
    val mediaType: String,
    val season: Int,
    val episode: Int,
) {
    val isMovie: Boolean get() = mediaType == "movie"
}

/** A built-in (native Kotlin) source. Returns the same result shape the JS plugins produce. */
interface CinemaScraper {
    val id: String

    /** Display name, e.g. "CinemaOS · Movy". */
    val name: String
    val description: String

    /** Hard cap for one run. */
    val budgetMs: Long

    suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult>
}

/** Scraper debug logging is disabled; kept as a no-op so the ported scrapers stay identical to the TV app. */
internal object Log {
    /** Desktop: scraper steps go to the app log (stdout) so failing sources can be diagnosed. */
    private val logger = co.touchlab.kermit.Logger.withTag("Scraper")
    fun d(tag: String, msg: String) = logger.i { "[$tag] $msg" }
}
