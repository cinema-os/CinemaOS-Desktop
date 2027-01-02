package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioSurfaceCard
import com.nuvio.app.features.streams.StreamingMode
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.streaming_mode_off_text
import nuvio.composeapp.generated.resources.streaming_mode_off_title
import nuvio.composeapp.generated.resources.streaming_mode_on_text
import nuvio.composeapp.generated.resources.streaming_mode_on_title
import org.jetbrains.compose.resources.stringResource

/** Says which sources are in use on the Addons and Plugins pages, and switches between them. */
@Composable
internal fun StreamingModeCard(modifier: Modifier = Modifier) {
    if (!StreamingMode.isAvailable) return
    val isOn by CinemaSettingsRepository.streamingMode.collectAsStateWithLifecycle()
    NuvioSurfaceCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (isOn) Res.string.streaming_mode_on_title else Res.string.streaming_mode_off_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(if (isOn) Res.string.streaming_mode_on_text else Res.string.streaming_mode_off_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(checked = isOn, onCheckedChange = CinemaSettingsRepository::setStreamingMode)
        }
    }
}
