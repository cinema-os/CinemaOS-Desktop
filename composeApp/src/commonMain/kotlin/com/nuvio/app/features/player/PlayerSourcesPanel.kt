package com.nuvio.app.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import com.nuvio.app.features.streams.SourceLanguage
import com.nuvio.app.features.streams.sourceLanguageCodes
import com.nuvio.app.features.streams.withLanguageFilter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamsUiState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_close
import nuvio.composeapp.generated.resources.compose_player_episode_code_full
import nuvio.composeapp.generated.resources.compose_player_panel_sources
import nuvio.composeapp.generated.resources.collections_tab_all
import nuvio.composeapp.generated.resources.compose_player_playing
import nuvio.composeapp.generated.resources.streams_refresh
import org.jetbrains.compose.resources.stringResource

private const val ALL_LANGUAGES = ""
private val SourceGroupColors = listOf(
    Color(0xFFFF5A5F), Color(0xFF4DA3FF), Color(0xFFB98CFF), Color(0xFF3DD6C6), Color(0xFFFFB347),
)

/** One entry of the list the links are grouped by: a language or a provider. */
private data class SourceGroupEntry(
    val key: String?,
    val label: String,
    val icon: String,
    val color: Color,
    val count: Int,
    val isSelected: Boolean,
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
)

private fun languageFlag(code: String): String = when (code) {
    "en" -> "\uD83C\uDDEC\uD83C\uDDE7"
    "hi", "ta", "te", "ml", "kn", "bn", "mr", "pa" -> "\uD83C\uDDEE\uD83C\uDDF3"
    "es" -> "\uD83C\uDDEA\uD83C\uDDF8"
    "pt" -> "\uD83C\uDDF5\uD83C\uDDF9"
    "fr" -> "\uD83C\uDDEB\uD83C\uDDF7"
    "de" -> "\uD83C\uDDE9\uD83C\uDDEA"
    "it" -> "\uD83C\uDDEE\uD83C\uDDF9"
    "ja" -> "\uD83C\uDDEF\uD83C\uDDF5"
    "ko" -> "\uD83C\uDDF0\uD83C\uDDF7"
    "zh" -> "\uD83C\uDDE8\uD83C\uDDF3"
    "ru" -> "\uD83C\uDDF7\uD83C\uDDFA"
    "ar" -> "\uD83C\uDDF8\uD83C\uDDE6"
    "tr" -> "\uD83C\uDDF9\uD83C\uDDF7"
    else -> "\uD83C\uDF10"
}

@Composable
fun PlayerSourcesPanel(
    visible: Boolean,
    streamsUiState: StreamsUiState,
    contentTitle: String,
    currentSeason: Int?,
    currentEpisode: Int?,
    currentEpisodeTitle: String?,
    currentStream: PlayerCurrentStream?,
    onFilterSelected: (String?) -> Unit,
    onStreamSelected: (StreamItem) -> Unit,
    onReload: () -> Unit,
    onDownloadStream: (StreamItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val contentLabel = if (currentSeason != null && currentEpisode != null) {
        buildString {
            append(stringResource(Res.string.compose_player_episode_code_full, currentSeason, currentEpisode))
            currentEpisodeTitle?.takeIf { it.isNotBlank() }?.let {
                append(" • ")
                append(it)
            }
        }
    } else {
        contentTitle
    }

    var languageView by remember { mutableStateOf(true) }
    var pickedLanguage by remember { mutableStateOf<String?>(null) }
    var quality by remember { mutableStateOf<String?>(null) }

    val codes = remember(streamsUiState.groups) { streamsUiState.sourceLanguageCodes() }
    val allLinks = remember(streamsUiState.groups) { streamsUiState.groups.flatMap { it.streams } }
    val showLanguages = languageView && codes.isNotEmpty()
    // Until one is picked: the playing link's language, else the first (the preferred one sorts first).
    val language = pickedLanguage?.takeIf { it == ALL_LANGUAGES || it in codes }
        ?: remember(allLinks, currentStream, codes) {
            val playing = allLinks.getOrNull(allLinks.currentPlayerStreamIndex(currentStream))
            playing?.let { SourceLanguage.of(it).primary } ?: codes.firstOrNull() ?: ALL_LANGUAGES
        }

    // A provider filter left over from the other view would hide links from the language list.
    LaunchedEffect(showLanguages, streamsUiState.selectedFilter) {
        if (showLanguages && streamsUiState.selectedFilter != null) onFilterSelected(null)
    }
    // Drop a provider filter whose source vanished, so the list never goes empty.
    LaunchedEffect(streamsUiState.groups, streamsUiState.selectedFilter) {
        val selected = streamsUiState.selectedFilter ?: return@LaunchedEffect
        if (streamsUiState.groups.none { it.addonId == selected && (it.streams.isNotEmpty() || it.isLoading) }) {
            onFilterSelected(null)
        }
    }

    // "All" plus every quality the loaded links have.
    val qualities = remember(allLinks) {
        listOf(null) + sourceQualityFilters(allLinks.map { it.parsedInfo().qualityHeight })
    }
    val activeQuality = quality.takeIf { it in qualities }

    val shownState = remember(streamsUiState, showLanguages, language, activeQuality) {
        val byLanguage = if (showLanguages) {
            streamsUiState.copy(selectedFilter = null).withLanguageFilter(language.takeIf { it != ALL_LANGUAGES })
        } else {
            streamsUiState
        }
        val wanted = activeQuality ?: return@remember byLanguage
        byLanguage.copy(
            groups = byLanguage.groups.map { group ->
                group.copy(streams = group.streams.filter { sourceQualityFilterLabel(it.parsedInfo().qualityHeight) == wanted })
            },
        )
    }

    val allLabel = stringResource(Res.string.collections_tab_all)
    val entries = if (showLanguages) {
        remember(allLinks, codes, language) {
            val counts = codes.associateWith { code -> allLinks.count { code in SourceLanguage.of(it).codes } }
            codes.sortedByDescending { counts.getValue(it) }.map { code ->
                SourceGroupEntry(
                    key = code,
                    label = SourceLanguage.labelOf(code),
                    icon = languageFlag(code),
                    color = Color.White.copy(alpha = 0.14f),
                    count = counts.getValue(code),
                    isSelected = language == code,
                )
            } + SourceGroupEntry(
                key = ALL_LANGUAGES,
                label = "All languages",
                icon = "\uD83C\uDF10",
                color = Color.White.copy(alpha = 0.14f),
                count = allLinks.size,
                isSelected = language == ALL_LANGUAGES,
            )
        }
    } else {
        listOf(
            SourceGroupEntry(
                key = null,
                label = allLabel,
                icon = "\u2217",
                color = Color.White,
                count = allLinks.size,
                isSelected = streamsUiState.selectedFilter == null,
            ),
        ) + streamsUiState.groups
            .filter { it.streams.isNotEmpty() || it.isLoading || it.error != null }
            .map { group ->
                SourceGroupEntry(
                    key = group.addonId,
                    label = group.addonName,
                    icon = group.addonName.take(1).uppercase(),
                    color = SourceGroupColors[group.addonName.hashCode().mod(SourceGroupColors.size)],
                    count = group.streams.size,
                    isSelected = streamsUiState.selectedFilter == group.addonId,
                    isLoading = group.isLoading,
                    hasError = group.error != null && group.streams.isEmpty(),
                )
            }
    }
    val onEntry: (SourceGroupEntry) -> Unit = { entry ->
        if (showLanguages) pickedLanguage = entry.key else onFilterSelected(entry.key)
    }

    PlayerOverlayScaffold(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Wide (landscape) screens get the list beside the links; narrow ones get it as a chip strip.
            val wide = maxWidth >= 600.dp
            val short = maxHeight < 520.dp
            val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(if (short) 0.96f else 0.84f)
                    .clip(shape)
                    .background(Color(0xF00D0E13))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
                    // Taps inside the sheet must not reach the dismiss layer behind it.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .padding(horizontal = 16.dp, vertical = if (short) 10.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 12.dp),
            ) {
                PlayerPanelHeader(
                    title = stringResource(Res.string.compose_player_panel_sources),
                ) {
                    PlayerDialogButton(
                        label = stringResource(Res.string.streams_refresh),
                        onClick = onReload,
                    )
                    PlayerDialogButton(
                        label = stringResource(Res.string.action_close),
                        onClick = onDismiss,
                    )
                }

                Text(
                    text = if (allLinks.isEmpty()) contentLabel else "$contentLabel · ${allLinks.size} links",
                    color = tokens.colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        entries.forEach { entry -> SourceGroupItem(entry, chip = true) { onEntry(entry) } }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (codes.isNotEmpty()) {
                        SourceSegments(
                            labels = listOf("Languages", "Providers"),
                            selected = if (languageView) 0 else 1,
                            onSelected = { languageView = it == 0 },
                        )
                    }
                    if (qualities.size > 2) {
                        SourceSegments(
                            labels = qualities.map { it ?: allLabel },
                            selected = qualities.indexOf(activeQuality),
                            onSelected = { quality = qualities[it] },
                        )
                    }
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (wide) {
                        Column(
                            modifier = Modifier.width(188.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            entries.forEach { entry -> SourceGroupItem(entry, chip = false) { onEntry(entry) } }
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    PlayerStreamList(
                        streamsUiState = shownState,
                        onStreamSelected = onStreamSelected,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        currentStream = currentStream,
                        currentLabel = stringResource(Res.string.compose_player_playing),
                        onDownloadStream = onDownloadStream,
                    )
                }
            }
        }
    }
}

/** One control with a few choices; the chosen one is filled. */
@Composable
private fun SourceSegments(labels: List<String>, selected: Int, onSelected: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .padding(3.dp),
    ) {
        labels.forEachIndexed { index, label ->
            Text(
                text = label,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (index == selected) Color.White else Color.Transparent)
                    .clickable { onSelected(index) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                color = if (index == selected) Color.Black else Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SourceGroupItem(entry: SourceGroupEntry, chip: Boolean, onClick: () -> Unit) {
    val shape = if (chip) CircleShape else RoundedCornerShape(12.dp)
    val idle = if (chip) Color.White.copy(alpha = 0.06f) else Color.Transparent
    Row(
        modifier = Modifier
            .then(if (chip) Modifier else Modifier.fillMaxWidth())
            .clip(shape)
            .background(if (entry.isSelected) Color.White.copy(alpha = 0.16f) else idle)
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier.size(28.dp).clip(CircleShape).background(entry.color),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = entry.icon, color = Color.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        Text(
            text = entry.label,
            modifier = if (chip) Modifier else Modifier.weight(1f),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (entry.isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = when {
                entry.isLoading -> "\u2026"
                entry.hasError -> "!"
                else -> entry.count.toString()
            },
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

internal fun List<StreamItem>.stablePlayerKeys(): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return map { stream ->
        val base = listOf(
            stream.addonId,
            stream.infoHash ?: stream.clientResolve?.infoHash ?: stream.url ?: stream.externalUrl ?: stream.streamLabel,
            stream.fileIdx ?: stream.clientResolve?.fileIdx ?: -1,
        ).joinToString("::")
        val count = occurrences[base] ?: 0
        occurrences[base] = count + 1
        "$base::$count"
    }
}

data class PlayerCurrentStream(
    val url: String? = null,
    val name: String? = null,
    val description: String? = null,
    val addonId: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val filename: String? = null,
)

internal fun List<StreamItem>.currentPlayerStreamIndex(current: PlayerCurrentStream?): Int {
    if (current == null) return -1
    val isSameAddon = { stream: StreamItem ->
        current.addonId.isNullOrBlank() || stream.addonId == current.addonId
    }

    if (!current.infoHash.isNullOrBlank()) {
        val hashMatch = indexOfFirst { stream ->
            stream.p2pInfoHash.equals(current.infoHash, ignoreCase = true) &&
                (current.fileIdx == null || stream.p2pFileIdx == current.fileIdx) &&
                isSameAddon(stream)
        }
        if (hashMatch >= 0) return hashMatch
    }

    if (!current.url.isNullOrBlank()) {
        val urlMatch = indexOfFirst { stream -> stream.playableDirectUrl == current.url }
        if (urlMatch >= 0) return urlMatch
    }

    // Addons may issue a new URL per request, so match what identifies the release instead.
    // Filenames and templates can repeat across streams, so only trust a single result.
    if (!current.filename.isNullOrBlank()) {
        val filenameMatches = indices.filter { index ->
            val stream = this[index]
            (stream.behaviorHints.filename ?: stream.clientResolve?.filename) == current.filename &&
                isSameAddon(stream)
        }
        filenameMatches.singleOrNull()?.let { return it }
    }

    if (!current.name.isNullOrBlank()) {
        val nameMatches = indices.filter { index ->
            val stream = this[index]
            stream.streamLabel.equals(current.name, ignoreCase = true) &&
                isSameAddon(stream) &&
                (current.description == null || stream.streamSubtitle == current.description)
        }
        nameMatches.singleOrNull()?.let { return it }
    }

    return -1
}
