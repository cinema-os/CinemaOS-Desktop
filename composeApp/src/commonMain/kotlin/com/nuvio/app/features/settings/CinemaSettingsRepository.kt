package com.nuvio.app.features.settings

import com.nuvio.app.core.storage.CinemaPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** CinemaOS-only switches: Streaming mode, launch intro and the preferred source audio language. */
internal object CinemaSettingsRepository {
    private const val INTRO_KEY = "show_intro_on_launch"
    private const val AUDIO_LANG_KEY = "preferred_source_audio_language"
    private const val REMEMBER_AUDIO_LANG_KEY = "remember_picked_audio_language"
    private const val STREAMING_MODE_KEY = "streaming_mode"
    const val DEFAULT_AUDIO_LANGUAGE = "en"

    /** On: videos come from CinemaOS's own sources. Off: from the user's addons and plugins. */
    private val _streamingMode = MutableStateFlow(CinemaPrefs.getBoolean(STREAMING_MODE_KEY, true))
    val streamingMode: StateFlow<Boolean> = _streamingMode.asStateFlow()

    /** On: the language picked in the player is used for the next titles too. Off: the set language stays fixed. */
    private val _rememberPickedLanguage = MutableStateFlow(CinemaPrefs.getBoolean(REMEMBER_AUDIO_LANG_KEY, true))
    val rememberPickedLanguage: StateFlow<Boolean> = _rememberPickedLanguage.asStateFlow()

    private val _showIntro = MutableStateFlow(CinemaPrefs.getBoolean(INTRO_KEY, false))
    val showIntro: StateFlow<Boolean> = _showIntro.asStateFlow()

    private val _preferredAudioLanguage =
        MutableStateFlow(CinemaPrefs.getString(AUDIO_LANG_KEY)?.takeIf { it.isNotBlank() } ?: DEFAULT_AUDIO_LANGUAGE)
    val preferredAudioLanguage: StateFlow<String> = _preferredAudioLanguage.asStateFlow()

    /** Re-reads persisted values (the Android store is attached after this object may have been touched). */
    fun reload() {
        _streamingMode.value = CinemaPrefs.getBoolean(STREAMING_MODE_KEY, true)
        _rememberPickedLanguage.value = CinemaPrefs.getBoolean(REMEMBER_AUDIO_LANG_KEY, true)
        _showIntro.value = CinemaPrefs.getBoolean(INTRO_KEY, false)
        _preferredAudioLanguage.value =
            CinemaPrefs.getString(AUDIO_LANG_KEY)?.takeIf { it.isNotBlank() } ?: DEFAULT_AUDIO_LANGUAGE
    }

    fun setStreamingMode(enabled: Boolean) {
        _streamingMode.value = enabled
        CinemaPrefs.putBoolean(STREAMING_MODE_KEY, enabled)
    }

    fun setShowIntro(enabled: Boolean) {
        _showIntro.value = enabled
        CinemaPrefs.putBoolean(INTRO_KEY, enabled)
    }

    fun setRememberPickedLanguage(enabled: Boolean) {
        _rememberPickedLanguage.value = enabled
        CinemaPrefs.putBoolean(REMEMBER_AUDIO_LANG_KEY, enabled)
    }

    fun setPreferredAudioLanguage(code: String) {
        _preferredAudioLanguage.value = code
        CinemaPrefs.putString(AUDIO_LANG_KEY, code)
    }
}
