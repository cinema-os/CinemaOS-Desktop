package com.nuvio.app.features.livetv

/**
 * Kotlin Multiplatform M3U/M3U8 parser ported from iPMan's playlist domain.
 * Supports EXTINF metadata, quoted attributes, common stream protocols,
 * country/language inference and quality cleanup.
 */
object M3uPlaylistParser {
    private val attributeRegex = Regex("""([A-Za-z0-9_-]+)="([^"]*)""")
    private val bracketQualityRegex = Regex(
        """\s*[\(\[\{]\s*(\d{3,4}p|\d{3,4}i|\d{1,2}k|4k|uhd|fhd|hd|sd|hevc|h\.?26[45]|raw|60fps|50fps)\s*[\)\]\}]""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingQualityRegex = Regex("""\s+(\d{3,4}p|\d{3,4}i|4k|uhd|fhd|hd)$""", RegexOption.IGNORE_CASE)
import kotlin.math.abs

/**
 * Common-source M3U/M3U8 parser ported from iPMan's catalogue parser.
 *
 * It parses playlist metadata only. It does not probe, proxy, or claim ownership
 * of stream URLs; playback and availability remain separate native services.
 */
object M3uPlaylistParser {
    private data class Entry(
        var name: String = "",
        var group: String = "Popular",
        var tvgId: String? = null,
        var tvgName: String? = null,
        var logo: String? = null,
        var country: String? = null,
        var language: String = "English",
        var quality: String = "HD",
    )

    private val countryNames = mapOf(
        "us" to "United States", "uk" to "United Kingdom", "gb" to "United Kingdom",
        "pk" to "Pakistan", "in" to "India", "ca" to "Canada", "au" to "Australia",
        "fr" to "France", "de" to "Germany", "it" to "Italy", "es" to "Spain",
        "nl" to "Netherlands", "br" to "Brazil", "mx" to "Mexico", "ar" to "Argentina",
        "tr" to "Turkey", "sa" to "Saudi Arabia", "ae" to "United Arab Emirates",
        "qa" to "Qatar", "za" to "South Africa", "at" to "Austria", "sk" to "Slovakia",
        "jp" to "Japan", "kr" to "South Korea", "cn" to "China", "ru" to "Russia",
    )

    private val countryLanguages = mapOf(
        "pakistan" to "Urdu", "pk" to "Urdu",
        "united states" to "English", "us" to "English",
        "united kingdom" to "English", "uk" to "English", "gb" to "English",
        "canada" to "English", "ca" to "English", "australia" to "English", "au" to "English",
        "france" to "French", "fr" to "French", "germany" to "German", "de" to "German",
        "italy" to "Italian", "it" to "Italian", "spain" to "Spanish", "es" to "Spanish",
        "mexico" to "Spanish", "mx" to "Spanish", "argentina" to "Spanish", "ar" to "Spanish",
        "brazil" to "Portuguese", "br" to "Portuguese", "turkey" to "Turkish", "tr" to "Turkish",
        "saudi arabia" to "Arabic", "sa" to "Arabic", "united arab emirates" to "Arabic", "ae" to "Arabic",
        "qatar" to "Arabic", "qa" to "Arabic", "russia" to "Russian", "ru" to "Russian",
        "china" to "Chinese", "cn" to "Chinese", "japan" to "Japanese", "jp" to "Japanese",
        "south korea" to "Korean", "kr" to "Korean", "india" to "Hindi", "in" to "Hindi",
        "saudi arabia" to "Arabic", "sa" to "Arabic", "united arab emirates" to "Arabic",
        "ae" to "Arabic", "qatar" to "Arabic", "qa" to "Arabic", "russia" to "Russian",
        "ru" to "Russian", "china" to "Chinese", "cn" to "Chinese", "japan" to "Japanese",
        "jp" to "Japanese", "south korea" to "Korean", "kr" to "Korean", "india" to "Hindi",
        "in" to "Hindi",
    )

    private val languageNames = mapOf(
        "eng" to "English", "en" to "English", "urd" to "Urdu", "ur" to "Urdu",
        "hin" to "Hindi", "hi" to "Hindi", "ara" to "Arabic", "ar" to "Arabic",
        "fra" to "French", "fre" to "French", "fr" to "French", "deu" to "German",
        "ger" to "German", "de" to "German", "spa" to "Spanish", "es" to "Spanish",
        "ita" to "Italian", "it" to "Italian", "por" to "Portuguese", "pt" to "Portuguese",
        "tur" to "Turkish", "tr" to "Turkish", "rus" to "Russian", "ru" to "Russian",
        "zho" to "Chinese", "chi" to "Chinese", "zh" to "Chinese", "jpn" to "Japanese",
        "ja" to "Japanese", "kor" to "Korean", "ko" to "Korean", "ben" to "Bengali",
        "bn" to "Bengali", "pan" to "Punjabi", "pa" to "Punjabi",
    )

    private data class PendingChannel(
        val name: String,
        val group: String,
        val logo: String?,
        val tvgId: String?,
        val tvgName: String?,
        val country: String?,
        val countryCode: String?,
        val language: String,
        val quality: String,
    )

    fun parse(content: String, playlistId: String? = null): List<LiveTvChannel> {
        val channels = mutableListOf<LiveTvChannel>()
        var pending: PendingChannel? = null
        val pendingHeaders = mutableMapOf<String, String>()

        content.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val attrs = attributeRegex.findAll(line)
                    .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                val rawName = displayName(line).ifBlank { attrs["tvg-name"] ?: "Live Channel" }
                val group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Popular"
                val tvgId = attrs["tvg-id"]
                val rawCountry = attrs["tvg-country"]?.takeIf { it.isNotBlank() }
                val countryCode = rawCountry?.takeIf { it.length in 2..3 }?.uppercase()
                    ?: tvgId?.let { Regex("""\.([a-z]{2})(?:@|\.|$)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.uppercase() }
                val country = resolveCountry(rawCountry, tvgId)
                val language = attrs["tvg-language"]?.let { languageNames[it.lowercase()] ?: it }
                    ?: country?.let { countryLanguages[it.lowercase()] }
                    ?: "English"
                val (cleanName, quality) = cleanNameAndQuality(rawName, group)
                pendingHeaders.clear()
                pending = PendingChannel(
                    name = cleanName,
                    group = group,
                    logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                    tvgId = tvgId,
                    tvgName = attrs["tvg-name"],
                    country = country,
                    countryCode = countryCode,
                    language = language,
                    quality = quality,
                )
            } else if (pending != null && line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val option = line.substringAfter(':').substringBefore('=').trim().lowercase()
                val value = line.substringAfter('=', "").trim().trim('"')
                val headerName = when (option) {
                    "http-user-agent" -> "User-Agent"
                    "http-referrer", "http-referer" -> "Referer"
                    "http-origin" -> "Origin"
                    else -> null
                }
                if (headerName != null && value.isNotBlank()) pendingHeaders[headerName] = value
            } else if (!line.startsWith("#") && pending != null) {
                if (line.startsWith("http://", true) ||
                    line.startsWith("https://", true) ||
                    line.startsWith("rtmp://", true)
                ) {
                    val info = pending
                    val base = slug(info.tvgId.orEmpty()).ifBlank {
                        listOf(info.name, info.country.orEmpty(), info.quality)
                            .filter { it.isNotBlank() }
                            .joinToString("-") { slug(it) }
                    }.ifBlank { "channel" }
                    val hash = stableHash(line)
                    // Channel IDs are playlist-scoped: the same stream may legitimately belong
                    // to more than one imported playlist, and removing one must not orphan another.
                    val playlistPrefix = playlistId?.let { "${slug(it)}-" }.orEmpty()
                    channels += LiveTvChannel(
                        id = "$playlistPrefix$base-$hash",
                        name = info.name,
                        streamUrl = line,
                        sourceHeaders = pendingHeaders.toMap(),
                        group = info.group,
                        logoUrl = info.logo,
                        tvgId = info.tvgId,
                        tvgName = info.tvgName,
                        country = info.country,
                        countryCode = info.countryCode,
                        language = info.language,
                        quality = info.quality,
                        playlistId = playlistId,
                        description = "Live broadcast stream on ${info.group} network.",
                    )
                }
                pending = null
                pendingHeaders.clear()
            }
        }
        return channels.distinctBy { it.id }
    }

    private fun displayName(extinfLine: String): String {
        var insideQuotes = false
        for (index in extinfLine.indices) {
            when (extinfLine[index]) {
                '"' -> insideQuotes = !insideQuotes
                ',' -> if (!insideQuotes) return extinfLine.substring(index + 1).trim()
            }
        }
        return "Live Channel"
    }

    fun cleanNameAndQuality(rawName: String, rawGroup: String? = null): Pair<String, String> {
        var name = rawName.trim()
        var extracted: String? = null
        val bracket = bracketQualityRegex.find(name)
        if (bracket != null) {
            extracted = bracket.groupValues[1].uppercase()
            name = name.replace(bracketQualityRegex, "").trim()
        }
        val trailing = trailingQualityRegex.find(name)
        if (trailing != null) {
            if (extracted == null) extracted = trailing.groupValues[1].uppercase()
            name = name.replace(trailingQualityRegex, "").trim()
        }
        val combined = "$rawName ${rawGroup.orEmpty()}".lowercase()
        val quality = extracted ?: when {
    private val attributeRegex = Regex("""([\w-]+)\s*=\s*"([^"]*)""")
    private val resolutionRegex = Regex("""[\(\[\{]\s*(\d{3,4}p|\d{3,4}i|\d{1,2}k|4k|uhd|fhd|hd|sd|hevc|h\.?26[45]|raw|60fps|50fps)\s*[\)\]\}]""", RegexOption.IGNORE_CASE)
    private val trailingResolutionRegex = Regex("""\s+(\d{3,4}p|\d{3,4}i|4k|uhd|fhd|hd)$""", RegexOption.IGNORE_CASE)

    fun parse(content: String): List<LiveTvChannel> {
        val channels = mutableListOf<LiveTvChannel>()
        var current: Entry? = null

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) -> current = parseInfo(line)
                line.startsWith("#") -> Unit
                current != null -> {
                    val entry = current!!
                    if (line.startsWith("https://", true) ||
                        line.startsWith("http://", true) ||
                        line.startsWith("rtmp://", true)
                    ) {
                        val base = entry.tvgId?.let(::slug).orEmpty().ifBlank {
                            listOfNotNull(
                                slug(entry.name),
                                entry.country?.let(::slug)?.takeIf(String::isNotBlank),
                                slug(entry.quality),
                            ).joinToString("-")
                        }.ifBlank { "channel" }
                        val hash = line.fold(0L) { acc, char -> ((acc * 31L + char.code) and 0xffffffffL) }
                            .let { if (it >= 0x80000000L) it - 0x100000000L else it }
                        val suffix = abs(hash).toString(36).take(4)
                        channels += LiveTvChannel(
                            id = "$base-$suffix",
                            name = entry.name.ifBlank { "Live Channel" },
                            group = entry.group.ifBlank { "Popular" },
                            streamUrl = line,
                            logoUrl = entry.logo,
                            tvgId = entry.tvgId,
                            tvgName = entry.tvgName,
                            country = entry.country,
                            language = entry.language,
                            quality = entry.quality,
                            description = "Live broadcast stream on ${entry.group.ifBlank { "IPTV" }} network. High-quality 24/7 transmission.",
                        )
                    }
                    current = null
                }
            }
        }
        return channels
    }

    private fun parseInfo(line: String): Entry {
        val attrs = attributeRegex.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
        val rawName = line.substringAfterLast(',', "Live Channel").trim().ifBlank { "Live Channel" }
        val rawCountry = attrs["tvg-country"]?.trim().orEmpty()
        val tvgId = attrs["tvg-id"]?.takeIf(String::isNotBlank)
        val countryFromId = tvgId?.let { Regex("""\.([a-z]{2})(?:@|\.|$)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
        val countryCode = (rawCountry.ifBlank { countryFromId.orEmpty() }).lowercase()
        val country = if (countryCode.isBlank()) null else countryNames[countryCode] ?: rawCountry.ifBlank { countryCode.uppercase() }
        val rawLanguage = attrs["tvg-language"]?.trim().orEmpty()
        val language = languageNames[rawLanguage.lowercase()] ?: rawLanguage.ifBlank {
            country?.let { countryLanguages[it.lowercase()] } ?: "English"
        }
        val rawGroup = attrs["group-title"]?.trim().orEmpty().ifBlank { "Popular" }
        val (cleanName, quality) = cleanNameAndQuality(rawName, rawGroup)
        return Entry(
            name = cleanName,
            group = rawGroup,
            tvgId = tvgId,
            tvgName = attrs["tvg-name"]?.takeIf(String::isNotBlank),
            logo = attrs["tvg-logo"]?.takeIf(String::isNotBlank),
            country = country,
            language = language,
            quality = quality,
        )
    }

    private fun cleanNameAndQuality(rawName: String, rawGroup: String): Pair<String, String> {
        var name = rawName.trim()
        var quality: String? = resolutionRegex.find(name)?.groupValues?.getOrNull(1)?.uppercase()
        if (quality != null) name = resolutionRegex.replace(name, "").trim()
        val trailing = trailingResolutionRegex.find(name)
        if (trailing != null) {
            if (quality == null) quality = trailing.groupValues[1].uppercase()
            name = trailingResolutionRegex.replace(name, "").trim()
        }
        val combined = "$rawName $rawGroup".lowercase()
        val resolved = quality ?: when {
            "4k" in combined || "uhd" in combined || "2160" in combined -> "4K"
            "fhd" in combined || "1080" in combined -> "1080p"
            "720" in combined || "hd" in combined -> "HD"
            "576" in combined -> "576p"
            "480" in combined -> "480p"
            "360" in combined -> "360p"
            "240" in combined -> "240p"
            "sd" in combined -> "SD"
            else -> "HD"
        }
        name = name
            .replace(Regex("""\[\s*not\s*24/7\s*\]|\(\s*not\s*24/7\s*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\s*geo[- ]?blocked\s*\]|\(\s*geo[- ]?blocked\s*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\(\s*\)|\s*\[\s*\]|\s*\{\s*\}"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return (name.ifBlank { rawName }) to quality
    }

    private fun resolveCountry(rawCountry: String?, tvgId: String?): String? {
        val raw = rawCountry?.trim()?.takeIf { it.isNotBlank() }
            ?: tvgId?.let { Regex("""\.([a-z]{2})(?:@|\.|$)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
            ?: return null
        val key = raw.lowercase()
        return countryNames[key] ?: raw.uppercase().takeIf { raw.length in 2..3 } ?: raw
        return (name.ifBlank { rawName }) to resolved
    }

    private fun slug(value: String): String = value.lowercase().trim()
        .replace(Regex("""[^\w\s-]"""), "")
        .replace(Regex("""[\s_-]+"""), "-")
        .trim('-')

    private fun stableHash(value: String): String {
        var hash = 0
        value.forEach { hash = (hash shl 5) - hash + it.code }
        val unsigned = if (hash == Int.MIN_VALUE) Int.MAX_VALUE else kotlin.math.abs(hash)
        return unsigned.toString(36).take(4)
    }
}
