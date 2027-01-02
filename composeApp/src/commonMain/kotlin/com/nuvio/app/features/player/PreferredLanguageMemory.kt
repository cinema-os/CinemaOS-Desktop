package com.nuvio.app.features.player

import com.nuvio.app.features.settings.CinemaSettingsRepository
import com.nuvio.app.features.streams.SourceLanguage
import com.nuvio.app.features.streams.StreamAudioKind
import com.nuvio.app.features.streams.StreamItem

/**
 * Remembers the audio and subtitle language the user picks by hand as the preferred ones, so the next movie or
 * episode starts in that language when it has it. Does nothing while
 * [CinemaSettingsRepository.rememberPickedLanguage] is off.
 */
internal object PreferredLanguageMemory {
    private val supported = SourceLanguage.OPTIONS.map { it.first }.toSet()

    private val enabled: Boolean get() = CinemaSettingsRepository.rememberPickedLanguage.value

    /** The language of the audio track to start with inside the next video, for any language the player knows. */
    private fun rememberTrackLanguage(code: String?) {
        val normalized = trackLanguageToRemember(code) ?: return
        PlayerSettingsRepository.setPreferredAudioLanguage(normalized)
    }

    private fun remember(code: String?) {
        val normalized = code?.lowercase()?.takeIf { it in supported } ?: return
        if (CinemaSettingsRepository.preferredAudioLanguage.value == normalized) return
        CinemaSettingsRepository.setPreferredAudioLanguage(normalized)
    }

    /** A source the user chose by hand (sources panel, quality panel, anime Sub/Dub picker, sources screen). */
    fun learnFromStream(stream: StreamItem) {
        if (!enabled) return
        val info = SourceLanguage.of(stream)
        val code = info.primary ?: return
        // A plain subtitle label only names the subtitle language, except for anime where Sub means Japanese audio.
        if (info.kind == StreamAudioKind.SUB && !isAnimeProviderName(stream.addonName)) return
        // A link that names several languages does not say which one was wanted.
        info.codes.singleOrNull()?.let(::rememberTrackLanguage)
        if (CinemaSettingsRepository.preferredAudioLanguage.value in info.codes) return
        remember(code)
    }

    /**
     * A subtitle the user selected. Its language becomes the preferred one, which also turns "Always show subtitles"
     * on, so the next title starts with it. "Forced only" is a choice of its own and stays.
     */
    fun learnFromSubtitle(language: String?) {
        val code = normalizeLanguageCode(language) ?: return
        if (code == SubtitleLanguageOption.NONE || code == SubtitleLanguageOption.FORCED || code == "und" || code == "unknown") return
        val current = PlayerSettingsRepository.uiState.value.preferredSubtitleLanguage
        if (current == SubtitleLanguageOption.FORCED || code == normalizeLanguageCode(current)) return
        if (current == SubtitleLanguageOption.NONE && !enabled) return
        PlayerSettingsRepository.setPreferredSubtitleLanguage(code)
    }

    /** An audio track the user selected in the audio panel. */
    fun learnFromAudioTrack(track: AudioTrack?) {
        if (!enabled) return
        rememberTrackLanguage(track?.language)
        remember(normalizeLanguageCode(track?.language))
    }
}

/** The code to store for a picked track, or null when the track names no real language ("und", "mul", empty). */
internal fun trackLanguageToRemember(language: String?): String? {
    val normalized = normalizeLanguageCode(language) ?: return null
    // The list writes some codes in mixed case ("pt-BR"). "en-us" is not on it, "en" is.
    return listOf(normalized, normalized.substringBefore('-')).firstNotNullOfOrNull { code ->
        AvailableLanguageOptions.firstOrNull { it.code.equals(code, ignoreCase = true) }?.code
    }
}
