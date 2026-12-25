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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
                                }, enabled = !isSyncingPlaylists && !playlist.sourceUrl.isNullOrBlank()) { Text("Refresh") }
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.nuvio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * Live TV is rendered as a first-class CinemaOS destination.
 * All colours, surfaces, typography, shapes, spacing and motion derive from the
 * shared CinemaOS theme tokens; this screen owns Live TV data, not a separate design system.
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
    val tokens = MaterialTheme.nuvio

    var search by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("My playlist") }
    var playlistUrl by remember { mutableStateOf("") }
    var playlistText by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedCountry by remember { mutableStateOf<String?>(null) }
    var selectedLanguage by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableStateOf<String?>(null) }
    var expandedFilter by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var showImporter by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val visibleChannels = remember(
        channels, search, selectedCategory, selectedCountry, selectedLanguage,
        selectedQuality, favoritesOnly, favorites,
    ) {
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
    val countries = remember(channels) {
        listOf("All") + channels.mapNotNull { it.country }.distinct().sorted()
    }
    val languages = remember(channels) {
        listOf("All") + channels.map { it.language }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val qualities = remember(channels) {
        listOf("All") + channels.map { it.quality }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val recentChannels = remember(channels, historyIds) {
        historyIds.mapNotNull { id -> channels.firstOrNull { it.id == id } }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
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
                .padding(horizontal = horizontalPadding, vertical = tokens.spacing.screenTop),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.listGap),
        ) {
            // Shared CinemaOS page chrome: compact brand eyebrow, strong title, quiet metadata.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "CINEMAOS  /  LIVE",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.colors.textMuted,
                    )
                    Text(
                        "Live television",
                        style = MaterialTheme.typography.headlineLarge,
                        color = tokens.colors.textPrimary,
                    )
                    Text(
                        "${channels.size} channels  ·  ${playlists.size} playlists",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.colors.textSecondary,
                    )
                }
                TextButton(onClick = onBack) {
                    Text("CINEMA", color = tokens.colors.textPrimary)
                }
            }

            // CinemaOS hero surface; this is a content panel, not a competing page shell.
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = tokens.shapes.card,
                color = tokens.colors.surfaceCard,
                border = BorderStroke(tokens.borders.hairline, tokens.colors.borderSubtle),
            ) {
                Row(
                    modifier = Modifier.padding(tokens.spacing.cardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s24),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
                    ) {
                        Text(
                            "THE LIVE SIGNAL",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.colors.textMuted,
                        )
                        Text(
                            "Your channels.\nOne CinemaOS.",
                            style = MaterialTheme.typography.headlineLarge,
                            color = tokens.colors.textPrimary,
                        )
                        Text(
                            "Browse live channels, return to recent viewing, or bring in your own M3U playlist.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.colors.textSecondary,
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                    ) {
                        Text(
                            "${visibleChannels.size}",
                            style = MaterialTheme.typography.displaySmall,
                            color = tokens.colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text("AVAILABLE", style = MaterialTheme.typography.labelSmall, color = tokens.colors.textMuted)
                        Button(onClick = { showImporter = !showImporter }) {
                            Text(if (showImporter) "Close import" else "Add playlist")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = tokens.shapes.compactCard,
                label = { Text("Search channels, networks and countries") },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !favoritesOnly,
                    onClick = { favoritesOnly = false },
                    label = { Text("All channels") },
                )
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = !favoritesOnly },
                    label = { Text("Favourites") },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${visibleChannels.size} RESULTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.colors.textMuted,
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s4),
            ) {
                LiveTvFilterMenu("Category", selectedCategory ?: "All", listOf("All") + categories.map { it.name },
                    expandedFilter == "category", { expandedFilter = if (expandedFilter == "category") null else "category" }) {
                    selectedCategory = it.takeUnless { value -> value == "All" }; expandedFilter = null
                }
                LiveTvFilterMenu("Country", selectedCountry ?: "All", countries,
                    expandedFilter == "country", { expandedFilter = if (expandedFilter == "country") null else "country" }) {
                    selectedCountry = it.takeUnless { value -> value == "All" }; expandedFilter = null
                }
                LiveTvFilterMenu("Language", selectedLanguage ?: "All", languages,
                    expandedFilter == "language", { expandedFilter = if (expandedFilter == "language") null else "language" }) {
                    selectedLanguage = it.takeUnless { value -> value == "All" }; expandedFilter = null
                }
                LiveTvFilterMenu("Quality", selectedQuality ?: "All", qualities,
                    expandedFilter == "quality", { expandedFilter = if (expandedFilter == "quality") null else "quality" }) {
                    selectedQuality = it.takeUnless { value -> value == "All" }; expandedFilter = null
                }
            }

            if (showImporter) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = tokens.shapes.card,
                    color = tokens.colors.surface,
                    border = BorderStroke(tokens.borders.hairline, tokens.colors.borderDefault),
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.spacing.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
                    ) {
                        Text("Add a playlist", style = MaterialTheme.typography.titleLarge, color = tokens.colors.textPrimary)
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
                                    importMessage = if (imported) "Playlist imported." else "Could not load a valid M3U playlist from that URL."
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
                            minLines = 3,
                            label = { Text("Or paste M3U / M3U8 content") },
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    isImporting = true
                                    val imported = withContext(Dispatchers.Default) {
                                        LiveTvRepository.importPlaylist(playlistText, playlistName)
                                    }
                                    importMessage = if (imported) "Playlist imported." else "No supported streams found. Check the M3U content."
                                    isImporting = false
                                    if (imported) {
                                        playlistText = ""
                                        showImporter = false
                                    }
                                val imported = LiveTvRepository.importPlaylist(playlistText, playlistName)
                                importMessage = if (imported) "Playlist imported." else "No supported streams found. Check the M3U content."
                                if (imported) {
                                    playlistText = ""
                                    showImporter = false
                                }
                            },
                            enabled = playlistText.isNotBlank(),
                        ) { Text("Import playlist") }
                        importMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.colors.textSecondary)
                        }
                    }
                }
            }

            if (recentChannels.isNotEmpty() && !favoritesOnly) {
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8)) {
                    Text("CONTINUE WATCHING", style = MaterialTheme.typography.labelMedium, color = tokens.colors.textMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8)) {
                        recentChannels.take(4).forEach { channel ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    LiveTvRepository.recordPlayback(channel.id)
                                    onPlay(channel)
                                },
                                label = { Text(channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }

            if (playlists.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6)) {
                    Text("YOUR PLAYLISTS", style = MaterialTheme.typography.labelMedium, color = tokens.colors.textMuted)
                    playlists.take(3).forEach { playlist ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${playlist.name}  ·  ${playlist.channelCount} channels",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.colors.textSecondary,
                            )
                            TextButton(onClick = { LiveTvRepository.removePlaylist(playlist.id) }) {
                                Text("Remove", color = tokens.colors.textMuted)
                            }
                        }
                    }
                }
            }

            if (visibleChannels.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = tokens.shapes.card,
                    color = tokens.colors.surfaceCard,
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.spacing.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                    ) {
                        Text(
                            if (channels.isEmpty()) "No channels yet" else "No matching channels",
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.colors.textPrimary,
                        )
                        Text(
                            if (channels.isEmpty()) "Add a playlist to bring your live channels into CinemaOS."
                            else "Try another search or clear one of the active filters.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.colors.textSecondary,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("CHANNEL GUIDE", style = MaterialTheme.typography.labelMedium, color = tokens.colors.textMuted)
                    Text("${visibleChannels.size} channels", style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted)
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                ) {
                    items(visibleChannels, key = { it.id }) { channel ->
                        Card(
                            onClick = {
                                LiveTvRepository.recordPlayback(channel.id)
                                onPlay(channel)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = tokens.shapes.compactCard,
                            colors = CardDefaults.cardColors(containerColor = tokens.colors.surfaceCard),
                            border = BorderStroke(tokens.borders.hairline, tokens.colors.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(tokens.spacing.cardPaddingCompact),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s12),
                            ) {
                                if (!channel.logoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = channel.logoUrl,
                                        contentDescription = "${channel.name} logo",
                                        modifier = Modifier.size(52.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Surface(
                                        modifier = Modifier.size(52.dp),
                                        shape = CircleShape,
                                        color = tokens.colors.surfaceElevated,
                                        border = BorderStroke(tokens.borders.hairline, tokens.colors.borderDefault),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                channel.name.take(1).uppercase(),
                                                style = MaterialTheme.typography.titleLarge,
                                                color = tokens.colors.textPrimary,
                                            )
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        channel.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOf(channel.group, channel.country, channel.language, channel.quality)
                                            .filterNotNull().filter { it.isNotBlank() }.joinToString("  ·  "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.colors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        when {
                                            channel.isOffline -> "OFFLINE"
                                            channel.isVerifiedLive -> "VERIFIED LIVE"
                                            else -> "LIVE CHANNEL"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (channel.isOffline) tokens.colors.danger else tokens.colors.success,
                                    )
                                }
                                TextButton(onClick = { LiveTvRepository.toggleFavorite(channel.id) }) {
                                    Text(
                                        if (channel.id in favorites) "★" else "☆",
                                        color = if (channel.id in favorites) tokens.colors.accent else tokens.colors.textMuted,
                                    )
                                }
                                TextButton(onClick = {
                                    LiveTvRepository.recordPlayback(channel.id)
                                    onPlay(channel)
                                }) {
                                    Text("WATCH", color = tokens.colors.textPrimary)
                                }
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
    val tokens = MaterialTheme.nuvio
    Box {
        FilterChip(
            selected = value != "All",
            onClick = onExpand,
            label = { Text("$label  ·  $value", maxLines = 1) },
        )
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
