package com.nuvio.app.features.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioScreenHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.music_error_generic
import nuvio.composeapp.generated.resources.music_error_load
import nuvio.composeapp.generated.resources.music_error_not_embeddable
import nuvio.composeapp.generated.resources.music_error_removed
import nuvio.composeapp.generated.resources.music_error_unsupported
import nuvio.composeapp.generated.resources.music_held_for_video
import nuvio.composeapp.generated.resources.music_home_failed
import nuvio.composeapp.generated.resources.music_in_screen_note
import nuvio.composeapp.generated.resources.music_kind_album
import nuvio.composeapp.generated.resources.music_kind_artist
import nuvio.composeapp.generated.resources.music_kind_playlist
import nuvio.composeapp.generated.resources.music_kind_video
import nuvio.composeapp.generated.resources.music_next
import nuvio.composeapp.generated.resources.music_no_results
import nuvio.composeapp.generated.resources.music_own_window_note
import nuvio.composeapp.generated.resources.music_paste_play
import nuvio.composeapp.generated.resources.music_pause
import nuvio.composeapp.generated.resources.music_play
import nuvio.composeapp.generated.resources.music_play_all
import nuvio.composeapp.generated.resources.music_previous
import nuvio.composeapp.generated.resources.music_retry
import nuvio.composeapp.generated.resources.music_search_failed
import nuvio.composeapp.generated.resources.music_search_hint
import nuvio.composeapp.generated.resources.music_show_player
import nuvio.composeapp.generated.resources.music_songs
import nuvio.composeapp.generated.resources.music_stop
import nuvio.composeapp.generated.resources.music_title
import nuvio.composeapp.generated.resources.music_up_next
import org.jetbrains.compose.resources.stringResource

private sealed interface MusicLoad<out T> {
    data object Loading : MusicLoad<Nothing>
    data object Failed : MusicLoad<Nothing>
    data class Ready<T>(val value: T) : MusicLoad<T>
}

@Composable
fun MusicScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val playback by MusicPlayer.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var homeReload by remember { mutableIntStateOf(0) }
    var home by remember { mutableStateOf<MusicLoad<List<MusicShelf>>>(MusicLoad.Loading) }
    var results by remember { mutableStateOf<MusicLoad<List<MusicShelf>>>(MusicLoad.Loading) }
    val pages = remember { mutableStateListOf<MusicItem>() }
    val openPage = pages.lastOrNull()
    var pageData by remember { mutableStateOf<MusicLoad<MusicPage>>(MusicLoad.Loading) }
    var pageReload by remember { mutableIntStateOf(0) }
    val pastedId = remember(query) { youtubeVideoIdFrom(query) }

    LaunchedEffect(homeReload) {
        home = MusicLoad.Loading
        home = loadOrFail { MusicCatalog.home(forceRefresh = homeReload > 0) }
    }
    LaunchedEffect(submitted) {
        if (submitted.isBlank()) return@LaunchedEffect
        results = MusicLoad.Loading
        results = loadOrFail { MusicCatalog.search(submitted) }
    }
    // Search as you type, after a short pause.
    LaunchedEffect(query) {
        if (query.isBlank()) {
            submitted = ""
            return@LaunchedEffect
        }
        if (youtubeVideoIdFrom(query) != null) return@LaunchedEffect
        delay(450)
        submitted = query.trim()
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

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Column(modifier = modifier.fillMaxSize()) {
        MusicHeaderBar(
            query = query,
            onQueryChange = { query = it },
            onSubmit = { submitted = query.trim() },
            onBack = if (openPage != null) {
                { pages.removeAt(pages.lastIndex); Unit }
            } else {
                onBack
            },
        )
        if (playback.current != null) {
            NowPlayingPanel(playback)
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
                submitted.isNotBlank() -> shelvesContent(
                    load = results,
                    failedText = Res.string.music_search_failed,
                    onRetry = { val q = submitted; submitted = ""; submitted = q },
                    openItem = openItem,
                    emptyText = true,
                )
                else -> {
                    if (playback.queue.size > 1 && playback.index >= 0) {
                        upNextContent(playback)
                    }
                    shelvesContent(
                        load = home,
                        failedText = Res.string.music_home_failed,
                        onRetry = { homeReload++ },
                        openItem = openItem,
                        emptyText = false,
                    )
                }
            }
        }
    }
    }
}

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
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(if (MusicEngine.playsInOwnWindow) Res.string.music_own_window_note else Res.string.music_in_screen_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NowPlayingPanel(playback: MusicPlaybackState) {
    val current = playback.current ?: return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (!MusicEngine.playsInOwnWindow) {
            // YouTube asks for an embedded player of at least 200 by 200 pixels.
            Box(
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                MusicPlayerSurface(Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(10.dp),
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
            if (MusicEngine.playsInOwnWindow) {
                IconButton(onClick = MusicPlayer::revealPlayer) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = stringResource(Res.string.music_show_player))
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

private fun LazyListScope.upNextContent(playback: MusicPlaybackState) {
    val upcoming = playback.queue.drop(playback.index + 1).take(15)
    if (upcoming.isEmpty()) return
    item(key = "upnext-title") { SectionTitle(stringResource(Res.string.music_up_next)) }
    itemsIndexed(upcoming, key = { i, it -> "upnext:$i:${it.id}" }) { i, item ->
        SongRow(item = item, onClick = { MusicPlayer.playAt(playback.index + 1 + i) })
    }
}

private fun LazyListScope.shelvesContent(
    load: MusicLoad<List<MusicShelf>>,
    failedText: org.jetbrains.compose.resources.StringResource,
    onRetry: () -> Unit,
    openItem: (MusicItem, List<MusicItem>) -> Unit,
    emptyText: Boolean,
) {
    when (load) {
        MusicLoad.Loading -> item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
        }
        MusicLoad.Failed -> item(key = "failed") { RetryBlock(stringResource(failedText), onRetry) }
        is MusicLoad.Ready -> {
            if (load.value.isEmpty() && emptyText) {
                item(key = "empty") {
                    Text(stringResource(Res.string.music_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            load.value.forEachIndexed { index, shelf -> shelfContent("s$index", shelf, openItem) }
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
        items(shelf.items.take(20), key = { "$keyPrefix:${it.key}" }) { item ->
            SongRow(item = item, onClick = { openItem(item, shelf.items) })
        }
    } else {
        item(key = "$keyPrefix-row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shelf.items, key = { it.key }) { item ->
                    MusicCard(item = item, onClick = { openItem(item, shelf.items) })
                }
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
        MusicLoad.Loading -> item(key = "page-loading") {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
        }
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
                            Button(onClick = { MusicPlayer.play(page.tracks, 0) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.music_play_all))
                            }
                        }
                    }
                }
            }
            if (page.tracks.isNotEmpty()) {
                item(key = "page-songs") { SectionTitle(stringResource(Res.string.music_songs)) }
                items(page.tracks, key = { "track:${it.key}" }) { track ->
                    SongRow(item = track, onClick = { openItem(track, page.tracks) })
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
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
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
private fun SongRow(item: MusicItem, onClick: () -> Unit) {
    val playing = MusicPlayer.state.collectAsState().value.current?.key == item.key
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .background(if (playing) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MusicArt(item.thumbnail, size = 48, round = item.kind == "artist")
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal)
            val sub = listOfNotNull(
                item.artistLine.takeIf { it.isNotBlank() },
                item.album?.name?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val duration = formatMusicDuration(item.duration)
        if (duration.isNotEmpty()) {
            Text(duration, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
