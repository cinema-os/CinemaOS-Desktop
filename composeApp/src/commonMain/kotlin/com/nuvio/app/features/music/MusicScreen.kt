package com.nuvio.app.features.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioScreenHeader
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.music_add_to_queue
import nuvio.composeapp.generated.resources.music_added_next
import nuvio.composeapp.generated.resources.music_added_to_queue
import nuvio.composeapp.generated.resources.music_charts
import nuvio.composeapp.generated.resources.music_clear_history
import nuvio.composeapp.generated.resources.music_error_generic
import nuvio.composeapp.generated.resources.music_error_load
import nuvio.composeapp.generated.resources.music_error_not_embeddable
import nuvio.composeapp.generated.resources.music_error_removed
import nuvio.composeapp.generated.resources.music_error_unsupported
import nuvio.composeapp.generated.resources.music_held_for_video
import nuvio.composeapp.generated.resources.music_history
import nuvio.composeapp.generated.resources.music_home_failed
import nuvio.composeapp.generated.resources.music_in_screen_note
import nuvio.composeapp.generated.resources.music_kind_album
import nuvio.composeapp.generated.resources.music_kind_artist
import nuvio.composeapp.generated.resources.music_kind_playlist
import nuvio.composeapp.generated.resources.music_kind_video
import nuvio.composeapp.generated.resources.music_library_empty
import nuvio.composeapp.generated.resources.music_like
import nuvio.composeapp.generated.resources.music_liked_songs
import nuvio.composeapp.generated.resources.music_lyrics
import nuvio.composeapp.generated.resources.music_lyrics_none
import nuvio.composeapp.generated.resources.music_moods
import nuvio.composeapp.generated.resources.music_new_releases
import nuvio.composeapp.generated.resources.music_next
import nuvio.composeapp.generated.resources.music_no_results
import nuvio.composeapp.generated.resources.music_own_window_note
import nuvio.composeapp.generated.resources.music_paste_play
import nuvio.composeapp.generated.resources.music_pause
import nuvio.composeapp.generated.resources.music_play
import nuvio.composeapp.generated.resources.music_play_all
import nuvio.composeapp.generated.resources.music_play_next
import nuvio.composeapp.generated.resources.music_previous
import nuvio.composeapp.generated.resources.music_recently_played
import nuvio.composeapp.generated.resources.music_repeat
import nuvio.composeapp.generated.resources.music_retry
import nuvio.composeapp.generated.resources.music_search_failed
import nuvio.composeapp.generated.resources.music_search_hint
import nuvio.composeapp.generated.resources.music_shuffle
import nuvio.composeapp.generated.resources.music_search_all
import nuvio.composeapp.generated.resources.music_search_videos
import nuvio.composeapp.generated.resources.music_search_albums
import nuvio.composeapp.generated.resources.music_search_artists
import nuvio.composeapp.generated.resources.music_search_playlists
import nuvio.composeapp.generated.resources.music_songs
import nuvio.composeapp.generated.resources.music_start_radio
import nuvio.composeapp.generated.resources.music_stop
import nuvio.composeapp.generated.resources.music_tab_browse
import nuvio.composeapp.generated.resources.music_tab_home
import nuvio.composeapp.generated.resources.music_tab_library
import nuvio.composeapp.generated.resources.music_title
import nuvio.composeapp.generated.resources.music_unlike
import nuvio.composeapp.generated.resources.music_up_next
import nuvio.composeapp.generated.resources.music_your_playlists
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private sealed interface MusicLoad<out T> {
    data object Loading : MusicLoad<Nothing>
    data object Failed : MusicLoad<Nothing>
    data class Ready<T>(val value: T) : MusicLoad<T>
}

private enum class MusicTab { Home, Browse, Library }

@Composable
fun MusicScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val playback by MusicPlayer.state.collectAsState()
    val likes by MusicLibrary.likes.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val history by MusicLibrary.history.collectAsState()
    LaunchedEffect(Unit) { MusicLibrary.ensureLoaded() }

    var tab by remember { mutableStateOf(MusicTab.Home) }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var searchType by remember(submitted) { mutableStateOf(MusicSearchType.All) }
    var searchReload by remember { mutableIntStateOf(0) }
    var browseReload by remember { mutableIntStateOf(0) }
    var moodReload by remember { mutableIntStateOf(0) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var homeReload by remember { mutableIntStateOf(0) }
    var home by remember { mutableStateOf<MusicLoad<List<MusicShelf>>>(MusicLoad.Loading) }
    var results by remember { mutableStateOf<MusicLoad<List<MusicShelf>>>(MusicLoad.Loading) }
    var moodChips by remember { mutableStateOf<List<MusicMood>>(emptyList()) }
    var browse by remember { mutableStateOf<MusicLoad<BrowseData>>(MusicLoad.Loading) }
    var selectedMood by remember { mutableStateOf<MusicMood?>(null) }
    var moodShelves by remember { mutableStateOf<MusicLoad<List<MusicShelf>>>(MusicLoad.Loading) }
    val pages = remember { mutableStateListOf<MusicItem>() }
    val openPage = pages.lastOrNull()
    var pageData by remember { mutableStateOf<MusicLoad<MusicPage>>(MusicLoad.Loading) }
    var pageReload by remember { mutableIntStateOf(0) }
    var showLyrics by remember { mutableStateOf(false) }
    val pastedId = remember(query) { youtubeVideoIdFrom(query) }

    LaunchedEffect(homeReload) {
        home = MusicLoad.Loading
        home = loadOrFail { MusicCatalog.home(forceRefresh = homeReload > 0) }
        moodChips = runCatching { MusicCatalog.homeMoods() }.getOrDefault(emptyList())
    }
    LaunchedEffect(submitted, searchType, searchReload) {
        if (submitted.isBlank()) return@LaunchedEffect
        results = MusicLoad.Loading
        results = loadOrFail { MusicCatalog.search(submitted, searchType) }
    }
    // Search as you type: suggestions after a short pause, then the full search.
    LaunchedEffect(query) {
        if (query.isBlank() || youtubeVideoIdFrom(query) != null) {
            submitted = ""
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        suggestions = runCatching { MusicCatalog.suggestions(query) }.getOrDefault(emptyList())
        delay(240)
        submitted = query.trim()
    }
    LaunchedEffect(tab, browseReload) {
        if (tab == MusicTab.Browse && browse !is MusicLoad.Ready) {
            browse = MusicLoad.Loading
            browse = loadOrFail {
                val groups = loadOrFail { MusicCatalog.moodGroups() }
                val charts = loadOrFail { MusicCatalog.charts() }
                val releases = loadOrFail { MusicCatalog.newReleases() }
                if (listOf(groups, charts, releases).all { it is MusicLoad.Failed }) {
                    throw MusicCatalogException("Music discovery is unavailable")
                }
                BrowseData(
                    groups = (groups as? MusicLoad.Ready)?.value.orEmpty(),
                    charts = (charts as? MusicLoad.Ready)?.value.orEmpty(),
                    newReleases = (releases as? MusicLoad.Ready)?.value.orEmpty(),
                )
            }
        }
    }
    LaunchedEffect(selectedMood, moodReload) {
        val mood = selectedMood ?: return@LaunchedEffect
        moodShelves = MusicLoad.Loading
        moodShelves = loadOrFail { MusicCatalog.moodShelves(mood) }
    }
    LaunchedEffect(openPage?.key, pageReload) {
        val item = openPage ?: return@LaunchedEffect
        pageData = MusicLoad.Loading
        pageData = loadOrFail { MusicCatalog.page(item) }
    }

    val openItem: (MusicItem, List<MusicItem>) -> Unit = { item, siblings ->
        if (item.isPlayable) {
            MusicPlayer.play(siblings, siblings.indexOfFirst { it.key == item.key }.coerceAtLeast(0))
        } else if (item.kind == "album" || item.kind == "artist" || item.kind == "playlist") {
            pages.add(item)
        }
    }
    val backAction: (() -> Unit)? = when {
        openPage != null -> { { pages.removeAt(pages.lastIndex); Unit } }
        selectedMood != null -> { { selectedMood = null } }
        else -> onBack
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(modifier = modifier.fillMaxSize()) {
            MusicHeaderBar(
                query = query,
                onQueryChange = { query = it },
                onSubmit = { submitted = query.trim(); suggestions = emptyList() },
                onBack = backAction,
                tab = tab,
                onTab = { tab = it; selectedMood = null; pages.clear() },
                showTabs = openPage == null && submitted.isBlank() && pastedId == null,
                suggestions = if (submitted != query) suggestions else emptyList(),
                onPickSuggestion = { query = it; submitted = it; suggestions = emptyList() },
            )
            if (playback.current != null) {
                NowPlayingPanel(playback, likes, showLyrics) { showLyrics = !showLyrics }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when {
                    pastedId != null -> item(key = "paste") {
                        Button(onClick = { MusicPlayer.playVideoId(pastedId, query.trim()) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.music_paste_play))
                        }
                    }
                    openPage != null -> pageContent(openPage, pageData, openItem) { pageReload++ }
                    submitted.isNotBlank() -> {
                        item(key = "search-types") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(MusicSearchType.entries) { type ->
                                    androidx.compose.material3.FilterChip(
                                        selected = searchType == type,
                                        onClick = { searchType = type },
                                        label = { Text(stringResource(type.label())) },
                                    )
                                }
                            }
                        }
                        shelvesContent(results, Res.string.music_search_failed, { searchReload++ }, openItem, emptyText = true)
                    }
                    tab == MusicTab.Browse -> browseContent(browse, selectedMood, moodShelves, { selectedMood = it }, openItem) {
                        if (selectedMood != null) moodReload++ else browseReload++
                    }
                    tab == MusicTab.Library -> libraryContent(likes, playlists, history, openItem)
                    else -> {
                        if (moodChips.isNotEmpty()) moodChipsRow(moodChips) { selectedMood = it; tab = MusicTab.Browse }
                        quickTilesRow({ tab = MusicTab.Library }, { tab = MusicTab.Browse })
                        if (history.isNotEmpty()) cardShelf("recent", Res.string.music_recently_played, history.map { it.track }, openItem)
                        if (likes.isNotEmpty()) {
                            item(key = "liked-title") { SectionTitle(stringResourceList(Res.string.music_liked_songs)) }
                            val likedTracks = likes.map { it.track }
                            items(likes.take(6), key = { "likedh:${it.track.key}" }) { SongRow(it.track, likes) { openItem(it.track, likedTracks) } }
                        }
                        if (playback.queue.size > 1 && playback.index >= 0) upNextContent(playback)
                        shelvesContent(home, Res.string.music_home_failed, { homeReload++ }, openItem, emptyText = false)
                    }
                }
            }
        }
    }
}

private data class BrowseData(
    val groups: List<MusicMoodGroup>,
    val charts: List<MusicShelf>,
    val newReleases: List<MusicShelf>,
)

private suspend fun <T> loadOrFail(block: suspend () -> T): MusicLoad<T> = try {
    MusicLoad.Ready(block())
} catch (error: CancellationException) {
    throw error
} catch (_: Throwable) {
    MusicLoad.Failed
}

@Composable
private fun MusicHeaderBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: (() -> Unit)?,
    tab: MusicTab,
    onTab: (MusicTab) -> Unit,
    showTabs: Boolean,
    suggestions: List<String>,
    onPickSuggestion: (String) -> Unit,
) {
    NuvioScreenHeader(
        title = stringResource(Res.string.music_title),
        modifier = Modifier.padding(horizontal = 16.dp),
        onBack = onBack,
    )
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, contentDescription = null) } }
            } else null,
            placeholder = { Text(stringResource(Res.string.music_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )
        if (suggestions.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column {
                    suggestions.take(7).forEach { suggestion ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onPickSuggestion(suggestion) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(suggestion, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (showTabs) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MusicTabChip(stringResource(Res.string.music_tab_home), tab == MusicTab.Home) { onTab(MusicTab.Home) }
                MusicTabChip(stringResource(Res.string.music_tab_browse), tab == MusicTab.Browse) { onTab(MusicTab.Browse) }
                MusicTabChip(stringResource(Res.string.music_tab_library), tab == MusicTab.Library) { onTab(MusicTab.Library) }
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(if (MusicEngine.playsInOwnWindow) Res.string.music_own_window_note else Res.string.music_in_screen_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MusicTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun NowPlayingPanel(
    playback: MusicPlaybackState,
    likes: List<LikedSong>,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
) {
    val current = playback.current ?: return
    val liked = likes.any { it.track.id == current.id }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (!MusicEngine.playsInOwnWindow) {
            // YouTube asks for an embedded player of at least 200 by 200 pixels; it stays visible.
            Box(
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                MusicPlayerSurface(Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicArt(current.thumbnail, size = 52)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(current.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = current.artistLine
                if (line.isNotBlank()) {
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                statusText(playback)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                }
            }
            IconButton(onClick = { MusicLibrary.toggleLike(current) }) {
                Icon(
                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(if (liked) Res.string.music_unlike else Res.string.music_like),
                    tint = if (liked) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
            IconButton(onClick = { MusicPlayer.toggleShuffle() }) {
                Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(Res.string.music_shuffle), tint = if (playback.shuffle) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            }
            IconButton(onClick = MusicPlayer::previous) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(Res.string.music_previous))
            }
            val playing = playback.status == MusicStatus.Playing || playback.status == MusicStatus.Loading
            IconButton(onClick = MusicPlayer::togglePause) {
                if (playback.status == MusicStatus.Loading) {
                    NuvioLoadingIndicator(size = 24.dp)
                } else {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (playing) Res.string.music_pause else Res.string.music_play),
                    )
                }
            }
            IconButton(onClick = MusicPlayer::next, enabled = playback.hasNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(Res.string.music_next))
            }
            IconButton(onClick = { MusicPlayer.cycleRepeat() }) {
                Icon(
                    if (playback.repeat == MusicRepeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = stringResource(Res.string.music_repeat),
                    tint = if (playback.repeat != MusicRepeat.Off) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
            IconButton(onClick = onToggleLyrics) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = stringResource(Res.string.music_lyrics), tint = if (showLyrics) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            }
            if (MusicEngine.playsInOwnWindow) {
                IconButton(onClick = MusicPlayer::revealPlayer) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                }
            }
            IconButton(onClick = MusicPlayer::stop) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.music_stop))
            }
        }
        if (playback.durationSeconds > 0) {
            var dragging by remember { mutableStateOf<Float?>(null) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatMusicDuration(playback.positionSeconds.toInt()).ifEmpty { "0:00" }, style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = dragging ?: (playback.positionSeconds / playback.durationSeconds).toFloat().coerceIn(0f, 1f),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { MusicPlayer.seekTo(it * playback.durationSeconds) }
                        dragging = null
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(formatMusicDuration(playback.durationSeconds.toInt()), style = MaterialTheme.typography.labelSmall)
            }
        }
        if (showLyrics) LyricsPanel(current, playback.positionSeconds)
    }
}

@Composable
private fun LyricsPanel(current: MusicItem, positionSeconds: Double) {
    var lyrics by remember(current.id) { mutableStateOf<Lyrics?>(null) }
    LaunchedEffect(current.id) {
        lyrics = runCatching { MusicCatalog.lyrics(current.title, current.artistLine, current.duration) }.getOrNull()
    }
    val data = lyrics
    val plainScroll = rememberScrollState()
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp).padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(12.dp),
    ) {
        when {
            data == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { NuvioLoadingIndicator(size = 24.dp) }
            data.isEmpty -> Text(stringResource(Res.string.music_lyrics_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            data.isSynced -> {
                val nowMs = (positionSeconds * 1000).toLong()
                val activeIndex = data.lines.indexOfLast { it.at <= nowMs }.coerceAtLeast(0)
                val listState = rememberLazyListState()
                LaunchedEffect(activeIndex) { runCatching { listState.animateScrollToItem(activeIndex) } }
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(data.lines, key = { i, _ -> "lx$i" }) { index, line ->
                        val active = index == activeIndex
                        Text(
                            line.text.ifBlank { "\u266a" },
                            style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable { MusicPlayer.seekTo(line.at / 1000.0) }.padding(vertical = 2.dp),
                        )
                    }
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(plainScroll)) {
                    Text(data.plain, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun statusText(playback: MusicPlaybackState): String? {
    if (playback.heldForVideo) return stringResource(Res.string.music_held_for_video)
    return when (playback.error) {
        null -> null
        MusicPlayerErrors.UNSUPPORTED -> stringResource(Res.string.music_error_unsupported)
        MusicPlayerErrors.LOAD_FAILED -> stringResource(Res.string.music_error_load)
        MusicPlayerErrors.NOT_EMBEDDABLE -> stringResource(Res.string.music_error_not_embeddable)
        MusicPlayerErrors.REMOVED -> stringResource(Res.string.music_error_removed)
        else -> stringResource(Res.string.music_error_generic)
    }
}

private fun LazyListScope.moodChipsRow(moods: List<MusicMood>, onPick: (MusicMood) -> Unit) {
    item(key = "mood-chips") {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            moods.forEach { mood -> MoodChip(mood) { onPick(mood) } }
        }
    }
}

@Composable
private fun MoodChip(mood: MusicMood, onClick: () -> Unit) {
    val accent = parseMoodColor(mood.color) ?: MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.85f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(mood.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
    }
}

private fun LazyListScope.quickTilesRow(onLibrary: () -> Unit, onBrowse: () -> Unit) {
    item(key = "quick-tiles") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(Icons.Rounded.LibraryMusic, stringResource(Res.string.music_tab_library), Modifier.weight(1f), onLibrary)
            QuickTile(Icons.Rounded.GraphicEq, stringResource(Res.string.music_tab_browse), Modifier.weight(1f), onBrowse)
        }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

private fun LazyListScope.browseContent(
    load: MusicLoad<BrowseData>,
    selectedMood: MusicMood?,
    moodShelves: MusicLoad<List<MusicShelf>>,
    onPickMood: (MusicMood) -> Unit,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
    onRetry: () -> Unit,
) {
    if (selectedMood != null) {
        item(key = "mood-title") { SectionTitle(selectedMood.title) }
        shelvesContent(moodShelves, Res.string.music_home_failed, onRetry, openItem, emptyText = true)
        return
    }
    when (load) {
        MusicLoad.Loading -> item(key = "browse-loading") { CenterLoader() }
        MusicLoad.Failed -> item(key = "browse-failed") { RetryBlock(stringResource(Res.string.music_home_failed), onRetry) }
        is MusicLoad.Ready -> {
            val data = load.value
            if (data.groups.isNotEmpty()) {
                item(key = "moods-title") { SectionTitle(stringResource(Res.string.music_moods)) }
                data.groups.forEach { group ->
                    item(key = "moodgrp-${group.title}") {
                        Column {
                            if (group.title.isNotBlank()) Text(group.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                            MoodWrap(group.moods, onPickMood)
                        }
                    }
                }
            }
            if (data.charts.isNotEmpty()) {
                item(key = "charts-title") { SectionTitle(stringResource(Res.string.music_charts)) }
                data.charts.forEachIndexed { i, shelf -> shelfContent("ch$i", shelf, openItem) }
            }
            if (data.newReleases.isNotEmpty()) {
                item(key = "new-title") { SectionTitle(stringResource(Res.string.music_new_releases)) }
                data.newReleases.forEachIndexed { i, shelf -> shelfContent("nr$i", shelf, openItem) }
            }
        }
    }
}

@Composable
private fun MoodWrap(moods: List<MusicMood>, onPick: (MusicMood) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        moods.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { mood ->
                    val accent = parseMoodColor(mood.color) ?: MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.85f)).clickable { onPick(mood) }.padding(12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(mood.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun LazyListScope.libraryContent(
    likes: List<LikedSong>,
    playlists: List<MyPlaylist>,
    history: List<LikedSong>,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
) {
    if (likes.isEmpty() && playlists.isEmpty() && history.isEmpty()) {
        item(key = "lib-empty") {
            Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(Res.string.music_library_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    if (likes.isNotEmpty()) {
        item(key = "lib-liked-title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                SectionTitle(stringResourceList(Res.string.music_liked_songs))
            }
        }
        val likedTracks = likes.map { it.track }
        items(likes, key = { "liked:${it.track.key}" }) { SongRow(it.track, likes) { openItem(it.track, likedTracks) } }
    }
    if (playlists.isNotEmpty()) {
        item(key = "lib-pl-title") { SectionTitle(stringResourceList(Res.string.music_your_playlists)) }
        items(playlists, key = { "pl:${it.id}" }) { playlist ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { if (playlist.tracks.isNotEmpty()) MusicPlayer.play(playlist.tracks, 0) }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicArt(playlist.covers.firstOrNull(), size = 48)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${playlist.tracks.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (history.isNotEmpty()) {
        item(key = "lib-history-title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                SectionTitle(stringResourceList(Res.string.music_history))
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { MusicLibrary.clearHistory() }) { Text(stringResource(Res.string.music_clear_history)) }
            }
        }
        val historyTracks = history.map { it.track }
        items(history.take(30), key = { "hist:${it.track.key}:${it.addedAt}" }) { SongRow(it.track, likes) { openItem(it.track, historyTracks) } }
    }
}

private fun LazyListScope.upNextContent(playback: MusicPlaybackState) {
    val upcoming = playback.queue.drop(playback.index + 1).take(15)
    if (upcoming.isEmpty()) return
    item(key = "upnext-title") { SectionTitle(stringResourceList(Res.string.music_up_next)) }
    itemsIndexed(upcoming, key = { i, it -> "upnext:$i:${it.id}" }) { i, item ->
        SongRow(item = item, likes = emptyList(), onClick = { MusicPlayer.playAt(playback.index + 1 + i) })
    }
}

private fun LazyListScope.shelvesContent(
    load: MusicLoad<List<MusicShelf>>,
    failedText: StringResource,
    onRetry: () -> Unit,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
    emptyText: Boolean,
) {
    when (load) {
        MusicLoad.Loading -> item(key = "loading") { CenterLoader() }
        MusicLoad.Failed -> item(key = "failed") { RetryBlock(stringResource(failedText), onRetry) }
        is MusicLoad.Ready -> {
            if (load.value.isEmpty() && emptyText) {
                item(key = "empty") { Text(stringResource(Res.string.music_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            load.value.forEachIndexed { index, shelf -> shelfContent("s$index", shelf, openItem) }
        }
    }
}

private fun LazyListScope.cardShelf(key: String, titleRes: StringResource, items: List<MusicItem>, openItem: (MusicItem, List<MusicItem>) -> Unit) {
    if (items.isEmpty()) return
    item(key = "$key-title") { SectionTitle(stringResource(titleRes)) }
    item(key = "$key-row") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(items, key = { i, it -> "$i:${it.key}" }) { _, item -> MusicCard(item) { openItem(item, items) } }
        }
    }
}

private fun LazyListScope.shelfContent(
    keyPrefix: String,
    shelf: MusicShelf,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
) {
    if (shelf.title.isNotBlank()) item(key = "$keyPrefix-title") { SectionTitle(shelf.title) }
    val songsOnly = shelf.items.all { it.isPlayable }
    if (shelf.layout == "list" || songsOnly && shelf.items.size > 4) {
        itemsIndexed(shelf.items.take(20), key = { i, it -> "$keyPrefix:$i:${it.key}" }) { _, item ->
            SongRow(item = item, likes = emptyList(), onClick = { openItem(item, shelf.items) })
        }
    } else {
        item(key = "$keyPrefix-row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(shelf.items, key = { i, it -> "$i:${it.key}" }) { _, item -> MusicCard(item) { openItem(item, shelf.items) } }
            }
        }
    }
}

private fun LazyListScope.pageContent(
    item: MusicItem,
    load: MusicLoad<MusicPage>,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
    onRetry: () -> Unit,
) {
    when (load) {
        MusicLoad.Loading -> item(key = "page-loading") { CenterLoader() }
        MusicLoad.Failed -> item(key = "page-failed") { RetryBlock(stringResource(Res.string.music_home_failed), onRetry) }
        is MusicLoad.Ready -> {
            val page = load.value
            item(key = "page-header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicArt(page.header?.thumbnail ?: item.thumbnail, size = 120, round = item.kind == "artist")
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(kindLabel(item.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(page.header?.title ?: item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = page.header?.subtitle ?: item.subtitle
                        if (!sub.isNullOrBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                        if (page.tracks.any { it.isPlayable }) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { MusicPlayer.play(page.tracks, 0) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(Res.string.music_play_all))
                                }
                                OutlinedButton(onClick = { page.tracks.firstOrNull { it.isPlayable }?.let { MusicPlayer.startRadio(it) } }) {
                                    Icon(Icons.Rounded.Radio, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(Res.string.music_start_radio))
                                }
                            }
                        }
                    }
                }
            }
            if (page.tracks.isNotEmpty()) {
                item(key = "page-songs") { SectionTitle(stringResource(Res.string.music_songs)) }
                itemsIndexed(page.tracks, key = { i, it -> "track:$i:${it.key}" }) { _, track ->
                    SongRow(item = track, likes = emptyList(), onClick = { openItem(track, page.tracks) })
                }
            }
            page.shelves.forEachIndexed { index, shelf -> shelfContent("p$index", shelf, openItem) }
        }
    }
}

@Composable
private fun kindLabel(kind: String): String = when (kind) {
    "album" -> stringResource(Res.string.music_kind_album)
    "artist" -> stringResource(Res.string.music_kind_artist)
    "playlist" -> stringResource(Res.string.music_kind_playlist)
    "video" -> stringResource(Res.string.music_kind_video)
    else -> stringResource(Res.string.music_songs)
}

@Composable
private fun stringResourceList(res: StringResource): String = stringResource(res)

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun CenterLoader() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
}

@Composable
private fun RetryBlock(text: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRetry) { Text(stringResource(Res.string.music_retry)) }
    }
}

@Composable
private fun MusicArt(url: String?, size: Int, round: Boolean = false) {
    val shape = if (round) CircleShape else RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier.size(size.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNullOrBlank()) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            NuvioAsyncImage(model = url, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun SongRow(item: MusicItem, likes: List<LikedSong>, onClick: () -> Unit) {
    val playing = MusicPlayer.state.collectAsState().value.current?.key == item.key
    val liked = likes.any { it.track.id == item.id }
    var menuOpen by remember { mutableStateOf(false) }
    val toastNext = stringResource(Res.string.music_added_next)
    val toastQueue = stringResource(Res.string.music_added_to_queue)
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .background(if (playing) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MusicArt(item.thumbnail, size = 48, round = item.kind == "artist")
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal)
            val sub = listOfNotNull(item.artistLine.takeIf { it.isNotBlank() }, item.album?.name?.takeIf { it.isNotBlank() }).joinToString(" \u00b7 ")
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (liked) Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).padding(end = 2.dp))
        val duration = formatMusicDuration(item.duration)
        if (duration.isNotEmpty()) {
            Text(duration, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (item.isPlayable) {
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.music_play_next)) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                        onClick = { MusicPlayer.addNext(item); menuOpen = false; NuvioToastController.show(toastNext) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.music_add_to_queue)) },
                        leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                        onClick = { MusicPlayer.addToQueue(item); menuOpen = false; NuvioToastController.show(toastQueue) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.music_start_radio)) },
                        leadingIcon = { Icon(Icons.Rounded.Radio, contentDescription = null) },
                        onClick = { MusicPlayer.startRadio(item); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (liked) Res.string.music_unlike else Res.string.music_like)) },
                        leadingIcon = { Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null) },
                        onClick = { MusicLibrary.toggleLike(item); menuOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicCard(item: MusicItem, onClick: () -> Unit) {
    Column(modifier = Modifier.width(150.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp)) {
        MusicArt(item.thumbnail, size = 142, round = item.kind == "artist")
        Spacer(Modifier.height(6.dp))
        Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val sub = item.artistLine.ifBlank { item.subtitle.orEmpty() }
        if (sub.isNotBlank()) {
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Parses a "#rrggbb" or "#aarrggbb" colour from YouTube Music, or null. */
private fun parseMoodColor(hex: String?): Color? {
    val value = hex?.trim()?.removePrefix("#") ?: return null
    val parsed = value.toLongOrNull(16) ?: return null
    return when (value.length) {
        6 -> Color(0xFF000000L or parsed)
        8 -> Color(parsed)
        else -> null
    }
}

private fun MusicSearchType.label() = when (this) {
    MusicSearchType.All -> Res.string.music_search_all
    MusicSearchType.Songs -> Res.string.music_songs
    MusicSearchType.Videos -> Res.string.music_search_videos
    MusicSearchType.Albums -> Res.string.music_search_albums
    MusicSearchType.Artists -> Res.string.music_search_artists
    MusicSearchType.Playlists -> Res.string.music_search_playlists
}
