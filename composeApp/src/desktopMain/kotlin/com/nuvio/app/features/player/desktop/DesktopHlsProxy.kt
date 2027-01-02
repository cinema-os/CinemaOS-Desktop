package com.nuvio.app.features.player.desktop

import co.touchlab.kermit.Logger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Local HLS proxy for links whose segments are MPEG-TS disguised as images (anime CDNs put a fake
 * PNG/JPEG/GIF header in front of each .ts). ffmpeg probes such a segment as a picture and plays a
 * one-second green frame; ExoPlayer on the phone resyncs on the TS sync byte instead. This proxy
 * rewrites the playlists so every segment comes through here and drops the bytes before the
 * first TS packet. Encrypted (EXT-X-KEY) and fMP4 (EXT-X-MAP) segments pass through unchanged.
 */
internal object DesktopHlsProxy {
    private val log = Logger.withTag("HlsProxy")
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(12))
        .build()
    /** Headers per wrapped stream; the oldest go first, so the one playing now stays. */
    private val sessions: MutableMap<String, Map<String, String>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Map<String, String>>() {
            override fun removeEldestEntry(eldest: Map.Entry<String, Map<String, String>>): Boolean = size > 64
        },
    )
    private val random = SecureRandom()
    /** Segment order per session, so the proxy can fetch the next segments ahead of mpv. */
    private val segmentOrder = ConcurrentHashMap<String, List<String>>()
    /** Segments being fetched ahead (url -> body). Small: a few segments per playing stream. */
    private val prefetched = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<ByteArray?>>()
    private const val PrefetchAhead = 3
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "hls-proxy").apply { isDaemon = true } }

    @Volatile private var server: ServerSocket? = null

    private fun port(): Int {
        server?.let { if (!it.isClosed) return it.localPort }
        synchronized(this) {
            server?.let { if (!it.isClosed) return it.localPort }
            val socket = ServerSocket(0, 64, InetAddress.getLoopbackAddress())
            server = socket
            pool.execute {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    pool.execute { runCatching { handle(client) }.onFailure { log.w { "request failed: ${it.message}" } } }
                }
            }
            return socket.localPort
        }
    }

    fun looksLikeHls(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            (lower.contains(".m3u8") || lower.contains("/playlist") || lower.contains("master.txt") ||
                // AnimeX names its playlists .txt
                lower.substringBefore('?').endsWith(".txt"))
    }

    /**
     * True only when the stream's first segment is disguised as an image. Normal HLS goes straight
     * to mpv (the proxy buffers whole segments, which slows start-up). Costs two small requests.
     */
    fun needsProxy(url: String, headers: Map<String, String>): Boolean = runCatching {
        var playlistUrl = url
        var text = String(fetch(playlistUrl, headers, timeoutSeconds = 3)?.takeIf { it.first in 200..299 }?.second ?: return false)
        if (text.contains("#EXT-X-STREAM-INF")) {
            val variant = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
            playlistUrl = URI(playlistUrl).resolve(variant).toString()
            text = String(fetch(playlistUrl, headers, timeoutSeconds = 3)?.takeIf { it.first in 200..299 }?.second ?: return false)
        }
        if (text.lines().any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE") } || text.contains("#EXT-X-MAP")) {
            return false
        }
        val segment = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
        // Read enough of the first segment to find where the real MPEG-TS starts.
        val head = fetch(URI(playlistUrl).resolve(segment).toString(), headers + ("Range" to "bytes=0-65535"), timeoutSeconds = 3)?.takeIf { it.first in 200..299 }?.second ?: return false
        isDisguisedTs(head).also { log.i { "HLS first segment disguised=$it" } }
    }.getOrDefault(false)

    private val trimmedMasters = ConcurrentHashMap<String, String>()

    /**
     * For a master playlist with several qualities, serves (from the loopback) a trimmed master
     * that keeps only the best variant (highest bandwidth up to 1080p) plus the audio and subtitle
     * renditions it uses, all as absolute CDN URLs. mpv then opens one quality instead of probing
     * every variant, while separate audio tracks and playlist subtitles still work. Null when the
     * stream should be left as is.
     */
    fun preferredVariant(url: String, headers: Map<String, String>): String? = runCatching {
        val text = String(fetch(url, headers)?.takeIf { it.first in 200..299 }?.second ?: return null)
        if (!text.contains("#EXT-X-STREAM-INF")) return null
        val base = URI(url)
        val lines = text.lines().map { it.trim() }
        data class Variant(val inf: String, val uri: String, val bandwidth: Long, val height: Int)
        val variants = lines.mapIndexedNotNull { i, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) return@mapIndexedNotNull null
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
            val bw = Regex("(?:^|[:,])BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val h = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            Variant(line, uri, bw, h)
        }
        if (variants.size < 2) return null
        val best = (variants.filter { it.height in 1..1080 }.ifEmpty { variants }).maxByOrNull { it.bandwidth } ?: return null
        fun attr(name: String) = Regex("$name=\"([^\"]+)\"").find(best.inf)?.groupValues?.get(1)
        val wantedGroups = listOfNotNull(attr("AUDIO"), attr("SUBTITLES"), attr("CLOSED-CAPTIONS"))
        val uriAttr = Regex("URI=\"([^\"]+)\"")
        val out = StringBuilder("#EXTM3U\n")
        lines.forEach { line ->
            when {
                line.startsWith("#EXT-X-VERSION") || line.startsWith("#EXT-X-INDEPENDENT-SEGMENTS") ||
                    line.startsWith("#EXT-X-SESSION-KEY") || line.startsWith("#EXT-X-START") ->
                    out.append(uriAttr.replace(line) { m -> "URI=\"${base.resolve(m.groupValues[1])}\"" }).append('\n')
                line.startsWith("#EXT-X-MEDIA") -> {
                    val group = Regex("GROUP-ID=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                    if (group != null && group in wantedGroups) {
                        out.append(uriAttr.replace(line) { m -> "URI=\"${base.resolve(m.groupValues[1])}\"" }).append('\n')
                    }
                }
            }
        }
        out.append(best.inf).append('\n').append(base.resolve(best.uri)).append('\n')
        val id = newId()
        trimmedMasters[id] = out.toString()
        if (trimmedMasters.size > 32) trimmedMasters.keys.take(trimmedMasters.size - 32).forEach { trimmedMasters.remove(it) }
        log.i { "HLS: ${best.height}p of ${variants.size} variants, groups=${wantedGroups.size}" }
        "http://127.0.0.1:${port()}/x/$id/master.m3u8"
    }.getOrNull()

    /** True when the bytes are MPEG-TS with junk (a fake image or anything else) in front of it. */
    private fun isDisguisedTs(b: ByteArray): Boolean = !startsWithTs(b) && tsStartOffset(b) > 0

    private fun startsWithTs(b: ByteArray): Boolean =
        b.size > 376 && b[0] == 0x47.toByte() && b[188] == 0x47.toByte() && b[376] == 0x47.toByte()

    private fun tsStartOffset(b: ByteArray): Int {
        val limit = minOf(b.size - 377, 64 * 1024)
        for (i in 1 until limit.coerceAtLeast(1)) {
            if (b[i] == 0x47.toByte() && b[i + 188] == 0x47.toByte() && b[i + 376] == 0x47.toByte()) return i
        }
        return -1
    }

    private fun isImageHeader(b: ByteArray): Boolean =
        b.size >= 4 && (
            (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()) ||
                (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) ||
                (b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()) ||
                (b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte())
            )

    /** Returns a loopback URL that serves [url] through the proxy with [headers]. */
    fun wrap(url: String, headers: Map<String, String>): String {
        val id = newId()
        sessions[id] = headers
        return "http://127.0.0.1:${port()}/m/$id/${enc(url)}.m3u8"
    }

    /** Not guessable, so another program or a web page on this computer can't use the proxy. */
    private fun newId(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    private fun enc(url: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())
    private fun dec(token: String) = String(Base64.getUrlDecoder().decode(token.substringBefore('.')))

    private fun handle(socket: Socket) = socket.use { s ->
        s.soTimeout = 60_000
        val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
        val requestLine = reader.readLine() ?: return
        var rangeStart = 0L
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("range:", ignoreCase = true)) {
                rangeStart = Regex("bytes=(\\d+)-").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            }
        }
        val path = requestLine.split(' ').getOrNull(1) ?: return
        val parts = path.trimStart('/').split('/')
        val out = s.getOutputStream()
        if (parts.size < 2 || (parts[0] != "x" && parts.size < 3)) return respond(out, 404, "text/plain", ByteArray(0))
        val kind = parts[0]
        if (kind == "x") {
            val body = trimmedMasters[parts[1]] ?: return respond(out, 404, "text/plain", ByteArray(0))
            return respond(out, 200, "application/vnd.apple.mpegurl", body.toByteArray())
        }
        val headers = sessions[parts[1]] ?: return respond(out, 404, "text/plain", ByteArray(0))
        val target = runCatching { dec(parts[2]) }.getOrNull() ?: return respond(out, 400, "text/plain", ByteArray(0))
        if (kind == "s") {
            prefetchAfter(parts[1], target, headers)
            // Always answer with the whole (cleaned) segment and its length. Without a length ffmpeg
            // treated the end of a segment as a dropped connection and asked again from that byte; the
            // proxy then resent the segment from the start and playback looped a few seconds forever.
            val body = prefetched.remove(target)
                ?.let { future -> runCatching { future.get(40, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() }
                ?: fetch(target, headers)?.let { (status, bytes, _) ->
                    if (status !in 200..299) return respond(out, status, "application/octet-stream", bytes)
                    bytes
                }
                ?: return respond(out, 502, "text/plain", ByteArray(0))
            return respondSegment(out, stripFakeHeader(body), rangeStart)
        }
        val upstream = fetch(target, headers) ?: return respond(out, 502, "text/plain", ByteArray(0))
        val (status, body, finalUrl) = upstream
        if (status !in 200..299) return respond(out, status, "application/octet-stream", body)
        when (kind) {
            "m" -> respond(out, 200, "application/vnd.apple.mpegurl", rewritePlaylist(String(body), finalUrl, parts[1]).toByteArray())
            "s" -> respond(out, 200, "video/mp2t", stripFakeHeader(body))
            else -> respond(out, 200, "application/octet-stream", body)
        }
    }

    private fun fetch(url: String, headers: Map<String, String>, timeoutSeconds: Long = 40): Triple<Int, ByteArray, String>? = runCatching {
        val builder = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(timeoutSeconds)).GET()
        headers.forEach { (k, v) ->
            if (!k.equals("host", true) && !k.equals("connection", true) && !k.equals("content-length", true)) {
                runCatching { builder.header(k, v) }
            }
        }
        val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
        Triple(response.statusCode(), response.body(), response.uri().toString())
    }.onFailure { log.w { "HLS upstream request failed: ${it::class.simpleName}" } }.getOrNull()

    private fun rewritePlaylist(text: String, baseUrl: String, session: String): String {
        val base = URI(baseUrl)
        val encrypted = text.lines().any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE") }
        val fmp4 = text.contains("#EXT-X-MAP")
        val isMaster = text.contains("#EXT-X-STREAM-INF")
        val segmentKind = if (encrypted || fmp4) "r" else "s"
        val uriAttr = Regex("URI=\"([^\"]+)\"")
        var nextIsVariant = false
        val order = mutableListOf<String>()
        return text.lines().joinToString("\n") { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> raw
                line.startsWith("#") -> {
                    nextIsVariant = line.startsWith("#EXT-X-STREAM-INF")
                    if (line.startsWith("#EXT-X-MEDIA") || line.startsWith("#EXT-X-I-FRAME-STREAM-INF")) {
                        uriAttr.replace(raw) { m -> "URI=\"${local("m", session, base.resolve(m.groupValues[1]).toString())}\"" }
                    } else if (line.startsWith("#EXT-X-KEY") || line.startsWith("#EXT-X-MAP")) {
                        uriAttr.replace(raw) { m -> "URI=\"${local("r", session, resolve(base, m.groupValues[1]))}\"" }
                    } else raw
                }
                else -> {
                    val absolute = resolve(base, line)
                    val kind = if (isMaster || nextIsVariant || absolute.lowercase().contains(".m3u8")) "m" else segmentKind
                    nextIsVariant = false
                    if (kind == "s") order += absolute
                    local(kind, session, absolute)
                }
            }
        }.also {
            if (order.isNotEmpty()) {
                segmentOrder[session] = order
                // Start the first segments now, in parallel, so playback starts without waiting.
                val headers = sessions[session] ?: emptyMap()
                order.take(PrefetchAhead).forEach { prefetch(it, headers) }
            }
        }
    }

    private fun prefetch(url: String, headers: Map<String, String>) {
        if (prefetched.containsKey(url)) return
        if (prefetched.size > 24) prefetched.keys.take(prefetched.size - 24).forEach { prefetched.remove(it) }
        prefetched[url] = java.util.concurrent.CompletableFuture.supplyAsync({
            fetch(url, headers)?.takeIf { it.first in 200..299 }?.second
        }, pool)
    }

    private fun prefetchAfter(session: String, url: String, headers: Map<String, String>) {
        val order = segmentOrder[session] ?: return
        val index = order.indexOf(url).takeIf { it >= 0 } ?: return
        order.drop(index + 1).take(PrefetchAhead).forEach { prefetch(it, headers) }
    }

    /** Streams a segment to mpv as it downloads, dropping any junk before the first TS packet. */
    private fun streamSegment(out: OutputStream, url: String, headers: Map<String, String>) {
        val response = runCatching {
            val builder = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(40)).GET()
            headers.forEach { (k, v) ->
                if (!k.equals("host", true) && !k.equals("connection", true) && !k.equals("content-length", true)) {
                    runCatching { builder.header(k, v) }
                }
            }
            client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream())
        }.getOrNull() ?: return respond(out, 502, "text/plain", ByteArray(0))
        response.body().use { input ->
            if (response.statusCode() !in 200..299) {
                return respond(out, response.statusCode(), "application/octet-stream", input.readBytes())
            }
            val head = input.readNBytes(64 * 1024)
            val start = if (startsWithTs(head)) 0 else tsStartOffset(head).coerceAtLeast(0)
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nAccess-Control-Allow-Origin: *\r\n" +
                    "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
            )
            out.write(head, start, head.size - start)
            input.copyTo(out, 64 * 1024)
            out.flush()
        }
    }

    private fun resolve(base: URI, ref: String): String =
        if (ref.startsWith("data:")) ref else runCatching { base.resolve(ref.replace(" ", "%20")).toString() }.getOrDefault(ref)

    private fun local(kind: String, session: String, url: String): String =
        if (url.startsWith("data:")) url
        else "http://127.0.0.1:${port()}/$kind/$session/${enc(url)}" + if (kind == "m") ".m3u8" else ".ts"

    private fun stripFakeHeader(bytes: ByteArray): ByteArray {
        if (bytes.size < 564 || startsWithTs(bytes)) return bytes
        val limit = minOf(bytes.size - 377, 64 * 1024)
        for (i in 0 until limit) {
            if (bytes[i] == 0x47.toByte() && bytes[i + 188] == 0x47.toByte() && bytes[i + 376] == 0x47.toByte()) {
                return bytes.copyOfRange(i, bytes.size)
            }
        }
        return bytes
    }

    /** Sends a segment, or only its tail when the player resumes it with a Range request. */
    private fun respondSegment(out: OutputStream, body: ByteArray, rangeStart: Long) {
        if (rangeStart <= 0L) return respond(out, 200, "video/mp2t", body)
        val start = rangeStart.coerceAtMost(body.size.toLong()).toInt()
        val head = "HTTP/1.1 206 Partial Content\r\nContent-Type: video/mp2t\r\n" +
            "Content-Range: bytes $start-${body.size - 1}/${body.size}\r\nContent-Length: ${body.size - start}\r\n" +
            "Accept-Ranges: bytes\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body, start, body.size - start)
        out.flush()
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        val head = "HTTP/1.1 $status OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

}
