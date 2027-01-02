package com.nuvio.app.features.streams

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.streams.cinema.CinemaHttp
import com.nuvio.app.features.streams.cinema.CinemaScrapeRequest
import com.nuvio.app.features.streams.cinema.CinemaScraper
import com.nuvio.app.features.streams.cinema.Addon111477Scraper
import com.nuvio.app.features.streams.cinema.PunkflixScraper
import com.nuvio.app.features.streams.cinema.PurStreamScraper
import com.nuvio.app.features.streams.cinema.MoveNerdsScraper
import com.nuvio.app.features.streams.cinema.FourMoviesScraper
import com.nuvio.app.features.streams.cinema.RadicalMoviesScraper
import com.nuvio.app.features.streams.cinema.SkyMoviesHdScraper
import com.nuvio.app.features.streams.cinema.StreamHubScraper
import com.nuvio.app.features.streams.cinema.KmMoviesScraper
import com.nuvio.app.features.streams.cinema.ExtraFlixScraper
import com.nuvio.app.features.streams.cinema.MoviezWapScraper
import com.nuvio.app.features.streams.cinema.AnimeSaltScraper
import com.nuvio.app.features.streams.cinema.FourKHdHubScraper
import com.nuvio.app.features.streams.cinema.HdHub4uScraper
import com.nuvio.app.features.streams.cinema.HindmoviezScraper
import com.nuvio.app.features.streams.cinema.MovieBoxScraper
import com.nuvio.app.features.streams.cinema.MoviesDriveScraper
import com.nuvio.app.features.streams.cinema.VegaMoviesScraper
import com.nuvio.app.features.streams.cinema.CncVerseScraper
import com.nuvio.app.features.streams.cinema.WebsiteScraper

actual object NativeCinemaSources {
    private val http by lazy { CinemaHttp() }

    /** Priority order: CNCVerse > MovieBox HD > Neo > MovieBox > Hindmoviez > 4KHDHub > VegaMovies > HDhub4u > MoviesDrive > Punkflix > PurStream > 111477 > MoveNerds > 4Movies > RadicalMovies > SkyMoviesHD > MoviezWap > StreamHub > KMMovies > ExtraFlix > AnimeSalt. (TV and phone also have Vidly: mpv opens all of its many tracks first and takes too long.)
     *  Not asked: HdHub (its addon now wants a captcha and a reinstall every 7 days) and AniZone (its domain is gone).
     *  Also not asked: LMScript (its server is often down) and DesiFlix (its file host refuses connections). VegaMovies and 4Movies
     *  are asked for films only, since their series links are dead. */
    private val scrapers: List<CinemaScraper> by lazy {
        listOf(
            CncVerseScraper(http),
            *WebsiteScraper.all(http),
            MovieBoxScraper(http),
            HindmoviezScraper(http), FourKHdHubScraper(http), VegaMoviesScraper(http),
            HdHub4uScraper(http), MoviesDriveScraper(http),
            PunkflixScraper(http), PurStreamScraper(http), Addon111477Scraper(http),
            MoveNerdsScraper(http), FourMoviesScraper(http), RadicalMoviesScraper(http),
            SkyMoviesHdScraper(http), MoviezWapScraper(http), StreamHubScraper(http),
            KmMoviesScraper(http), ExtraFlixScraper(http),
            AnimeSaltScraper(http),
        )
    }

    actual fun providers(): List<NativeCinemaProvider> =
        scrapers.map { NativeCinemaProvider(id = it.id, name = it.name, budgetMs = it.budgetMs) }

    actual suspend fun fetch(
        providerId: String,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): List<PluginRuntimeResult> {
        val scraper = scrapers.firstOrNull { it.id == providerId } ?: return emptyList()
        val isMovie = mediaType.equals("movie", ignoreCase = true)
        return scraper.getStreams(
            CinemaScrapeRequest(
                tmdbId = tmdbId,
                mediaType = if (isMovie) "movie" else "tv",
                season = season ?: 1,
                episode = episode ?: 1,
            ),
        )
    }

    actual suspend fun isAnimeTmdb(tmdbId: String, mediaType: String): Boolean? =
        http.isAnimeTmdb(tmdbId, mediaType.equals("movie", ignoreCase = true))
}
