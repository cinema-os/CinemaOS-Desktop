package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginSubtitleResult
import com.nuvio.app.features.streams.SourceLanguage
import org.json.JSONObject

/**
 * CNCVerse Bridge (cncverse.dpdns.org): a Cloudstream-to-Stremio bridge that returns direct HTTP links (R2, Pixeldrain,
 * Workers.dev, Mega, etc.) for movies and TV series. Queried by IMDb id via the standard Stremio `/stream/` endpoint.
 * Unlike Torrentio this returns direct video URLs (MKV/MP4) that the player can stream immediately with no debrid.
 */
class CncVerseScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-cncverse"
    override val name = "CinemaOS · CNCVerse"
    override val description = "CNCVerse Bridge (direct links)"
    override val budgetMs = 20_000L

    private val breaker = CinemaBreaker()

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        if (breaker.open()) return emptyList()
        if (!Regex("^\\d+$").matches(req.tmdbId)) return emptyList()
        val brief = http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId)
        if (!Regex("^tt\\d+$").matches(brief.imdbId)) { breaker.report(false); return emptyList() }

        val base = BASE_URL
        val path = if (req.isMovie) {
            "stream/movie/${brief.imdbId}.json"
        } else {
            "stream/series/${brief.imdbId}:${req.season}:${req.episode}.json"
        }

        val json = http.json(
            "$base/$path",
            mapOf("User-Agent" to CinemaHttp.SAFARI_UA, "Accept" to "application/json"),
            timeoutMs = 15_000
        )
        if (json == null) { breaker.report(false); return emptyList() }
        breaker.report(true)

        val streams = json.optJSONArray("streams") ?: return emptyList()
        val results = ArrayList<PluginRuntimeResult>()

        for (i in 0 until streams.length()) {
            val s = streams.optJSONObject(i) ?: continue
            val url = s.str("url")?.trim() ?: continue
            if (url.isBlank()) continue

            val name = s.str("name").orEmpty()
            val title = s.str("title").orEmpty()
            if ("support the project" in name.lowercase()) continue

            val source = extractSource(name)
            val quality = extractQuality(name)
            val release = extractRelease(title)
            val size = extractSize(title)
            val langInfo = SourceLanguage.parse(release)
            val language = langInfo.codes.joinToString(", ") { SourceLanguage.labelOf(it) }.ifEmpty { null }

            val subtitles = ArrayList<PluginSubtitleResult>()
            s.optJSONArray("subtitles")?.let { subs ->
                for (j in 0 until subs.length()) {
                    val sub = subs.optJSONObject(j) ?: continue
                    val subUrl = sub.str("url") ?: continue
                    val subLang = sub.str("lang") ?: "eng"
                    subtitles.add(PluginSubtitleResult(url = subUrl, language = subLang, name = subLang))
                }
            }

            val headers = mutableMapOf<String, String>()
            s.optJSONObject("proxyHeaders")?.optJSONObject("request")?.let { ph ->
                ph.keys().forEach { key -> headers[key] = ph.str(key).orEmpty() }
            }

            results.add(
                PluginRuntimeResult(
                    name = "CNCVerse · $source · $quality",
                    title = release.ifBlank { "CNCVerse" },
                    language = language,
                    url = url,
                    quality = quality,
                    size = size,
                    provider = "CNCVerse",
                    type = if (url.endsWith(".m3u8", true)) "hls" else "direct",
                    headers = headers.ifEmpty { null },
                    subtitles = subtitles.ifEmpty { null }
                )
            )
        }

        return results.take(MAX_RESULTS)
    }

    private fun extractSource(name: String): String {
        val cleaned = name.replace(Regex("[🎬❄️🧊😮‍💨]"), "").trim()
        val parts = cleaned.split("•", "CNCVerse Bridge").map { it.trim() }.filter { it.isNotBlank() }
        return parts.firstOrNull() ?: "CNCVerse"
    }

    private fun extractQuality(name: String): String {
        if ("4K" in name || "2160" in name) return "4K"
        if ("1080" in name) return "1080p"
        if ("720" in name) return "720p"
        if ("480" in name) return "480p"
        if ("Auto" in name) return "Auto"
        return "Unknown"
    }

    private fun extractRelease(title: String): String {
        val lines = title.lines().filter { it.isNotBlank() }
        return lines.getOrNull(1)?.replace(Regex("^🏷️\\s*"), "")?.trim() ?: lines.firstOrNull()?.replace(Regex("^🍿\\s*"), "")?.trim() ?: ""
    }

    private fun extractSize(title: String): String? {
        val match = Regex("\\[(\\d+(?:\\.\\d+)?\\s*(?:GB|MB|TB))\\]", RegexOption.IGNORE_CASE).find(title)
        if (match != null) return match.groupValues[1]
        val bh = Regex("(\\d+(?:\\.\\d+)?\\s*(?:GB|MB|TB))", RegexOption.IGNORE_CASE).find(title)
        return bh?.groupValues?.get(1)
    }

    private companion object {
        const val BASE_URL = "https://cncverse.dpdns.org/u/p_s3ten9issqw457"
        const val MAX_RESULTS = 30
    }
}
