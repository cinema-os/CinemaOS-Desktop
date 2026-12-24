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
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Native Live TV catalogue. The catalogue and user playlists share the Cinema player;
 * custom playlist URLs and favourites are kept in profile-scoped local storage.
 */
@Composable
internal fun LiveTvScreen(
    modifier: Modifier = Modifier,
    onPlayChannel: (LiveTvChannel) -> Unit,
) {
    val repository = LiveTvRepository
    val channels by repository.channels.collectAsState()
    val playlists by repository.playlists.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val history by repository.history.collectAsState()
    val loadingCatalogue by repository.isLoadingCatalogue.collectAsState()
    val syncingPlaylists by repository.isSyncingPlaylists.collectAsState()
    val catalogueError by repository.catalogueError.collectAsState()
    val scope = rememberCoroutineScope()

    var playlistText by rememberSaveable { mutableStateOf("") }
    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var playlistName by rememberSaveable { mutableStateOf("My Playlist") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var historyOnly by rememberSaveable { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        repository.ensureLoaded()
        if (channels.isEmpty()) repository.loadDefaultCatalogue()
    }

    val categories = remember(channels) {
        listOf("All") + channels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(channels, searchQuery, selectedCategory, selectedPlaylistId, favoritesOnly, favorites) {
        channels.filter { channel ->
            (selectedCategory == "All" || channel.group == selectedCategory) &&
                (selectedPlaylistId == null || channel.playlistId == selectedPlaylistId) &&
                (!favoritesOnly || channel.id in favorites) &&
                (searchQuery.isBlank() ||
                    channel.name.contains(searchQuery, ignoreCase = true) ||
                    channel.group.contains(searchQuery, ignoreCase = true) ||
                    channel.country.orEmpty().contains(searchQuery, ignoreCase = true) ||
                    channel.language.contains(searchQuery, ignoreCase = true))
        }
    }
    val displayedChannels = if (historyOnly) {
        history.filter { channel ->
            searchQuery.isBlank() || channel.name.contains(searchQuery, ignoreCase = true)
        }
    } else {
        filtered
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
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("LIVE TV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "\${channels.size} channels · \${playlists.size} custom playlists",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loadingCatalogue || syncingPlaylists) {
                CircularProgressIndicator()
            }
        }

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
            label = { Text("Playlist URL (M3U / M3U8)") },
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        statusMessage = null
                        runCatching { repository.loadPlaylistUrl(playlistUrl, playlistName) }
                            .onSuccess { count ->
                                statusMessage = if (count > 0) "Loaded $count channels." else "No channels were loaded."
                                playlistUrl = ""
                            }
                            .onFailure { statusMessage = it.message ?: "Playlist could not be loaded." }
                    }
                },
                enabled = playlistUrl.isNotBlank() && !syncingPlaylists,
            ) { Text("Load URL") }
            Button(
                onClick = {
                    val count = repository.importPlaylistContent(playlistText, playlistName)
                    statusMessage = if (count > 0) "Imported $count channels." else "No supported channels found."
                    if (count > 0) playlistText = ""
                },
                enabled = playlistText.contains("#EXTINF", ignoreCase = true),
            ) { Text("Import text") }
            Button(
                onClick = {
                    scope.launch {
                        repository.loadDefaultCatalogue(force = true)
                        val count = repository.refreshAllPlaylists()
                        statusMessage = "Catalogue refreshed; $count custom playlist channels refreshed."
                    }
                },
                enabled = !loadingCatalogue && !syncingPlaylists,
            ) { Text("Refresh") }
        }
        OutlinedTextField(
            value = playlistText,
            onValueChange = { playlistText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Or paste M3U playlist content") },
            minLines = 2,
            maxLines = 3,
        )

        if (catalogueError != null) {
            Text(
                catalogueError ?: "",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (statusMessage != null) {
            Text(statusMessage ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search channels, groups, countries or languages") },
            singleLine = true,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(onClick = {
                    selectedPlaylistId = null
                    selectedCategory = "All"
                    favoritesOnly = false
                    historyOnly = false
                }, enabled = selectedPlaylistId != null || selectedCategory != "All" || favoritesOnly || historyOnly) {
                    Text("All channels")
                }
            }
            items(playlists, key = { it.id }) { playlist ->
                Button(
                    onClick = {
                        selectedPlaylistId = playlist.id
                        selectedCategory = "All"
                        favoritesOnly = false
                        historyOnly = false
                    },
                    enabled = selectedPlaylistId != playlist.id || historyOnly || favoritesOnly,
                ) {
                    Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    favoritesOnly = !favoritesOnly
                    historyOnly = false
                    selectedPlaylistId = null
                },
                enabled = !favoritesOnly,
            ) { Text("Favorites \${favorites.size}") }
            Button(
                onClick = {
                    historyOnly = !historyOnly
                    favoritesOnly = false
                    selectedPlaylistId = null
                },
                enabled = !historyOnly,
            ) { Text("Recently played") }
            Button(
                onClick = { repository.clearHistory(); historyOnly = false },
                enabled = history.isNotEmpty(),
            ) { Text("Clear history") }
            Button(
                onClick = {
                    repository.clearCustomPlaylists()
                    selectedPlaylistId = null
                    favoritesOnly = false
                    historyOnly = false
                },
                enabled = playlists.isNotEmpty(),
            ) { Text("Clear playlists") }
        }

        if (channels.isEmpty() && !loadingCatalogue) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No channel catalogue is available yet", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Connect to the internet to load the iPMAN channel catalogue, or add your own M3U playlist.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (displayedChannels.isEmpty()) {
            Text(
                if (historyOnly) "No recently played channels." else "No channels match this filter.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                if (historyOnly) "\${displayedChannels.size} recently played" else "\${displayedChannels.size} channels",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(displayedChannels, key = { it.id }) { channel ->
                    Card(
                        modifier = Modifier.fillMaxWidth().focusable(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    channel.name,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOfNotNull(channel.group, channel.country, channel.language, channel.quality)
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.padding(horizontal = 3.dp))
                            Button(onClick = { repository.toggleFavorite(channel.id) }) {
                                Text(if (channel.id in favorites) "★" else "☆")
                            }
                            Button(onClick = {
                                repository.recordPlayed(channel)
                                onPlayChannel(channel)
                            }) { Text("Play") }
                        }
                    }
                }
            }
        }
    }
}
