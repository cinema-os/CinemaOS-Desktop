package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult
import org.json.JSONObject

/**
 * ExtraFlix, films only. Its search answers JSON; a post links to one linkshub page per release, which names its HubCloud /
 * HubDrive page. Few of its files answer at a given moment; the rest are dropped.
 */
class ExtraFlixScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-extraflix"
    override val name = "CinemaOS · ExtraFlix"
    override val description = "ExtraFlix Hindi / English MKV via HubCloud (films)"
    override val budgetMs = 28_000L

    private val breaker = CinemaBreaker()

    /** A release's link page and its description. */
    private class Page(val label: String, val href: String)

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        val startedAt = System.currentTimeMillis()
        if (!req.isMovie || !Regex("^\\d+$").matches(req.tmdbId) || breaker.open()) return emptyList()
        val brief = http.tmdbBrief("movie", req.tmdbId)
        if (brief.title.isBlank()) return emptyList()
        val search = http.fetch("$BASE/api/search.php?q=" + CinemaKit.enc(brief.title), CinemaKit.HTML_HEADERS, timeoutMs = 7_000, maxBytes = 512 * 1024)
        breaker.report(search != null && search.ok)
        if (search == null || !search.ok) return emptyList()
        val hits = runCatching { JSONObject(search.text) }.getOrNull()?.optJSONArray("hits") ?: return emptyList()
        val path = (0 until hits.length()).mapNotNull { hits.optJSONObject(it)?.optJSONObject("document") }
            .firstOrNull { CinemaKit.sameFilm(it.str("t").orEmpty(), brief.title, brief.year) }?.str("u") ?: return emptyList()
        val post = BASE + path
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
        return CinemaKit.collect(http, "ExtraFlix", rels, CinemaKit.left(budgetMs, startedAt))
    }

    private suspend fun hubPage(url: String): String? {
        val html = http.fetch(url, CinemaKit.HTML_HEADERS, timeoutMs = 6_000, maxBytes = 1024 * 1024)?.takeIf { it.ok }?.text ?: return null
        return HUBCLOUD.find(html)?.value ?: HUBDRIVE.find(html)?.value?.replace("://hubdrive.tips/", "://hubdrive.blog/")
    }

    private companion object {
        const val BASE = "https://e16.extraflix.mobi"
        val LINK_PAGE = Regex("linkshub[^/]*/view", RegexOption.IGNORE_CASE)
        val ANCHOR = Regex("""<a\s[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val HUBCLOUD = Regex("https?://[^\"'\\s<>/]*hubcloud[^\"'\\s<>/]*/drive/\\w+", RegexOption.IGNORE_CASE)
        val HUBDRIVE = Regex("https?://[^\"'\\s<>/]*hubdrive[^\"'\\s<>/]*/file/\\w+", RegexOption.IGNORE_CASE)
    }
}
