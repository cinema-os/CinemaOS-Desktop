package com.nuvio.app.features.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import kotlinx.coroutines.CancellationException
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.playlists_add_m3u
import nuvio.composeapp.generated.resources.playlists_add_xtream
import nuvio.composeapp.generated.resources.playlists_all_groups
import nuvio.composeapp.generated.resources.playlists_cancel
import nuvio.composeapp.generated.resources.playlists_empty_body
import nuvio.composeapp.generated.resources.playlists_empty_title
import nuvio.composeapp.generated.resources.playlists_field_name
import nuvio.composeapp.generated.resources.playlists_field_password
import nuvio.composeapp.generated.resources.playlists_field_server
import nuvio.composeapp.generated.resources.playlists_field_url
import nuvio.composeapp.generated.resources.playlists_field_username
import nuvio.composeapp.generated.resources.playlists_load_failed
import nuvio.composeapp.generated.resources.playlists_no_channels
import nuvio.composeapp.generated.resources.playlists_now
import nuvio.composeapp.generated.resources.playlists_remove
import nuvio.composeapp.generated.resources.playlists_save
import nuvio.composeapp.generated.resources.sports_retry
import org.jetbrains.compose.resources.stringResource

/** Everything the "My playlists" view of the Live TV tab keeps while it is open. */
@Stable
internal class UserPlaylistsState {
    var selectedId by mutableStateOf<String?>(null)
    var selectedGroup by mutableStateOf<String?>(null)
    var channels by mutableStateOf<List<UserIptvChannel>>(emptyList())
    var isLoading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var reloadToken by mutableStateOf(0)
    var addDialog by mutableStateOf<UserPlaylist.Kind?>(null)
    val nowPlaying = mutableStateMapOf<String, String>()
}

@Composable
internal fun rememberUserPlaylistsState(): UserPlaylistsState = remember { UserPlaylistsState() }

/** Loads the selected playlist's channels whenever the selection changes. Call from the screen while the view shows. */
@Composable
internal fun UserPlaylistsLoader(state: UserPlaylistsState, playlists: List<UserPlaylist>, query: String) {
    val selected = playlists.firstOrNull { it.id == state.selectedId } ?: playlists.firstOrNull()
    LaunchedEffect(selected?.id) { state.selectedId = selected?.id }
    LaunchedEffect(selected, state.reloadToken) {
        state.channels = emptyList()
        state.selectedGroup = null
        if (selected == null) return@LaunchedEffect
        state.isLoading = true
        state.failed = false
        state.channels = try {
            UserPlaylistRepository.channels(selected, forceRefresh = state.reloadToken > 0)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            state.failed = true
            emptyList()
        }
        state.isLoading = false
    }
    state.addDialog?.let { kind ->
        AddPlaylistDialog(
            kind = kind,
            onDismiss = { state.addDialog = null },
            onSave = { playlist ->
                UserPlaylistRepository.add(playlist)
                state.selectedId = playlist.id
                state.addDialog = null
            },
        )
    }
}

internal fun LazyListScope.userPlaylistsContent(
    state: UserPlaylistsState,
    playlists: List<UserPlaylist>,
    query: String,
    columns: Int,
    sectionPadding: Dp,
    onPlay: (UserPlaylist, UserIptvChannel) -> Unit,
) {
    val selected = playlists.firstOrNull { it.id == state.selectedId } ?: playlists.firstOrNull()
    item(key = "playlists_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = sectionPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            playlists.forEach { playlist ->
                PlaylistChip(
                    label = playlist.name,
                    selected = playlist.id == selected?.id,
                    onClick = { state.selectedId = playlist.id },
                )
            }
            OutlinedButton(onClick = { state.addDialog = UserPlaylist.Kind.M3u }) {
                Text(stringResource(Res.string.playlists_add_m3u))
            }
            OutlinedButton(onClick = { state.addDialog = UserPlaylist.Kind.Xtream }) {
                Text(stringResource(Res.string.playlists_add_xtream))
            }
            if (selected != null && !selected.isBuiltIn) {
                IconButton(onClick = { UserPlaylistRepository.remove(selected.id) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(Res.string.playlists_remove))
                }
            }
        }
    }
    if (selected == null) {
        item(key = "playlists_empty") {
            PlaylistsMessage(
                title = stringResource(Res.string.playlists_empty_title),
                body = stringResource(Res.string.playlists_empty_body),
            )
        }
        return
    }
    when {
        state.isLoading -> item(key = "playlists_loading") {
            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                NuvioLoadingIndicator()
            }
        }
        state.failed -> item(key = "playlists_failed") {
            Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PlaylistsMessage(title = stringResource(Res.string.playlists_load_failed), body = null)
                TextButton(onClick = { state.reloadToken++ }) { Text(stringResource(Res.string.sports_retry)) }
            }
        }
        else -> {
            val groups = state.channels.mapNotNull { it.group }.distinct()
            if (groups.size > 1) {
                item(key = "playlists_groups") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = sectionPadding, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlaylistChip(
                            label = stringResource(Res.string.playlists_all_groups),
                            selected = state.selectedGroup == null,
                            onClick = { state.selectedGroup = null },
                        )
                        groups.forEach { group ->
                            PlaylistChip(label = group, selected = state.selectedGroup == group, onClick = { state.selectedGroup = group })
                        }
                    }
                }
            }
            val trimmed = query.trim()
            val visible = state.channels.filter { channel ->
                (state.selectedGroup == null || channel.group == state.selectedGroup) &&
                    (trimmed.isEmpty() || channel.name.contains(trimmed, ignoreCase = true))
            }
            if (visible.isEmpty()) {
                item(key = "playlists_no_channels") {
                    PlaylistsMessage(title = stringResource(Res.string.playlists_no_channels), body = null)
                }
            } else {
                val rows = visible.chunked(columns.coerceAtLeast(1))
                rows.forEachIndexed { index, rowChannels ->
                    item(key = "playlists_row_${selected.id}_${state.selectedGroup}_$index") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = sectionPadding, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowChannels.forEach { channel ->
                                UserChannelCard(
                                    channel = channel,
                                    playlist = selected,
                                    state = state,
                                    onClick = { onPlay(selected, channel) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - rowChannels.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserChannelCard(
    channel: UserIptvChannel,
    playlist: UserPlaylist,
    state: UserPlaylistsState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val guideKey = "${playlist.id}:${channel.id}"
    if (channel.xtreamStreamId != null) {
        LaunchedEffect(guideKey) {
            if (state.nowPlaying.containsKey(guideKey)) return@LaunchedEffect
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            val programme = runCatching { UserPlaylistRepository.guide(playlist, channel) }.getOrNull().orEmpty()
                .firstOrNull { (it.endMs ?: Long.MAX_VALUE) > now }
            state.nowPlaying[guideKey] = programme?.title.orEmpty()
        }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.logo != null) {
                NuvioAsyncImage(
                    model = channel.logo,
                    contentDescription = channel.name,
                    modifier = Modifier.fillMaxWidth(0.7f).aspectRatio(16f / 9f),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        Text(
            text = channel.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        state.nowPlaying[guideKey]?.takeIf { it.isNotBlank() }?.let { now ->
            Text(
                text = stringResource(Res.string.playlists_now, now),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlaylistsMessage(title: String, body: String?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        body?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AddPlaylistDialog(
    kind: UserPlaylist.Kind,
    onDismiss: () -> Unit,
    onSave: (UserPlaylist) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val valid = when (kind) {
        UserPlaylist.Kind.M3u -> url.trim().let { it.startsWith("http://", true) || it.startsWith("https://", true) }
        UserPlaylist.Kind.Xtream -> server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (kind == UserPlaylist.Kind.M3u) Res.string.playlists_add_m3u else Res.string.playlists_add_xtream))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.playlists_field_name)) },
                    singleLine = true,
                )
                if (kind == UserPlaylist.Kind.M3u) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(Res.string.playlists_field_url)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                } else {
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text(stringResource(Res.string.playlists_field_server)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(Res.string.playlists_field_username)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(Res.string.playlists_field_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    val fallbackName = when (kind) {
                        UserPlaylist.Kind.M3u -> url.trim().substringAfter("://").substringBefore('/')
                        UserPlaylist.Kind.Xtream -> username.trim()
                    }
                    onSave(
                        UserPlaylist(
                            id = "playlist_$now",
                            name = name.trim().ifEmpty { fallbackName },
                            kind = kind,
                            url = url.trim(),
                            server = server.trim(),
                            username = username.trim(),
                            password = password,
                        ),
                    )
                },
            ) { Text(stringResource(Res.string.playlists_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.playlists_cancel)) } },
    )
}
