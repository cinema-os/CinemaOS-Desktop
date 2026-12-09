package com.nuvio.app.features.player

private const val HlsExtensionCheckDisabled = "extension_picky=0"

internal fun desktopLavfOptions(
    sourceUrl: String,
    @Suppress("UNUSED_PARAMETER") headers: Map<String, String>,
    clearKeys: String?,
): String {
    val options = clearKeys?.let(::clearKeyLavfOptions).orEmpty()
    // Like upstream Nuvio: plain HLS gets no extra demuxer options (they slow start-up). The
    // compatibility options are applied only after mpv reports a segment extension error.
    return options
}

internal fun desktopHlsCompatibilityOptions(sourceUrl: String, currentOptions: String): String? {
    val path = sourceUrl.substringBefore('?').substringBefore('#')
    if (!path.startsWith("https://") || !path.endsWith(".m3u8", ignoreCase = true)) return null
    if (HlsExtensionCheckDisabled in currentOptions) return null

    // Some HLS sources use names such as .txt and .png for MPEG-TS segments.
    // Keep the nested demuxers and network protocols limited to this HLS use case.
    val formats = "hls,mpegts,aac,mp3,ac3,eac3,mov,webvtt"
    val protocols = "https,http,tls,tcp,crypto,data"
    val extensions = "aac,ac3,eac3,fmp4,m3u8,m4a,m4s,m4v,m4f,mp4,mov,mpeg,mpegts,ts,vtt,webvtt,cmfv,cmfa,txt,png,jpg,jpeg,webp,gif,ico,html,htm,js,css,json,bin"
    return listOfNotNull(
        currentOptions.takeIf(String::isNotEmpty),
        HlsExtensionCheckDisabled,
        // Keep one connection per host and fetch segments in parallel (big start-up win on CDNs).
        "http_persistent=1",
        "http_multiple=1",
        "allowed_extensions=%${extensions.length}%$extensions",
        "format_whitelist=%${formats.length}%$formats",
        "protocol_whitelist=%${protocols.length}%$protocols",
    ).joinToString(",")
}

internal fun isDesktopHlsExtensionError(text: String): Boolean =
    text.contains("allowed_segment_extensions", ignoreCase = true) ||
        text.contains("mismatches allowed extensions", ignoreCase = true)
