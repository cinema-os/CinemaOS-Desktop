package com.nuvio.app.features.streams.cinema

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.streams.SourceLanguage
import org.json.JSONObject

/**
 * DesiFlix: a self-hosted Stremio addon (manifest.desitvhub.eu.org) that returns direct MKV links at 1080 / 720 / 480
 * with Hindi / Tamil / Telugu dual audio. Plain GET, no headers. The addon matches titles fuzzily (RRR returned a
 * different film), so every row is checked against the title + year (and SxxEyy for series) before it is used.
 */
class DesiFlixScraper(private val http: CinemaHttp) : CinemaScraper {
    override val id = "cinemaos-desiflix"
    override val name = "CinemaOS · DesiFlix"
    override val description = "DesiFlix direct MKV (Hindi / Tamil / Telugu dual audio)"
    override val budgetMs = 16_000L

    override suspend fun getStreams(req: CinemaScrapeRequest): List<PluginRuntimeResult> {
        if (!Regex("^\\d+$").matches(req.tmdbId)) return emptyList()
        return try {
            val type = if (req.isMovie) "movie" else "tv"
            val raw = http.tmdbDetails(type, req.tmdbId) ?: return emptyList()
            val title = (if (req.isMovie) raw.str("title") ?: raw.str("original_title") else raw.str("name") ?: raw.str("original_name")) ?: ""
            if (title.isBlank()) return emptyList()
            val original = raw.str("original_title") ?: raw.str("original_name") ?: title
            val date = raw.str("release_date") ?: raw.str("first_air_date") ?: ""
            val imdb = raw.optJSONObject("external_ids")?.str("imdb_id") ?: raw.str("imdb_id") ?: ""
            if (!Regex("^tt\\d+$").matches(imdb)) return emptyList()

            val path = if (req.isMovie) "movie/$imdb.json" else "series/$imdb:${req.season}:${req.episode}.json"
            val json = http.json("$BASE/stream/$path", mapOf("User-Agent" to UA, "Accept" to "application/json"), timeoutMs = 7_000)
                ?: return emptyList()
            val streams = json.optJSONArray("streams") ?: return emptyList()

            val titles = listOf(title, original).map { CinemaKit.norm(it) }.filter { it.isNotEmpty() }.distinct()
            val year = date.take(4).toIntOrNull()

            val out = ArrayList<PluginRuntimeResult>()
            for (i in 0 until streams.length()) {
                val s = streams.optJSONObject(i) ?: continue
                runCatching { toResult(s, req, title, titles, year) }.getOrNull()?.let { out += it }
            }
            // The file host turns some networks away: only links that answer with video are listed.
            parallelUntil<PluginRuntimeResult, PluginRuntimeResult>(out.distinctBy { it.url }.take(12), 6_000L) { r ->
                r.takeIf { http.isVideo(it.url, it.headers.orEmpty(), 5_000) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun toResult(
        s: JSONObject, req: CinemaScrapeRequest, title: String, titles: List<String>, year: Int?
    ): PluginRuntimeResult? {
        val url = s.str("url") ?: return null
        if (!url.startsWith("http")) return null
        val hints = s.optJSONObject("behaviorHints")
        val filename = hints?.str("filename")
            ?: runCatching { java.net.URLDecoder.decode(url.substringAfterLast('/').substringBefore('?'), "UTF-8") }.getOrDefault("")
        val label = s.str("title").orEmpty()
        val subject = filename.ifBlank { label.lineSequence().firstOrNull().orEmpty() }

        // Episode check for series: when the name carries SxxEyy it must be the requested one.
        var episodeOk = false
        if (!req.isMovie) {
            val m = Regex("S(\\d{1,2})[ ._-]*E(\\d{1,3})", RegexOption.IGNORE_CASE).find(subject)
            if (m != null) {
                if (m.groupValues[1].toInt() != req.season || m.groupValues[2].toInt() != req.episode) return null
                episodeOk = true
            }
        }
        // Title check: drop rows whose name clearly is another film (kept anyway for an exact SxxEyy match).
        val nsub = CinemaKit.norm(subject)
        if (nsub.isNotEmpty() && titles.isNotEmpty() && !episodeOk) {
            val padded = " $nsub "
            if (titles.none { padded.contains(" $it ") || nsub.contains(it) }) return null
        }
        // Year check (movies): a 4-digit year in the name more than 1 away from the release year drops the row.
        if (req.isMovie && year != null) {
            val years = Regex("(?<!\\d)(19\\d{2}|20\\d{2})(?!\\d)").findAll(subject).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
            if (years.isNotEmpty() && years.none { kotlin.math.abs(it - year) <= 1 }) return null
        }

        val q = CinemaKit.qualityNum(label).takeIf { it > 0 } ?: CinemaKit.qualityNum(subject)
        val quality = CinemaKit.qualityLabel(q)
        val size = CinemaKit.parseSize(label).first

        val audioLine = Regex("Audio:\\s*([^\\n]+)", RegexOption.IGNORE_CASE).find(label)?.groupValues?.get(1).orEmpty()
        var codes = SourceLanguage.parse(audioLine).codes
        if (codes.isEmpty()) codes = SourceLanguage.parse(subject).codes
        val language = codes.joinToString(", ") { SourceLanguage.labelOf(it) }.ifEmpty { null }

        val headers = mutableMapOf<String, String>()
        for (obj in listOfNotNull(hints?.optJSONObject("headers"), hints?.optJSONObject("proxyHeaders")?.optJSONObject("request"), hints?.optJSONObject("proxyHeaders"))) {
            for (k in obj.keys()) {
                val v = obj.optString(k)
                if (v.isNotBlank() && obj.optJSONObject(k) == null) headers[k] = v
            }
        }

        val ep = if (req.isMovie) "" else " S%02dE%02d".format(req.season, req.episode)
        val fileTag = subject.ifBlank { title }
        return PluginRuntimeResult(
            name = "DesiFlix · " + (language ?: "Auto") + " · $quality",
            title = (if (req.isMovie) fileTag else title + ep),
            language = language,
            url = url,
            quality = quality,
            size = size,
            provider = "DesiFlix",
            type = "mkv",
            headers = headers.ifEmpty { null }
        )
    }

    private companion object {
        const val BASE = "https://manifest.desitvhub.eu.org"
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
