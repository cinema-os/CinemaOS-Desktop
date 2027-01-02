package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.streams.SourceLanguage

/**
 * MoviezWap, films only: search -> film page -> one page per file with a signed direct MP4 (up to 720p).
 * Mostly Telugu and Tamil films, and Telugu dubs of others. Plain GETs only.
 */
class MoviezWapScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-moviezwap"
    override val name = "CinemaOS · MoviezWap"
    override val description = "MoviezWap direct MP4 (Telugu and Tamil films, up to 720p)"
    override val budgetMs = 20_000L

    private class Link(val label: String, val href: String)

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        if (!req.isMovie || !Regex("^\\d+$").matches(req.tmdbId)) return emptyList()
        val brief = http.tmdbBrief("movie", req.tmdbId)
        if (brief.title.isBlank()) return emptyList()

        // the site matches the words as written, so only the part before a subtitle is sent
        val term = brief.title.substringBefore(':').substringBefore(" - ")
            .replace(Regex("\\b(\\p{L})\\.(?=\\p{L}\\b)"), "$1") // K.G.F -> KGF
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        if (term.isEmpty()) return emptyList()
        val search = page("$SITE/search.php?q=" + CinemaKit.enc(term)) ?: return emptyList()
        val posts = links(search)
            .filter { it.href.startsWith("/movie/") && !it.label.contains("trailer", ignoreCase = true) }
            .filter { CinemaKit.sameFilm(it.label, brief.title, brief.year) }
            .distinctBy { it.href }
        val files = parallelUntil<Link, List<Link>>(posts, 6_000L) { post ->
            page(SITE + post.href.replace(" ", "%20"))?.let { html ->
                FILE.findAll(html).map { Link(CinemaKit.stripTags(it.groupValues[2]), it.groupValues[1]) }.toList()
            }
        }.flatten().distinctBy { it.href }
        return parallelUntil<Link, PluginRuntimeResult>(files, 10_000L, atOnce = 8) { resolve(it) }
            .sortedByDescending { CinemaKit.qualityNum(it.quality.orEmpty()) }
    }

    private suspend fun resolve(file: Link): PluginRuntimeResult? {
        val html = page("$SITE/download.php?file=${file.href}") ?: return null
        val url = links(html).firstOrNull { it.label.contains("fast download", ignoreCase = true) && it.href.startsWith("http") }
            ?.href?.replace(" ", "%20") ?: return null
        if (!http.isVideo(url, timeoutMs = 5_000)) return null
        val quality = CinemaKit.qualityNum(file.label).let { if (it > 0) CinemaKit.qualityLabel(it) else "SD" }
        val title = file.label.substringBeforeLast(" (").substringBeforeLast('.').replace('-', ' ')
        return PluginRuntimeResult(
            name = "MoviezWap · $quality",
            title = title,
            language = SourceLanguage.parse(file.label).codes.joinToString(", ") { SourceLanguage.labelOf(it) }.ifEmpty { null },
            url = url,
            quality = quality,
            size = CinemaKit.parseSize(file.label).first,
            provider = "MoviezWap",
            type = "mp4",
            headers = emptyMap()
        )
    }

    private suspend fun page(url: String): String? =
        http.fetch(url, CinemaKit.HTML_HEADERS, timeoutMs = 5_000, maxBytes = 1024 * 1024)?.takeIf { it.ok }?.text

    private fun links(html: String): List<Link> =
        ANCHOR.findAll(html).map { Link(CinemaKit.stripTags(it.groupValues[2]), it.groupValues[1].replace("&amp;", "&")) }.toList()

    private companion object {
        const val SITE = "https://www.moviezwap.eat"
        val ANCHOR = Regex("""<a\s[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        /** File name and its size, e.g. `dwload.php?file=61646'>RRR-(2022)-...-720p-HQ.Mp4</a> &nbsp; (927 MB)`. */
        val FILE = Regex("""(?:dwload|download)\.php\?file=(\d+)["'][^>]*>([^<]+</a>[^<]*)""", RegexOption.IGNORE_CASE)
    }
}
