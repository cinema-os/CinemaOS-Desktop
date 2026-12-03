package com.nuvio.app.features.player

import com.nuvio.app.features.settings.CinemaSettingsRepository
import com.nuvio.app.features.streams.SourceLanguage
import com.nuvio.app.features.streams.StreamAudioKind
import com.nuvio.app.features.streams.StreamItem

/**
 * Remembers the audio language the user picks by hand as the "Preferred audio language" setting, so the next
 * movie or episode auto-picks a source in that language when one exists.
 */
internal object PreferredLanguageMemory {
    private val supported = SourceLanguage.OPTIONS.map { it.first }.toSet()

    private fun remember(code: String?) {
        val normalized = code?.lowercase()?.takeIf { it in supported } ?: return
        if (CinemaSettingsRepository.preferredAudioLanguage.value == normalized) return
        CinemaSettingsRepository.setPreferredAudioLanguage(normalized)
    }

    /** A source the user chose by hand (sources panel, quality panel, anime Sub/Dub picker, sources screen). */
    fun learnFromStream(stream: StreamItem) {
        val info = SourceLanguage.of(stream)
        val code = info.primary ?: return
        // A plain subtitle label only names the subtitle language, except for anime where Sub means Japanese audio.
        if (info.kind == StreamAudioKind.SUB && !isAnimeProviderName(stream.addonName)) return
        if (CinemaSettingsRepository.preferredAudioLanguage.value in info.codes) return
        remember(code)
    }

    /** An audio track the user selected in the audio panel. */
    fun learnFromAudioTrack(track: AudioTrack?) {
        remember(normalizeLanguageCode(track?.language))
    }
}
