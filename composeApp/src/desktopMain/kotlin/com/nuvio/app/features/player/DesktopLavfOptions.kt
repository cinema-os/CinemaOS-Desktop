package com.nuvio.app.features.player

private const val MegaPlayOrigin = "https://megaplay.buzz"

internal fun desktopLavfOptions(
    sourceUrl: String,
    headers: Map<String, String>,
    clearKeys: String?,
): String = buildList {
    clearKeys?.let(::clearKeyLavfOptions)?.takeIf(String::isNotEmpty)?.let(::add)
    val origin = headers.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
    val path = sourceUrl.substringBefore('?').substringBefore('#')
    if (origin == MegaPlayOrigin && path.startsWith("https://") && path.endsWith(".m3u8", ignoreCase = true)) {
        // MegaPlay serves MPEG-TS segments using names such as .txt and .png.
        // Keep the nested demuxers and network protocols limited to this HLS use case.
        val formats = "hls,mpegts,aac,mov,webvtt"
        val protocols = "https,http,tls,tcp,crypto"
        add("extension_picky=0")
        add("format_whitelist=%${formats.length}%$formats")
        add("protocol_whitelist=%${protocols.length}%$protocols")
    }
}.joinToString(",")
