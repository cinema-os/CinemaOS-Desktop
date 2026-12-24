package com.nuvio.app.features.livetv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Native Live TV catalogue. The playlist text importer is intentionally local-first;
 * imported streams are persisted in the CinemaOS profile store and played by the native player.
 */
@Composable
fun LiveTvScreen(
    onBack: () -> Unit,
    onPlay: (LiveTvChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { LiveTvRepository.ensureLoaded() }

    val channels by LiveTvRepository.channels.collectAsState()
    val playlists by LiveTvRepository.playlists.collectAsState()
    val favorites by LiveTvRepository.favoriteIds.collectAsState()

    var search by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("My playlist") }
    var playlistUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var playlistText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showImporter by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }

    val visibleChannels = remember(channels, search, selectedCategory, favoritesOnly, favorites) {
        LiveTvRepository.filterChannels(
            query = search,
            category = selectedCategory,
            favoritesOnly = favoritesOnly,
        )
    }
    val categories = remember(channels) { LiveTvRepository.categories() }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("iPMAN LIVE", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${channels.size} channels · ${playlists.size} playlists",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onBack) { Text("CINEMA") }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search channels, groups and countries") },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                favoritesOnly = !favoritesOnly
                selectedCategory = null
            }) {
                Text(if (favoritesOnly) "All channels" else "Favorites")
            }
            TextButton(onClick = { showImporter = !showImporter }) {
                Text(if (showImporter) "Close importer" else "Import M3U")
            }
        }

        if (showImporter) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Import a playlist", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Playlist name") },
                    )
                    OutlinedTextField(
                        value = playlistUrl,
                        onValueChange = { playlistUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Playlist URL (HTTP or HTTPS)") },
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                isImporting = true
                                val imported = LiveTvRepository.importPlaylistFromUrl(playlistUrl, playlistName)
                                importMessage = if (imported) "Remote playlist imported." else "Could not load a valid M3U playlist from that URL."
                                isImporting = false
                                if (imported) {
                                    playlistUrl = ""
                                    showImporter = false
                                }
                            }
                        },
                        enabled = playlistUrl.isNotBlank() && !isImporting,
                    ) { Text(if (isImporting) "Loading playlist…" else "Import from URL") }
                    OutlinedTextField(
                        value = playlistText,
                        onValueChange = { playlistText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        label = { Text("Or paste M3U / M3U8 content") },
                    )
                    Button(
                        onClick = {
                            val imported = LiveTvRepository.importPlaylist(playlistText, playlistName)
                            importMessage = if (imported) "Playlist imported." else "No supported streams found. Check the M3U content."
                            if (imported) {
                                playlistText = ""
                                showImporter = false
                            }
                        },
                        enabled = playlistText.isNotBlank(),
                    ) { Text("Import playlist") }
                    importMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        if (categories.isNotEmpty() && !favoritesOnly) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { selectedCategory = null }) { Text("All") }
                categories.take(5).forEach { category ->
                    TextButton(onClick = {
                        selectedCategory = if (selectedCategory == category.name) null else category.name
                    }) {
                        Text(
                            if (selectedCategory == category.name) "${category.name} · ${category.count}" else category.name
                        )
                    }
                }
            }
        }

        if (playlists.isNotEmpty()) {
            Text("PLAYLISTS", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            playlists.take(3).forEach { playlist ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("${playlist.name} · ${playlist.channelCount}", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { LiveTvRepository.removePlaylist(playlist.id) }) { Text("Remove") }
                }
            }
        }

        if (visibleChannels.isEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                if (channels.isEmpty()) "Import an M3U playlist to add your channels." else "No channels match these filters.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visibleChannels, key = { it.id }) { channel ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(channel.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOf(channel.group, channel.country, channel.language, channel.quality)
                                        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { LiveTvRepository.toggleFavorite(channel.id) }) {
                                Text(if (channel.id in favorites) "★" else "☆")
                            }
                            Button(onClick = {
                                LiveTvRepository.recordPlayback(channel.id)
                                onPlay(channel)
                            }) { Text("Watch") }
                        }
                    }
                }
            }
        }
    }
}
