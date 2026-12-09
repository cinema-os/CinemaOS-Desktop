package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.RegisterControllerHandler
import com.nuvio.app.core.ui.ComposePopupFocus
import com.nuvio.app.core.ui.DialogOption
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.nuvioFocusBorder
import com.nuvio.app.features.player.DesktopStreamingCacheSettings
import com.nuvio.app.features.player.PlayerSettingsRepository
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private enum class CacheChoice(
    val title: StringResource,
    val values: IntProgression,
    val unit: StringResource,
    val read: (DesktopStreamingCacheSettings) -> Int,
    val change: (DesktopStreamingCacheSettings, Int) -> DesktopStreamingCacheSettings,
) {
    ReadAhead(Res.string.settings_cache_read_ahead, 10..120, Res.string.settings_cache_seconds,
        { it.readAheadSeconds }, { s, v -> s.copy(readAheadSeconds = v) }),
    MaxBuffer(Res.string.settings_cache_max_buffer, 50..1_000, Res.string.settings_cache_megabytes,
        { it.maxBufferMb }, { s, v -> s.copy(maxBufferMb = v) }),
    BackBuffer(Res.string.settings_cache_back_buffer, 0..500, Res.string.settings_cache_megabytes,
        { it.backBufferMb }, { s, v -> s.copy(backBufferMb = v) }),
    StallWait(Res.string.settings_cache_stall_wait, 1..20, Res.string.settings_cache_seconds,
        { it.stallWaitHalfSeconds }, { s, v -> s.copy(stallWaitHalfSeconds = v) }),
    ProbeSize(Res.string.settings_cache_probe_size, 1..5, Res.string.settings_cache_megabytes,
        { it.probeSizeMb }, { s, v -> s.copy(probeSizeMb = v) }),
    NetworkTimeout(Res.string.settings_cache_network_timeout, 5..60, Res.string.settings_cache_seconds,
        { it.networkTimeoutSeconds }, { s, v -> s.copy(networkTimeoutSeconds = v) });

    @Composable
    fun valueLabel(value: Int): String = stringResource(
        unit,
        if (this == StallWait && value % 2 == 1) "${value / 2}.5"
        else (if (this == StallWait) value / 2 else value).toString(),
    )
}

@Composable
internal fun DesktopStreamingCachePage(isTablet: Boolean, settings: DesktopStreamingCacheSettings) {
    var selectedChoice by remember { mutableStateOf<CacheChoice?>(null) }
    SettingsGroup(isTablet = isTablet) {
        CacheChoice.entries.forEachIndexed { index, choice ->
            if (index > 0) SettingsGroupDivider(isTablet = isTablet)
            SettingsNavigationRow(
                title = stringResource(choice.title),
                description = choice.valueLabel(choice.read(settings)),
                isTablet = isTablet,
                onClick = { selectedChoice = choice },
            )
        }
        SettingsGroupDivider(isTablet = isTablet)
        SettingsSwitchRow(
            title = stringResource(Res.string.settings_cache_pause_at_start),
            checked = settings.pauseAtStart,
            isTablet = isTablet,
            onCheckedChange = { enabled ->
                PlayerSettingsRepository.updateDesktopPlaybackPreferences {
                    it.copy(streamingCache = it.streamingCache.copy(pauseAtStart = enabled))
                }
            },
        )
        SettingsGroupDivider(isTablet = isTablet)
        SettingsNavigationRow(
            title = stringResource(Res.string.settings_cache_reset),
            description = null,
            isTablet = isTablet,
            onClick = {
                PlayerSettingsRepository.updateDesktopPlaybackPreferences {
                    it.copy(streamingCache = DesktopStreamingCacheSettings())
                }
            },
        )
    }
    selectedChoice?.let { choice ->
        val value = choice.read(settings)
        val dismiss = { selectedChoice = null }
        DialogSurface(onDismissRequest = dismiss, title = stringResource(choice.title)) {
            val focusManager = LocalFocusManager.current
            DisposableEffect(focusManager) {
                val previous = ControllerFocusEngine.deferNavigationToCompose
                ControllerFocusEngine.deferNavigationToCompose = true
                ComposePopupFocus.push(focusManager)
                onDispose {
                    ComposePopupFocus.pop(focusManager)
                    ControllerFocusEngine.deferNavigationToCompose = previous
                }
            }
            PlatformBackHandler(enabled = true, onBack = dismiss)
            RegisterControllerHandler(key = "streaming_cache_choice", onBack = { dismiss(); true })
            val options = remember(choice) {
                if (choice == CacheChoice.ProbeSize) listOf(1, 2, 5) else choice.values.toList()
            }
            val currentItem = remember { FocusRequester() }
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = options.indexOf(value).coerceAtLeast(0))
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp), state = listState) {
                items(options, key = { it }) { option ->
                    DialogOption(
                        text = choice.valueLabel(option),
                        selected = option == value,
                        modifier = Modifier.nuvioFocusBorder(RoundedCornerShape(12.dp))
                            .then(if (option == value) Modifier.focusRequester(currentItem) else Modifier),
                        onClick = {
                            PlayerSettingsRepository.updateDesktopPlaybackPreferences {
                                it.copy(streamingCache = choice.change(it.streamingCache, option))
                            }
                            dismiss()
                        },
                    )
                }
            }
            LaunchedEffect(choice) {
                withFrameNanos { }
                currentItem.requestFocus()
            }
        }
    }
}
