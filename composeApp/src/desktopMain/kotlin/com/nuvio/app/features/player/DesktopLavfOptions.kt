package com.nuvio.app.features.player

private const val MegaPlayOrigin = "https://megaplay.buzz"
private const val HlsExtensionCheckDisabled = "extension_picky=0"

internal fun desktopLavfOptions(
    sourceUrl: String,
    headers: Map<String, String>,
    clearKeys: String?,
): String {
    val options = clearKeys?.let(::clearKeyLavfOptions).orEmpty()
    val origin = headers.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
    return if (origin == MegaPlayOrigin) {
        desktopHlsCompatibilityOptions(sourceUrl, options) ?: options
    } else {
        options
    }
}

internal fun desktopHlsCompatibilityOptions(sourceUrl: String, currentOptions: String): String? {
    val path = sourceUrl.substringBefore('?').substringBefore('#')
    if (!path.startsWith("https://") || !path.endsWith(".m3u8", ignoreCase = true)) return null
    if (HlsExtensionCheckDisabled in currentOptions) return null

    // Some HLS sources use names such as .txt and .png for MPEG-TS segments.
    // Keep the nested demuxers and network protocols limited to this HLS use case.
    val formats = "hls,mpegts,aac,mov,webvtt"
    val protocols = "https,http,tls,tcp,crypto"
    val extensions = "aac,ac3,eac3,fmp4,m3u8,m4a,m4s,m4v,m4f,mp4,mov,mpeg,mpegts,ts,vtt,webvtt,cmfv,cmfa,txt,png"
    return listOfNotNull(
        currentOptions.takeIf(String::isNotEmpty),
        HlsExtensionCheckDisabled,
        "allowed_extensions=%${extensions.length}%$extensions",
        "format_whitelist=%${formats.length}%$formats",
        "protocol_whitelist=%${protocols.length}%$protocols",
    ).joinToString(",")
}

internal fun isDesktopHlsExtensionError(text: String): Boolean =
    text.contains("allowed_segment_extensions", ignoreCase = true) ||
        text.contains("mismatches allowed extensions", ignoreCase = true)
