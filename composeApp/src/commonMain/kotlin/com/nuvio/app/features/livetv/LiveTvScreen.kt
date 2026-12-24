package com.nuvio.app.features.livetv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
    LaunchedEffect(Unit) {
        LiveTvRepository.ensureLoaded()
        LiveTvRepository.syncChannelSnapshot()
    }

    val channels by LiveTvRepository.channels.collectAsState()
    val playlists by LiveTvRepository.playlists.collectAsState()
    val favorites by LiveTvRepository.favoriteIds.collectAsState()
    val historyIds by LiveTvRepository.watchHistory.collectAsState()

    var search by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("My playlist") }
    var playlistUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var playlistText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedCountry by remember { mutableStateOf<String?>(null) }
    var selectedLanguage by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableStateOf<String?>(null) }
    var expandedFilter by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showImporter by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }

    val visibleChannels = remember(channels, search, selectedCategory, selectedCountry, selectedLanguage, selectedQuality, favoritesOnly, favorites) {
        LiveTvRepository.filterChannels(
            query = search,
            category = selectedCategory,
            country = selectedCountry,
            language = selectedLanguage,
            quality = selectedQuality,
            favoritesOnly = favoritesOnly,
        )
    }
    val categories = remember(channels) { LiveTvRepository.categories() }
    val countries = remember(channels) { listOf("All") + channels.mapNotNull { it.country }.distinct().sorted() }
    val languages = remember(channels) { listOf("All") + channels.map { it.language }.filter { it.isNotBlank() }.distinct().sorted() }
    val qualities = remember(channels) { listOf("All") + channels.map { it.quality }.filter { it.isNotBlank() }.distinct().sorted() }
    val recentChannels = remember(channels, historyIds) { historyIds.mapNotNull { id -> channels.firstOrNull { it.id == id } } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Keep the content canvas bounded on ultrawide displays while scaling
        // gutters with the available viewport on phones, tablets and televisions.
        val horizontalPadding = when {
            maxWidth >= 1600.dp -> 56.dp
            maxWidth >= 1200.dp -> 44.dp
            maxWidth >= 840.dp -> 32.dp
            maxWidth >= 600.dp -> 24.dp
            else -> 16.dp
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1440.dp)
                .fillMaxHeight()
                .align(Alignment.TopCenter)
                .padding(horizontal = horizontalPadding, vertical = 20.dp),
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

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            LiveTvFilterMenu(
                label = "Country",
                value = selectedCountry ?: "All",
                options = countries,
                expanded = expandedFilter == "country",
                onExpand = { expandedFilter = if (expandedFilter == "country") null else "country" },
                onSelect = { selectedCountry = it.takeUnless { value -> value == "All" }; expandedFilter = null },
            )
            LiveTvFilterMenu(
                label = "Language",
                value = selectedLanguage ?: "All",
                options = languages,
                expanded = expandedFilter == "language",
                onExpand = { expandedFilter = if (expandedFilter == "language") null else "language" },
                onSelect = { selectedLanguage = it.takeUnless { value -> value == "All" }; expandedFilter = null },
            )
            LiveTvFilterMenu(
                label = "Quality",
                value = selectedQuality ?: "All",
                options = qualities,
                expanded = expandedFilter == "quality",
                onExpand = { expandedFilter = if (expandedFilter == "quality") null else "quality" },
                onSelect = { selectedQuality = it.takeUnless { value -> value == "All" }; expandedFilter = null },
            )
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
            LiveTvFilterMenu(
                label = "Category",
                value = selectedCategory ?: "All",
                options = listOf("All") + categories.map { it.name },
                expanded = expandedFilter == "category",
                onExpand = { expandedFilter = if (expandedFilter == "category") null else "category" },
                onSelect = { selectedCategory = it.takeUnless { value -> value == "All" }; expandedFilter = null },
            )
        }

        if (recentChannels.isNotEmpty() && !favoritesOnly) {
            Text("RECENTLY WATCHED", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                recentChannels.take(4).forEach { channel ->
                    TextButton(onClick = {
                        LiveTvRepository.recordPlayback(channel.id)
                        onPlay(channel)
                    }) { Text(channel.name) }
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
                                    listOf(
                                        if (channel.isOffline) "OFFLINE" else if (channel.isVerifiedLive) "LIVE" else null,
                                        channel.group,
                                        channel.country,
                                        channel.language,
                                        channel.quality,
                                    ).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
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
}


@Composable
private fun LiveTvFilterMenu(
    label: String,
    value: String,
    options: List<String>,
    expanded: Boolean,
    onExpand: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Box {
        TextButton(onClick = onExpand) { Text("$label: $value") }
        DropdownMenu(expanded = expanded, onDismissRequest = onExpand) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}
