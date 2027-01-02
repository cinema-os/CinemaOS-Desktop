package com.nuvio.app.features.streams

import com.nuvio.app.features.settings.CinemaSettingsRepository

/**
 * Auto-pick ranking shared with the CinemaOS TV app: provider priority first
 * (Movy > HdHub > Wing > MovieBox HD > Neo > 4Movies > LMScript > MoveNerds > RadicalMovies > Hindmoviez > 4KHDHub > VegaMovies > HDhub4u > Movies4u > MoviesDrive > VidRock > Punkflix > PurStream > NetMovie > 111477 > DesiFlix > Vidly > SkyMoviesHD > MoviezWap > StreamHub > MovieBox > Neo Files > KMMovies > ExtraFlix; anime: Anikoto > AnimeX, AnimeWorld, VidCloud, ZokoAnime > KickAssAnime, Kurage, ReCloud > AnimeSalt > MegaPlay),
 * then the best quality this device can really play, with oversized (high bitrate) links
 * pushed back when a lighter, acceptable alternative exists.
 */
internal object AutoPlayRanking {
    private val cameraRelease = Regex("""(?i)(?<![a-z0-9])(?:hd[ ._-]?)?(?:cam(?:rip)?|ts(?![?#])|telesync)(?![a-z0-9])""")
    private val retailRelease = Regex("""(?i)(?<![a-z0-9])(?:web[ ._-]?(?:dl|rip)|blu[ ._-]?ray|bd[ ._-]?rip)(?![a-z0-9])""")
    private const val MAX_AUTOPLAY_BITRATE_MBPS = 12.0

    /**
     * Provider the viewer last played [preferredProviderTitleId] from (saved with the watch progress). Auto-pick
     * prefers it over the default provider priority, so resuming and the next episode keep the same source.
     */
    var preferredProviderName: String? = null
    var preferredProviderTitleId: String? = null

    private val SIZE_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(GB|GiB|MB|MiB)\b""", RegexOption.IGNORE_CASE)
    private val HEVC = Regex("hevc|x265|h\\.?265", RegexOption.IGNORE_CASE)
    private val AV1 = Regex("\\bav1\\b", RegexOption.IGNORE_CASE)
    private val DV = Regex("dolby\\s*vision|\\bdovi\\b|\\bdv\\b", RegexOption.IGNORE_CASE)
    private val HDR = Regex("hdr", RegexOption.IGNORE_CASE)
    private val TEN_BIT = Regex("10[\\s-]?bit|main\\s*10", RegexOption.IGNORE_CASE)
    private val UHD = Regex("4k|2160|uhd", RegexOption.IGNORE_CASE)
    private val P = Regex("(\\d{3,4})\\s*p", RegexOption.IGNORE_CASE)
    private val HD = Regex("\\bhd\\b", RegexOption.IGNORE_CASE)
    private val REMUX = Regex("\\bremux\\b", RegexOption.IGNORE_CASE)
    private val WEB_OR_HLS = Regex("web[-. ]?(dl|rip)|\\.m3u8|\\bhls\\b", RegexOption.IGNORE_CASE)

    /** Provider priority; 0 for anything that is not a CinemaOS source. */
    fun providerRank(addonName: String): Int = when {
        addonName == "CinemaOS" -> 100
        // Whole files, whose hosts often refuse.
        addonName.contains("Neo Files", true) -> 3
        addonName.contains("Movy", true) -> 29
        addonName.contains("4KHDHub", true) -> 19
        addonName.contains("HDhub4u", true) -> 17
        addonName.contains("HdHub", true) -> 28
        addonName.contains("Wing", true) -> 27
        // The website's first server: one file per language, up to 4K.
        addonName.contains("MovieBox HD", true) -> 26
        // Plays at once in several languages, up to 1080p.
        addonName.contains("· Neo", true) -> 25
        // Quick HLS sources that played every link in the 2026-12-19 check (MoveNerds: two of three).
        addonName.contains("4Movies", true) -> 24
        addonName.contains("LMScript", true) -> 23
        addonName.contains("MoveNerds", true) -> 22
        // Direct MP4 files, mostly films.
        addonName.contains("RadicalMovies", true) -> 21
        addonName.contains("Hindmoviez", true) -> 20
        addonName.contains("VegaMovies", true) -> 18
        addonName.contains("Movies4u", true) -> 16
        addonName.contains("MoviesDrive", true) -> 15
        addonName.contains("VidRock", true) -> 14
        addonName.contains("Punkflix", true) -> 13
        addonName.contains("PurStream", true) -> 12
        addonName.contains("NetMovie", true) -> 11
        // Limits how many files a client may open (HTTP 429) / refused its files (HTTP 403).
        addonName.contains("111477", true) -> 10
        addonName.contains("DesiFlix", true) -> 9
        // Slow CDN: only when no other film / series source answered.
        addonName.contains("Vidly", true) -> 8
        // SkyMoviesHD: many files refuse at a given moment. MoviezWap: up to 720p, mostly Telugu.
        addonName.contains("SkyMoviesHD", true) -> 7
        addonName.contains("MoviezWap", true) -> 6
        // Many sites and dubs, but about ten seconds to answer.
        addonName.contains("StreamHub", true) -> 5
        // Since 2027-01 visitors only get 480p, or a 15 minute preview of a film; the rest is for its paying members.
        addonName.contains("MovieBox", true) -> 4
        // HubCloud sites whose files mostly refuse at a given moment.
        addonName.contains("KMMovies", true) -> 2
        addonName.contains("ExtraFlix", true) -> 1
        addonName.contains("Anikoto", true) -> 5
        addonName.contains("AnimeX", true) -> 4
        addonName.contains("AnimeWorld", true) -> 4
        addonName.contains("VidCloud", true) -> 4
        addonName.contains("ZokoAnime", true) -> 4
        addonName.contains("KickAss", true) -> 3
        addonName.contains("Kurage", true) -> 3
        addonName.contains("ReCloud", true) -> 3
        addonName.contains("AnimeSalt", true) -> 2
        addonName.contains("AniZone", true) -> 2
        addonName.contains("MegaPlay", true) -> 1
        else -> 0
    }

    private fun textOf(stream: StreamItem): String =
        listOfNotNull(stream.name, stream.title, stream.description).joinToString(" ")

    fun sizeBytes(stream: StreamItem): Long? {
        stream.behaviorHints.videoSize?.takeIf { it > 0 }?.let { return it }
        val match = SIZE_REGEX.find(textOf(stream)) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val multiplier = if (match.groupValues[2].startsWith("G", true)) 1_073_741_824.0 else 1_048_576.0
        return (value * multiplier).toLong()
    }

    private fun estimatedBitrateMbps(stream: StreamItem, isSeries: Boolean): Double? {
        val size = sizeBytes(stream) ?: return null
        val minutes = if (isSeries) 45 else 120
        return size * 8.0 / (minutes * 60.0) / 1_000_000.0
    }

    fun isHeavy(stream: StreamItem, isSeries: Boolean): Boolean {
        val bitrate = estimatedBitrateMbps(stream, isSeries)
        if (bitrate != null) return bitrate > MAX_AUTOPLAY_BITRATE_MBPS
        return REMUX.containsMatchIn("${stream.name.orEmpty()} ${stream.description.orEmpty()}")
    }

    /** Nominal height declared by the stream (0 when unknown). */
    fun declaredHeight(stream: StreamItem): Int {
        val text = textOf(stream)
        if (UHD.containsMatchIn(text)) return 2160
        P.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return if (HD.containsMatchIn(text)) 720 else 0
    }

    /**
     * Quality this device can really play: the declared height clamped to the display and to the decoder the
     * stream's codec needs. 0 when its codec cannot be decoded at all.
     */
    fun playableHeight(stream: StreamItem): Int {
        val caps = DeviceVideoCapabilities.caps()
        val text = textOf(stream)
        val declared = declaredHeight(stream)
        if (declared <= 0) return 1
        val isAv1 = AV1.containsMatchIn(text)
        val isHevc = HEVC.containsMatchIn(text)
        val isDv = DV.containsMatchIn(text)
        val isHdr = HDR.containsMatchIn(text)
        val tenBit = TEN_BIT.containsMatchIn(text)
        val needsHevc = isHevc || isDv || isHdr || (!isAv1 && declared >= 2160)

        var cap = caps.maxDisplayHeight
        when {
            isAv1 -> {
                if (!caps.av1) return 0
                if (declared >= 2160 && !caps.av1_4k) cap = minOf(cap, 1080)
            }
            needsHevc -> {
                if (!caps.hevc) return 0
                if ((isHdr || tenBit) && !caps.hevc10bit) return 0
                if (declared >= 2160 && !caps.hevc4k) cap = minOf(cap, 1080)
            }
            else -> if (declared >= 2160 && !caps.h264_4k) cap = minOf(cap, 1080)
        }
        return minOf(declared, cap)
    }

    private fun isWebDlOrHls(stream: StreamItem): Boolean =
        WEB_OR_HLS.containsMatchIn("${textOf(stream)} ${stream.playableDirectUrl.orEmpty()}")

    /** Drops links too heavy to stream when an acceptable lighter alternative exists. */
    private fun deprioritiseHeavy(streams: List<StreamItem>, isSeries: Boolean): List<StreamItem> {
        val light = streams.filter { !isHeavy(it, isSeries) && playableHeight(it) >= 720 }
        return if (light.isEmpty()) streams else streams.filter { !isHeavy(it, isSeries) }
    }

    /**
     * True when [stream] is good enough to start playing before the remaining scrapers finish: it can be decoded
     * and carries the preferred audio language (or, for English, an untagged language). Other sources keep loading
     * and are still used when nothing better turns up.
     */
    fun isEarlyAcceptable(
        stream: StreamItem,
        preferredLanguage: String = CinemaSettingsRepository.preferredAudioLanguage.value,
    ): Boolean {
        if (cameraRelease.containsMatchIn(textOf(stream) + " " + stream.behaviorHints.filename.orEmpty())) return false
        if (providerRank(stream.addonName) <= 0) return true
        if (playableHeight(stream) <= 0) return false
        val tier = SourceLanguage.tier(SourceLanguage.of(stream), preferredLanguage)
        return tier == 2 || (tier == 1 && preferredLanguage == CinemaSettingsRepository.DEFAULT_AUDIO_LANGUAGE)
    }

    private class Ranked(val stream: StreamItem, val index: Int, val lang: SourceLanguageInfo)

    /**
     * Orders [streams] best first: playable streams in the preferred audio language first, then provider
     * priority, then quality. A MovieBox dub in a non-preferred language never leads while a MovieBox
     * "Original Audio" link of at least 480p exists. Streams of non-CinemaOS sources are left in their original
     * order (this only re-ranks when at least one CinemaOS source is present).
     */
    fun rank(
        streams: List<StreamItem>,
        isSeries: Boolean,
        preferredLanguage: String = CinemaSettingsRepository.preferredAudioLanguage.value,
    ): List<StreamItem> {
        fun releaseLabel(s: StreamItem) = textOf(s) + " " + s.behaviorHints.filename.orEmpty()
        if (streams.any { retailRelease.containsMatchIn(releaseLabel(it)) && !cameraRelease.containsMatchIn(releaseLabel(it)) }) {
            val (camera, other) = streams.partition { cameraRelease.containsMatchIn(releaseLabel(it)) }
            if (camera.isNotEmpty()) return rank(other, isSeries, preferredLanguage) + camera
        }
        if (streams.any { SourceLanguage.tier(SourceLanguage.of(it), preferredLanguage) == 2 && playableHeight(it) > 0 }) {
            val matching = streams.filterNot {
                val audio = SourceLanguage.of(it)
                audio.kind == StreamAudioKind.DUB && audio.codes.isNotEmpty() && SourceLanguage.tier(audio, preferredLanguage) == 0
            }
            if (matching.size < streams.size) return rank(matching, isSeries, preferredLanguage)
        }
        if (streams.none { providerRank(it.addonName) > 0 }) return streams
        val light = deprioritiseHeavy(streams, isSeries)
        val heavy = streams.filterNot { it in light }
        val caps = DeviceVideoCapabilities.caps()
        val ranked = light.mapIndexed { i, s -> Ranked(s, i, SourceLanguage.of(s)) }
        val hasMovieBoxOriginal = ranked.any {
            it.stream.addonName.contains("MovieBox", true) &&
                it.lang.kind == StreamAudioKind.ORIGINAL &&
                playableHeight(it.stream) >= 480
        }
        fun isForeignMovieBoxDub(r: Ranked) =
            hasMovieBoxOriginal &&
                r.stream.addonName.contains("MovieBox", true) &&
                r.lang.kind == StreamAudioKind.DUB &&
                preferredLanguage !in r.lang.codes
        val (demoted, kept) = ranked.partition { isForeignMovieBoxDub(it) }
        val ordered = kept.sortedWith(
            compareByDescending<Ranked> { it.stream.addonId == CINEMA_ID }
                .thenByDescending { if (playableHeight(it.stream) > 0) 1 else 0 }
                // PixelDrain blocks players for files it treats as hotlinked (HTTP 403); try them last.
                .thenBy { if (textOf(it.stream).contains("pixeldrain", ignoreCase = true)) 1 else 0 }
                .thenByDescending { SourceLanguage.tier(it.lang, preferredLanguage) }
                .thenByDescending {
                    val preferred = preferredProviderName
                    if (preferred != null && it.stream.addonName.equals(preferred, ignoreCase = true) && providerRank(preferred) >= 0) 1 else 0
                }
                .thenByDescending { providerRank(it.stream.addonName) }
                .thenByDescending { playableHeight(it.stream) }
                .thenByDescending { if (isWebDlOrHls(it.stream)) 1 else 0 }
                // A stream that fits the display natively beats a downscaled bigger one.
                .thenByDescending { if (declaredHeight(it.stream) <= caps.maxDisplayHeight) 1 else 0 }
                .thenBy { it.index },
        ).map { it.stream }
        return ordered + demoted.map { it.stream } + heavy
    }
}
