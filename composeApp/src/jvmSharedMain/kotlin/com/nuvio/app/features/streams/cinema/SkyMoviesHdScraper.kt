package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult

/**
 * SkyMoviesHD, films only (its series are whole-season packs). Search lists one post per quality; a post links to
 * howblogs.xyz pages, which name the file's HubCloud / HubDrive page. Plain GETs only.
 */
class SkyMoviesHdScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-skymovieshd"
    override val name = "CinemaOS · SkyMoviesHD"
    override val description = "SkyMoviesHD Hindi / English MKV via HubCloud (films)"
    override val budgetMs = 28_000L

    private val breaker = CinemaBreaker()

    /** A howblogs (or HubCloud) page and the release it holds. */
    private class Page(val label: String, val href: String)

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        val startedAt = System.currentTimeMillis()
        if (!req.isMovie || !Regex("^\\d+$").matches(req.tmdbId) || breaker.open()) return emptyList()
        val brief = http.tmdbBrief("movie", req.tmdbId)
        if (brief.title.isBlank()) return emptyList()
        val base = CinemaKit.domain(http, "skymovies", "https://new7.skymovieshd.clinic")
        val search = http.fetch(
            "$base/search.php?search=" + CinemaKit.enc(brief.title.replace("&", "and")) + "&cat=All",
            CinemaKit.HTML_HEADERS, timeoutMs = 7_000, maxBytes = 1024 * 1024
        )
        breaker.report(search != null && search.ok)
        if (search == null || !search.ok) return emptyList()
        val posts = links(search.text)
            .filter { it.href.startsWith("/movie/") && CinemaKit.sameFilm(it.label, brief.title, brief.year) }
            .distinctBy { it.href }
        val pages = parallelUntil<Page, List<Page>>(posts, timeoutMs = 7_000, atOnce = CinemaKit.RELEASES_AT_ONCE) { post ->
            val html = http.fetch(base + post.href.replace(" ", "%20"), CinemaKit.HTML_HEADERS, timeoutMs = 6_000, maxBytes = 1024 * 1024)
                ?.takeIf { it.ok }?.text
            html?.let { files(it, post.label) }
        }.flatten().distinctBy { it.href }
        val rels = pages.map { page ->
            val (sizeText, gb) = CinemaKit.parseSize(page.label)
            Rel(page.label, CinemaKit.qualityNum(page.label), sizeText, gb) {
                hubPage(page.href)?.let { CinemaKit.resolveAny(http, it) } ?: emptyList()
            }
        }
        return CinemaKit.collect(http, "SkyMoviesHD", rels, CinemaKit.left(budgetMs, startedAt))
    }

    private fun links(html: String): List<Page> =
        ANCHOR.findAll(html).map { Page(CinemaKit.stripTags(it.groupValues[2]), it.groupValues[1].replace("&amp;", "&")) }.toList()

    /** "Google Drive Direct Links" is the post's own file; "1080P 10Bit HEVC LINK" and the like are other encodes. */
    private fun files(html: String, post: String): List<Page> {
        val film = post.substringBefore(')') + ")"
        return links(html).mapNotNull { link ->
            when {
                !Regex("howblogs|hubcloud|hubdrive", RegexOption.IGNORE_CASE).containsMatchIn(CinemaHttp.hostOf(link.href)) -> null
                CinemaKit.qualityNum(link.label) > 0 -> Page("$film ${link.label}", link.href)
                link.label.contains("server 0", ignoreCase = true) -> null
                else -> Page(post, link.href)
            }
        }
    }

    private suspend fun hubPage(url: String): String? {
        if (!CinemaHttp.hostOf(url).contains("howblogs", ignoreCase = true)) return url
        val html = http.fetch(url, CinemaKit.HTML_HEADERS, timeoutMs = 6_000, maxBytes = 1024 * 1024)?.takeIf { it.ok }?.text ?: return null
        // hubdrive.tips drops connections; the same file ids answer on hubdrive.blog
        return HUBCLOUD.find(html)?.value ?: HUBDRIVE.find(html)?.value?.replace("://hubdrive.tips/", "://hubdrive.blog/")
    }

    private companion object {
        val ANCHOR = Regex("""<a\s[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val HUBCLOUD = Regex("https?://[^\"'\\s<>/]*hubcloud[^\"'\\s<>/]*/drive/\\w+", RegexOption.IGNORE_CASE)
        val HUBDRIVE = Regex("https?://[^\"'\\s<>/]*hubdrive[^\"'\\s<>/]*/file/\\w+", RegexOption.IGNORE_CASE)
    }
}
