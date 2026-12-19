package com.nuvio.app.features.player.desktop

import co.touchlab.kermit.Logger
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Plays HLS with fragmented MP4 segments (`#EXT-X-MAP`) as an mpv EDL segment timeline.
 *
 * ffmpeg's HLS demuxer cannot start or seek partway into such a playlist: it reads the new segment
 * with the sample offsets of the old one, so the decoder gets garbage and no frame ever shows. With
 * a timeline mpv opens the segment it needs itself, so resume, seek and switching source mid-film
 * work, and playback also starts sooner. Every other stream is left to mpv as before.
 */
internal object HlsSegmentTimeline {
    private val log = Logger.withTag("HlsTimeline")
    private const val TOTAL_BUDGET_MS = 6_000L
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(4))
        .build()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "hls-timeline").apply { isDaemon = true } }

    /** Hosts (per session) that serve ordinary segments, so their next link starts without this check. */
    private val plainHosts = ConcurrentHashMap.newKeySet<String>()

    /** The `edl://` address for [url], or null when mpv should open [url] itself. Blocks on the network. */
    fun edlFor(url: String, headers: Map<String, String>): String? {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        if (host.isEmpty() || host in plainHosts) return null
        val started = System.currentTimeMillis()
        val task = pool.submit(Callable { build(url) { target -> fetch(target, headers) } })
        val result = try {
            task.get(TOTAL_BUDGET_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            task.cancel(true)
            log.w { "timeline check failed host=$host: ${e::class.simpleName}" }
            return null
        }
        if (result == null) return null
        if (!result.fragmented) plainHosts += host
        log.i { "timeline host=$host fragmented=${result.fragmented} used=${result.edl != null} ms=${System.currentTimeMillis() - started}" }
        return result.edl
    }

    internal class Result(val fragmented: Boolean, val edl: String?)

    private class Playlist(val text: String, val url: String)

    private class AudioTrack(val url: String, val language: String?, val name: String?, val isDefault: Boolean)

    /** Null when a playlist could not be read. [fetch] returns the body and the final URL. */
    internal fun build(url: String, fetch: (String) -> Pair<String, String>?): Result? {
        val root = fetch(url)?.let { Playlist(it.first, it.second) } ?: return null
        if (!root.text.contains("#EXT-X-STREAM-INF")) {
            if (!root.text.contains("#EXTINF")) return null
            val fragmented = root.text.contains("#EXT-X-MAP")
            return Result(fragmented, mediaEntries(root)?.let { "edl://!no_chapters;$it" })
        }

        val lines = root.text.lines().map(String::trim)
        var best: Pair<String, String>? = null
        var bestBandwidth = -1L
        lines.forEachIndexed { index, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEachIndexed
            val uri = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@forEachIndexed
            val bandwidth = BANDWIDTH.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            if (bandwidth > bestBandwidth) {
                bestBandwidth = bandwidth
                best = line to uri
            }
        }
        val (info, variantUri) = best ?: return null
        val variantUrl = resolve(root.url, variantUri) ?: return null
        val video = fetch(variantUrl)?.let { Playlist(it.first, it.second) } ?: return null
        if (!video.text.contains("#EXT-X-MAP")) return Result(fragmented = false, edl = null)
        val videoEntries = mediaEntries(video) ?: return Result(fragmented = true, edl = null)

        val audioGroup = attribute(info, "AUDIO")
        val audio = lines.filter {
            it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") && attribute(it, "GROUP-ID") == audioGroup
        }.mapNotNull { line ->
            // Without a URI the sound is inside the video segments.
            val uri = attribute(line, "URI") ?: return@mapNotNull null
            AudioTrack(
                url = resolve(root.url, uri) ?: return Result(fragmented = true, edl = null),
                language = attribute(line, "LANGUAGE"),
                name = attribute(line, "NAME"),
                isDefault = line.contains("DEFAULT=YES"),
            )
        }.sortedByDescending { it.isDefault }

        val audioEntries = audio.map { track -> pool.submit(Callable { fetch(track.url)?.let { mediaEntries(Playlist(it.first, it.second)) } }) }
            .map { it.get() }
        // A missing audio track would be silent or drop a language: let mpv read the playlist then.
        if (audioEntries.any { it == null }) return Result(fragmented = true, edl = null)

        val edl = buildString {
            append("edl://!no_chapters;").append(videoEntries)
            audio.forEachIndexed { index, track ->
                append(";!new_stream")
                if (track.language != null || track.name != null) {
                    append(";!track_meta")
                    track.language?.let { append(",lang=").append(quote(it)) }
                    track.name?.let { append(",title=").append(quote(it)) }
                }
                append(';').append(audioEntries[index])
            }
        }
        return Result(fragmented = true, edl = edl)
    }

    /** The init fragment and segments of one media playlist, or null when a timeline can't describe it. */
    private fun mediaEntries(playlist: Playlist): String? {
        val text = playlist.text
        if (!text.contains("#EXT-X-ENDLIST") || text.contains("#EXT-X-BYTERANGE") || text.contains("#EXT-X-DISCONTINUITY")) return null
        val lines = text.lines().map(String::trim)
        if (lines.any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE") }) return null
        val map = lines.filter { it.startsWith("#EXT-X-MAP") }.singleOrNull() ?: return null
        if (map.contains("BYTERANGE")) return null
        val init = attribute(map, "URI")?.let { resolve(playlist.url, it) } ?: return null
        val out = StringBuilder("!mp4_dash,init=").append(quote(init))
        var duration: Double? = null
        var segments = 0
        for (line in lines) {
            when {
                line.startsWith("#EXTINF:") -> duration = line.substring(8).substringBefore(',').trim().toDoubleOrNull()
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val length = duration?.takeIf { it > 0.0 } ?: return null
                    val segment = resolve(playlist.url, line) ?: return null
                    out.append(';').append(quote(segment)).append(",length=").append(String.format(Locale.ROOT, "%.6f", length))
                    duration = null
                    segments++
                }
            }
        }
        return if (segments > 0) out.toString() else null
    }

    private fun fetch(url: String, headers: Map<String, String>): Pair<String, String>? {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(5)).GET()
        headers.forEach { (name, value) ->
            if (name.lowercase() !in SKIPPED_HEADERS) runCatching { request.header(name, value) }
        }
        val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
        return if (response.statusCode() in 200..299) response.body() to response.uri().toString() else null
    }

    /** mpv's length-prefixed form, so no character in an address needs escaping. */
    private fun quote(value: String): String = "%${value.toByteArray(Charsets.UTF_8).size}%$value"

    /** Only http(s) addresses: a playlist must not be able to point the player at local files. */
    private fun resolve(base: String, reference: String): String? =
        runCatching { URI(base).resolve(reference.replace(" ", "%20")).toString() }.getOrNull()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }

    private fun attribute(line: String, name: String): String? =
        Regex("[:,]$name=\"([^\"]*)\"").find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    private val BANDWIDTH = Regex("[:,]BANDWIDTH=(\\d+)")
    private val SKIPPED_HEADERS = setOf("host", "connection", "content-length", "range", "accept-encoding")
}
