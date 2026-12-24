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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Native Live TV catalogue surface.
 *
 * The host app supplies playback navigation through onPlayChannel so this
 * feature does not create a second player stack or bypass Cinema's player.
 * Playlist input is deliberately parsed locally; network playlist fetching,
 * persistence and player-route wiring remain host integration responsibilities.
 */
@Composable
internal fun LiveTvScreen(
    modifier: Modifier = Modifier,
    onPlayChannel: (LiveTvChannel) -> Unit,
) {
    var playlistText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val channels = remember { mutableStateListOf<LiveTvChannel>() }
    val favorites = remember { mutableStateListOf<String>() }

    val categories = remember(channels.size) {
        listOf("All") + channels.map { it.group }.distinct().sorted()
    }
    val filtered = remember(channels.toList(), searchQuery, selectedCategory) {
        channels.filter { channel ->
            (selectedCategory == "All" || channel.group == selectedCategory) &&
                (searchQuery.isBlank() ||
                    channel.name.contains(searchQuery, ignoreCase = true) ||
                    channel.group.contains(searchQuery, ignoreCase = true) ||
                    channel.country.orEmpty().contains(searchQuery, ignoreCase = true))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("LIVE TV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${channels.size} channels · Native catalogue",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = playlistText,
            onValueChange = { playlistText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Paste M3U / M3U8 playlist content") },
            minLines = 2,
            maxLines = 4,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val parsed = M3uPlaylistParser.parse(playlistText)
                    channels.clear()
                    channels.addAll(parsed.distinctBy { it.id })
                    selectedCategory = "All"
                },
                enabled = playlistText.contains("#EXTINF", ignoreCase = true),
            ) { Text("Import playlist") }
            Button(
                onClick = {
                    channels.clear()
                    favorites.clear()
                    playlistText = ""
                    searchQuery = ""
                    selectedCategory = "All"
                },
                enabled = channels.isNotEmpty() || playlistText.isNotBlank(),
            ) { Text("Clear") }
        }

        if (channels.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search channels, groups or countries") },
                singleLine = true,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories, key = { it }) { category ->
                    Button(
                        onClick = { selectedCategory = category },
                        enabled = selectedCategory != category,
                    ) { Text(category, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }

        if (channels.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Your live channel catalogue starts here", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Paste an M3U playlist to load its channel names, groups, logos and stream addresses. " +
                            "No stream is contacted during import.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    channel.name,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOfNotNull(channel.group, channel.country, channel.quality).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                if (channel.id in favorites) favorites.remove(channel.id) else favorites.add(channel.id)
                            }) { Text(if (channel.id in favorites) "★" else "☆") }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { onPlayChannel(channel) }) { Text("Play") }
                        }
                    }
                }
            }
        }
    }
}
