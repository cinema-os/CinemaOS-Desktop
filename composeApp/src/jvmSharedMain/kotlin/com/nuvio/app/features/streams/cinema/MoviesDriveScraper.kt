package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult
import org.json.JSONObject

/**
 * MoviesDrive (domain from domains.json key "moviesdrive"): Typesense search (`/search.php?q=<imdbId>` for movies,
 * by title for series) -> post page -> `<h5>` quality labels followed by an `mdrive.lol/archive/N` link -> archive
 * page -> HubCloud link (series archive pages list one `<h5>EpNN</h5>` + HubCloud link per episode) -> the shared
 * HubCloud chain ([CinemaKit.resolveAny]). Plain GETs only; Pixel / cryptonewz interstitial buttons are skipped.
 */
class MoviesDriveScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-moviesdrive"
    override val name = "CinemaOS · MoviesDrive"
    override val description = "MoviesDrive direct MKV links via HubCloud"
    override val budgetMs = 26_000L

    private val breaker = CinemaBreaker()

    private class Hit(val permalink: String, val title: String, val imdb: String)

    /** One `<h5>` block: [raw] html (for links) and [text] without tags. */
    private class Blk(val raw: String, val text: String)

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        val startedAt = System.currentTimeMillis()
        if (!Regex("^\\d+$").matches(req.tmdbId) || breaker.open()) return emptyList()
        val brief = http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId)
        if (brief.title.isBlank()) return emptyList()
        val base = CinemaKit.domain(http, "moviesdrive", "https://new7.moviesdrive.cyou")

        val posts = ArrayList<String>()
        if (req.isMovie) {
            var hits: List<Hit>? = null
            if (Regex("^tt\\d+$").matches(brief.imdbId)) {
                hits = search(base, brief.imdbId)
                breaker.report(hits != null)
                pickMovie(hits.orEmpty(), brief)?.let { posts += it }
            }
            if (posts.isEmpty()) {
                val byTitle = search(base, brief.title)
                if (hits == null) breaker.report(byTitle != null)
                pickMovie(byTitle.orEmpty(), brief)?.let { posts += it }
            }
        } else {
            val hits = search(base, brief.title)
            breaker.report(hits != null)
            for (h in hits.orEmpty()) {
                if (posts.size >= 2) break
                if (h.imdb.isNotEmpty() && brief.imdbId.isNotEmpty() && !h.imdb.equals(brief.imdbId, true)) continue
                if (!CinemaKit.postMatches(h.title, brief.title, brief.year, false)) continue
                if (!CinemaKit.seasonOk(h.title, req.season)) continue
                posts += h.permalink
            }
        }
        if (posts.isEmpty()) return emptyList()

        var rels: List<Rel> = emptyList()
        for (permalink in posts) {
            val url = if (permalink.startsWith("http")) permalink else base + (if (permalink.startsWith("/")) permalink else "/$permalink")
            val page = http.fetch(url, CinemaKit.HTML_HEADERS, timeoutMs = 7_000, maxBytes = 4 * 1024 * 1024)
            if (page == null || !page.ok) continue
            rels = if (req.isMovie) movieReleases(page.text, base) else episodeReleases(page.text, req, base)
            if (rels.isNotEmpty()) break
        }
        if (rels.isEmpty()) return emptyList()
        return CinemaKit.collect(http, "MoviesDrive", rels, CinemaKit.left(budgetMs, startedAt)).map { tidy(it) }
    }

    // ---- search ---------------------------------------------------------------------------------------------

    /** Typesense answer: null on a network / HTTP failure, an empty list when nothing matched. */
    private suspend fun search(base: String, q: String): List<Hit>? {
        val r = http.fetch(
            "$base/search.php?q=" + CinemaKit.enc(q) + "&page=1",
            CinemaKit.HTML_HEADERS + ("Accept" to "application/json, text/plain, */*"),
            timeoutMs = 7_000, maxBytes = 2 * 1024 * 1024
        ) ?: return null
        if (!r.ok) return null
        val arr = runCatching { JSONObject(r.text).optJSONArray("hits") }.getOrNull() ?: return emptyList()
        val out = ArrayList<Hit>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
            val permalink = d.str("permalink") ?: continue
            out += Hit(permalink, d.str("post_title").orEmpty(), d.str("imdb_id").orEmpty())
        }
        return out
    }

    private fun pickMovie(hits: List<Hit>, brief: TmdbBrief): String? {
        for (h in hits) {
            val sameImdb = brief.imdbId.isNotEmpty() && h.imdb.equals(brief.imdbId, true)
            if (sameImdb) return h.permalink
            if (h.imdb.isNotEmpty() && brief.imdbId.isNotEmpty()) continue // a different film
            if (CinemaKit.postMatches(h.title, brief.title, brief.year, true)) return h.permalink
        }
        return null
    }

    // ---- page parsing ---------------------------------------------------------------------------------------

    private val archiveRx = Regex("href=\"(https?://[^\"]*/archive/\\d+/?)\"", RegexOption.IGNORE_CASE)
    private val hubRx = Regex(
        "https?://[^\"'\\s<>]*hubcloud[^\"'\\s<>]*/(?:drive|video)/[A-Za-z0-9_]+",
        RegexOption.IGNORE_CASE
    )

    /** `<h5>` blocks in page order. Split on the opening tag because the site leaves some `<h5>` unclosed. */
    private fun blocks(html: String): List<Blk> =
        html.split(Regex("<h5", RegexOption.IGNORE_CASE)).drop(1).map { chunk ->
            val raw = chunk.substringBefore("</h5>")
            Blk(raw, CinemaKit.stripTags(raw.substringAfter('>', raw)))
        }

    private fun movieReleases(html: String, base: String): List<Rel> {
        val out = ArrayList<Rel>()
        val bs = blocks(html)
        for ((i, b) in bs.withIndex()) {
            val href = archiveRx.find(b.raw)?.groupValues?.get(1)?.replace("&amp;", "&") ?: continue
            val label = if (i > 0 && archiveRx.find(bs[i - 1].raw) == null) bs[i - 1].text else ""
            val linkText = b.text
            if (Regex("zip|telegram", RegexOption.IGNORE_CASE).containsMatchIn(linkText)) continue
            val q = CinemaKit.qualityNum(linkText).takeIf { it > 0 } ?: CinemaKit.qualityNum(label)
            val own = CinemaKit.parseSize(linkText)
            val (sizeText, gb) = if (own.first != null) own else CinemaKit.parseSize(label)
            if (gb > MAX_MOVIE_GB) continue
            val title = (label + " " + linkText).replace(Regex("\\s+"), " ").trim()
            out += Rel(title, q, sizeText, gb) { hubLinks(archive = href, base = base, episode = null) }
        }
        return out
    }

    private fun episodeReleases(html: String, req: CinemaScrapeRequest, base: String): List<Rel> {
        val out = ArrayList<Rel>()
        var ctxSeason: Int? = null
        var ctxLabel = ""
        for (b in blocks(html)) {
            val href = archiveRx.find(b.raw)?.groupValues?.get(1)?.replace("&amp;", "&")
            if (href == null) {
                val s = seasonOf(b.text)
                if (s != null || CinemaKit.qualityNum(b.text) > 0) {
                    ctxLabel = b.text
                    if (s != null) ctxSeason = s
                }
                continue
            }
            val linkText = b.text
            if (!Regex("single|episode", RegexOption.IGNORE_CASE).containsMatchIn(linkText)) continue
            if (Regex("zip|complete|pack", RegexOption.IGNORE_CASE).containsMatchIn(linkText)) continue
            if (ctxSeason != null && ctxSeason != req.season) continue
            val q = CinemaKit.qualityNum(linkText).takeIf { it > 0 } ?: CinemaKit.qualityNum(ctxLabel)
            val (sizeText, gb) = CinemaKit.parseSize(ctxLabel)
            if (gb > MAX_EPISODE_GB) continue
            val title = (ctxLabel + " " + linkText).replace(Regex("\\s+"), " ").trim()
            out += Rel(title, q, sizeText, gb) { hubLinks(archive = href, base = base, episode = req.episode) }
        }
        return out
    }

    private fun seasonOf(text: String): Int? {
        Regex("season\\s*0*(\\d+)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return Regex("\\bS0*(\\d{1,2})\\b").find(text)?.groupValues?.get(1)?.toIntOrNull()
    }

    /** Archive page -> HubCloud page link (the first one for a movie, the one under the "EpNN" heading for an episode) -> direct links. */
    private suspend fun hubLinks(archive: String, base: String, episode: Int?): List<DirectLink> {
        val r = http.fetch(
            archive, CinemaKit.HTML_HEADERS + ("Referer" to "$base/"),
            timeoutMs = 7_000, maxBytes = 2 * 1024 * 1024
        )
        if (r == null || !r.ok) return emptyList()
        val hub = (if (episode == null) hubRx.find(r.text)?.value else episodeHub(r.text, episode))
            ?: return emptyList()
        return CinemaKit.resolveAny(http, hub)
            .filter { l ->
                // Pixel / cryptonewz buttons are ad interstitials, not files.
                l.server != "PixelDrain" &&
                    !Regex("cryptonewz|pixel\\.hubcloud|pixeldrain", RegexOption.IGNORE_CASE).containsMatchIn(l.url)
            }
            .map { DirectLink(encodePath(it.url), it.server, it.file) }
    }

    /** HubCloud link under the "EpNN" heading of an archive page (heading, then a HubCloud button within the next blocks). */
    private fun episodeHub(html: String, episode: Int): String? {
        val bs = blocks(html)
        val epRx = Regex("\\bEp(?:isode)?\\s*0*$episode(?!\\d)", RegexOption.IGNORE_CASE)
        val anyEp = Regex("\\bEp(?:isode)?\\s*0*\\d+", RegexOption.IGNORE_CASE)
        for (i in bs.indices) {
            if (!epRx.containsMatchIn(bs[i].text)) continue
            hubRx.find(bs[i].raw)?.let { return it.value }
            for (j in i + 1..minOf(i + 3, bs.size - 1)) {
                hubRx.find(bs[j].raw)?.let { return it.value }
                if (anyEp.containsMatchIn(bs[j].text)) break
            }
        }
        return null
    }

    /** The CDN hands out raw spaces and brackets in file names; players need them percent-encoded. */
    private fun encodePath(url: String): String {
        val sb = StringBuilder(url.length + 16)
        for (ch in url) {
            if (ch.code > 127 || ch in " []{}|^`\"<>") {
                for (b in ch.toString().toByteArray(Charsets.UTF_8)) sb.append('%').append("%02X".format(b.toInt() and 0xff))
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Drops the "[[ moviesdrives.com ]]" watermark the file names carry. */
    private fun tidy(r: PluginRuntimeResult): PluginRuntimeResult = r.copy(
        title = r.title
            .replace(Regex("\\[\\[[^\\]]*\\]\\]"), " ")
            .replace(Regex("moviesdrives?\\s*(com|mov)?", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s{2,}"), " ").trim().ifBlank { r.title }
    )

    private companion object {
        const val MAX_MOVIE_GB = 14.0
        const val MAX_EPISODE_GB = 6.0
    }
}
