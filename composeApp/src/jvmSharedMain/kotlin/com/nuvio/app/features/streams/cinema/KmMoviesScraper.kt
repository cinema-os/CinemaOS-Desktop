package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult

/**
 * KMMovies, films only. A post links to one magiclinks page per release, which names its HubCloud page. About a third of its
 * files answer at a given moment; the rest are dropped.
 */
class KmMoviesScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-kmmovies"
    override val name = "CinemaOS · KMMovies"
    override val description = "KMMovies Hindi / English MKV via HubCloud (films)"
    override val budgetMs = 28_000L

    private val breaker = CinemaBreaker()

    /** A release's link page and its description. */
    private class Page(val label: String, val href: String)

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        val startedAt = System.currentTimeMillis()
        if (!req.isMovie || !Regex("^\\d+$").matches(req.tmdbId) || breaker.open()) return emptyList()
        val brief = http.tmdbBrief("movie", req.tmdbId)
        if (brief.title.isBlank()) return emptyList()
        val search = http.fetch("$BASE/?s=" + CinemaKit.enc(brief.title), CinemaKit.HTML_HEADERS, timeoutMs = 7_000, maxBytes = 3 * 1024 * 1024)
        breaker.report(search != null && search.ok)
        if (search == null || !search.ok) return emptyList()
        val post = POST.findAll(search.text).firstOrNull { CinemaKit.sameFilm(it.groupValues[1].replace("&amp;", "&"), brief.title, brief.year) }
            ?.groupValues?.get(2) ?: return emptyList()
        val html = http.fetch(post, CinemaKit.HTML_HEADERS, timeoutMs = 7_000, maxBytes = 3 * 1024 * 1024)?.takeIf { it.ok }?.text ?: return emptyList()
        val film = "${brief.title} (${brief.year})"
        val pages = ANCHOR.findAll(html).map { Page("$film " + CinemaKit.stripTags(it.groupValues[2]), it.groupValues[1].replace("&amp;", "&")) }
            .filter { LINK_PAGE.containsMatchIn(it.href) }.distinctBy { it.href }.toList()
        val rels = pages.map { page ->
            val (sizeText, gb) = CinemaKit.parseSize(page.label)
            Rel(page.label, CinemaKit.qualityNum(page.label), sizeText, gb) {
                hubPage(page.href)?.let { CinemaKit.resolveAny(http, it) } ?: emptyList()
            }
        }
        return CinemaKit.collect(http, "KMMovies", rels, CinemaKit.left(budgetMs, startedAt))
    }

    private suspend fun hubPage(url: String): String? {
        val html = http.fetch(url, CinemaKit.HTML_HEADERS, timeoutMs = 6_000, maxBytes = 1024 * 1024)?.takeIf { it.ok }?.text ?: return null
        // The address in its pages is an old HubCloud domain; the same ids answer on the current one.
        return HUBCLOUD.find(html)?.value?.replace(HUBCLOUD_HOST, "//hubcloud.mov/") ?: HUBDRIVE.find(html)?.value?.replace("://hubdrive.tips/", "://hubdrive.blog/")
    }

    private companion object {
        const val BASE = "https://kmmovies.guru"
        val POST = Regex("""aria-label="([^"]+)">\s*<a href="([^"]+)"""")
        val LINK_PAGE = Regex("https?://w3\\.magiclinks\\.", RegexOption.IGNORE_CASE)
        val ANCHOR = Regex("""<a\s[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val HUBCLOUD = Regex("https?://[^\"'\\s<>/]*hubcloud[^\"'\\s<>/]*/drive/\\w+", RegexOption.IGNORE_CASE)
        val HUBCLOUD_HOST = Regex("//[^/]*hubcloud[^/]*/", RegexOption.IGNORE_CASE)
        val HUBDRIVE = Regex("https?://[^\"'\\s<>/]*hubdrive[^\"'\\s<>/]*/file/\\w+", RegexOption.IGNORE_CASE)
    }
}
