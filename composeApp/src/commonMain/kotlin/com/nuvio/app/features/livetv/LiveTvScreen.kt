package com.nuvio.app.features.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Native Live TV catalogue. Catalogue, playlists, favourites and history are
 * profile-scoped by LiveTvRepository; playback is delegated to the host app.
 */
@Composable
internal fun LiveTvScreen(
    modifier: Modifier = Modifier,
    onBackToCinema: () -> Unit,
    onPlayChannel: (LiveTvChannel) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val channels by LiveTvRepository.channels.collectAsState()
    val playlists by LiveTvRepository.playlists.collectAsState()
    val favorites by LiveTvRepository.favorites.collectAsState()
    val history by LiveTvRepository.history.collectAsState()
    val isLoadingCatalogue by LiveTvRepository.isLoadingCatalogue.collectAsState()
    val isSyncingPlaylists by LiveTvRepository.isSyncingPlaylists.collectAsState()
    val catalogueError by LiveTvRepository.catalogueError.collectAsState()
    var playlistText by remember { mutableStateOf("") }
    var playlistUrl by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("My Playlist") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var showFavorites by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        LiveTvRepository.ensureLoaded()
        if (LiveTvRepository.channels.value.isEmpty()) LiveTvRepository.loadDefaultCatalogue()
    }

    val categories = remember(channels) {
        listOf("All") + channels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(channels, searchQuery, selectedCategory, showFavorites, favorites) {
        channels.filter { channel ->
            (!showFavorites || channel.id in favorites) &&
                (selectedCategory == "All" || channel.group == selectedCategory) &&
                (searchQuery.isBlank() ||
                    channel.name.contains(searchQuery, ignoreCase = true) ||
                    channel.group.contains(searchQuery, ignoreCase = true) ||
                    channel.country.orEmpty().contains(searchQuery, ignoreCase = true) ||
                    channel.language.contains(searchQuery, ignoreCase = true))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("LIVE TV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${channels.size} channels · ${playlists.size} playlists",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onBackToCinema) {
                    Text("Cinema")
                }
                Button(
                    onClick = {
                        scope.launch {
                            val loaded = LiveTvRepository.loadDefaultCatalogue(force = true)
                            statusMessage = if (loaded) "Channel catalogue refreshed." else "Catalogue refresh failed."
                        }
                    },
                    enabled = !isLoadingCatalogue,
                ) { Text(if (isLoadingCatalogue) "Loading…" else "Refresh catalogue") }
            }
        }

        if (isLoadingCatalogue) Text("Loading channel catalogue…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        catalogueError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add a playlist", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = playlistUrl,
                    onValueChange = { playlistUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("M3U / M3U8 playlist URL") },
                    singleLine = true,
                )
                Button(
                    onClick = {
                        scope.launch {
                            statusMessage = null
                            try {
                                val count = LiveTvRepository.loadPlaylistUrl(playlistUrl, playlistName)
                                statusMessage = "Imported $count channels."
                                playlistUrl = ""
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                statusMessage = error.message ?: "Playlist import failed."
                            }
                        }
                    },
                    enabled = playlistUrl.isNotBlank() && !isSyncingPlaylists,
                ) { Text(if (isSyncingPlaylists) "Importing…" else "Import playlist URL") }
                OutlinedTextField(
                    value = playlistText,
                    onValueChange = { playlistText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Or paste M3U playlist content") },
                    minLines = 2,
                    maxLines = 3,
                )
                Button(
                    onClick = {
                        val count = LiveTvRepository.importPlaylistContent(playlistText, playlistName)
                        statusMessage = if (count > 0) "Imported $count channels." else "No supported channels found."
                        if (count > 0) playlistText = ""
                    },
                    enabled = playlistText.contains("#EXTINF", ignoreCase = true),
                ) { Text("Import pasted playlist") }
            }
        }

        if (playlists.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("YOUR PLAYLISTS", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        scope.launch {
                            val count = LiveTvRepository.refreshAllPlaylists()
                            statusMessage = "Refreshed $count channels across your playlists."
                        }
                    },
                    enabled = !isSyncingPlaylists,
                ) { Text("Sync all") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(playlists, key = { it.id }) { playlist ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(playlist.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${playlist.channelCount} channels", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = {
                                    scope.launch {
                                        try {
                                            val count = LiveTvRepository.refreshPlaylist(playlist.id)
                                            statusMessage = "Updated $count channels."
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            statusMessage = error.message ?: "Playlist refresh failed."
                                        }
                                    }
                                }, enabled = !isSyncingPlaylists && !playlist.url.isNullOrBlank()) { Text("Refresh") }
                                Button(onClick = { LiveTvRepository.removePlaylist(playlist.id) }) { Text("Remove") }
                            }
                        }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RECENTLY PLAYED", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Button(onClick = { LiveTvRepository.clearHistory() }) { Text("Clear history") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, key = { it.id }) { channel ->
                    Button(onClick = { onPlayChannel(channel) }) {
                        Text(channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search channels, groups, countries or languages") },
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showFavorites = !showFavorites }) {
                Text(if (showFavorites) "Show all" else "Favorites (${favorites.size})")
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories, key = { it }) { category ->
                    Button(onClick = { selectedCategory = category }, enabled = selectedCategory != category) {
                        Text(category, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (channels.isEmpty()) {
            Text(
                "No channels are available yet. Refresh the catalogue or add an M3U playlist.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (filtered.isEmpty()) {
            Text("No channels match this filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.id }) { channel ->
                    Card(
                        modifier = Modifier.fillMaxWidth().focusable(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(channel.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(channel.group, channel.country, channel.quality).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { LiveTvRepository.toggleFavorite(channel.id) }) {
                                Text(if (channel.id in favorites) "★" else "☆")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                LiveTvRepository.recordPlayed(channel)
                                onPlayChannel(channel)
                            }) { Text("Play") }
                        }
                    }
                }
            }
        }
    }
}
