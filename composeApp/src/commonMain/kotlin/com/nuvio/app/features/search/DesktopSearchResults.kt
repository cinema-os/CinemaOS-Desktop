package com.nuvio.app.features.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.LocalControllerGroupKey
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.core.ui.nuvioFocusBorder
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.sports.isSportsVideoId
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.search_results_summary
import nuvio.composeapp.generated.resources.search_searching_more
import nuvio.composeapp.generated.resources.search_show_all
import nuvio.composeapp.generated.resources.search_tab_all
import nuvio.composeapp.generated.resources.search_tab_anime
import nuvio.composeapp.generated.resources.search_tab_movies
import nuvio.composeapp.generated.resources.search_tab_other
import nuvio.composeapp.generated.resources.search_tab_people
import nuvio.composeapp.generated.resources.search_tab_series
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Result groups shown as tabs on the desktop search page. */
internal enum class DesktopSearchTab(val label: StringResource) {
    All(Res.string.search_tab_all),
    Movies(Res.string.search_tab_movies),
    Series(Res.string.search_tab_series),
    Anime(Res.string.search_tab_anime),
    Other(Res.string.search_tab_other),
    People(Res.string.search_tab_people),
}

/** Addon search results merged across sources, de-duplicated and split by media type. */
internal data class DesktopSearchGroups(
    val movies: List<MetaPreview> = emptyList(),
    val series: List<MetaPreview> = emptyList(),
    val anime: List<MetaPreview> = emptyList(),
    val other: List<MetaPreview> = emptyList(),
) {
    val titleCount: Int get() = movies.size + series.size + anime.size + other.size

    fun titlesFor(tab: DesktopSearchTab): List<MetaPreview> = when (tab) {
        DesktopSearchTab.Movies -> movies
        DesktopSearchTab.Series -> series
        DesktopSearchTab.Anime -> anime
        DesktopSearchTab.Other -> other
        DesktopSearchTab.All, DesktopSearchTab.People -> emptyList()
    }
}

/**
 * Merges every source's results into one list per media type. Sources are interleaved (first result of each source,
 * then the second, ...) so one large catalog cannot push every other source's best match off the first row. Live
 * sports items never appear here.
 */
internal fun groupDesktopSearchResults(sections: List<HomeCatalogSection>): DesktopSearchGroups {
    val buckets = linkedMapOf<DesktopSearchTab, MutableList<MetaPreview>>()
    val seen = HashSet<String>()
    val longest = sections.maxOfOrNull { it.items.size } ?: 0
    for (index in 0 until longest) {
        for (section in sections) {
            val item = section.items.getOrNull(index) ?: continue
            if (isSportsVideoId(item.id)) continue
            if (!seen.add(item.stableKey())) continue
            buckets.getOrPut(desktopSearchTabFor(section, item)) { mutableListOf() }.add(item)
        }
    }
    return DesktopSearchGroups(
        movies = buckets[DesktopSearchTab.Movies].orEmpty(),
        series = buckets[DesktopSearchTab.Series].orEmpty(),
        anime = buckets[DesktopSearchTab.Anime].orEmpty(),
        other = buckets[DesktopSearchTab.Other].orEmpty(),
    )
}

internal fun desktopSearchTabFor(section: HomeCatalogSection, item: MetaPreview): DesktopSearchTab {
    val catalogType = section.target.contentType.lowercase()
    val catalogId = (section.target as? CatalogTarget.Addon)?.catalogId.orEmpty().lowercase()
    if (catalogType == "anime" || item.type.equals("anime", ignoreCase = true) || "anime" in catalogId) {
        return DesktopSearchTab.Anime
    }
    return when (item.type.lowercase()) {
        "movie" -> DesktopSearchTab.Movies
        "series" -> DesktopSearchTab.Series
        else -> DesktopSearchTab.Other
    }
}

/** Tabs that have something to show, in display order. All is always present. */
internal fun desktopSearchAvailableTabs(groups: DesktopSearchGroups, peopleCount: Int): List<DesktopSearchTab> =
    DesktopSearchTab.entries.filter { tab ->
        when (tab) {
            DesktopSearchTab.All -> true
            DesktopSearchTab.People -> peopleCount > 0
            else -> groups.titlesFor(tab).isNotEmpty()
        }
    }

private const val ALL_TAB_ROWS_PER_GROUP = 2

/**
 * Desktop search results: a tab bar with counts, then either every group (two rows each with "Show all") or the
 * full poster grid of one group. Rows reuse the Home poster cards so hover previews and focus rings match.
 */
internal fun LazyListScope.desktopSearchResults(
    query: String,
    groups: DesktopSearchGroups,
    people: List<SearchPersonResult>,
    selectedTab: DesktopSearchTab,
    onTabSelected: (DesktopSearchTab) -> Unit,
    columns: Int,
    isLoading: Boolean,
    horizontalPadding: Dp,
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onPersonClick: ((SearchPersonResult) -> Unit)?,
) {
    val tabs = desktopSearchAvailableTabs(groups, people.size)
    val activeTab = selectedTab.takeIf { it in tabs } ?: DesktopSearchTab.All

    item(key = "desktop_search_tabs") {
        DesktopSearchTabBar(
            query = query,
            tabs = tabs,
            selectedTab = activeTab,
            counts = { tab ->
                when (tab) {
                    DesktopSearchTab.All -> groups.titleCount + people.size
                    DesktopSearchTab.People -> people.size
                    else -> groups.titlesFor(tab).size
                }
            },
            isLoading = isLoading,
            onTabSelected = onTabSelected,
            modifier = Modifier.padding(horizontal = horizontalPadding),
        )
    }

    fun posterRows(tab: DesktopSearchTab, items: List<MetaPreview>, maxRows: Int?) {
        val rowCount = (items.size + columns - 1) / columns
        val shownRows = maxRows?.coerceAtMost(rowCount) ?: rowCount
        items(count = shownRows, key = { row -> "desktop_search_${tab.name}_row_$row" }) { row ->
            val first = row * columns
            CompositionLocalProvider(LocalControllerGroupKey provides "desktop_search_${tab.name}_row_$row") {
                DiscoverPosterRow(
                    items = items.subList(first, minOf(first + columns, items.size)),
                    columns = columns,
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 6.dp),
                    watchedKeys = watchedKeys,
                    fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                    onPosterClick = onPosterClick,
                    onPosterLongClick = onPosterLongClick,
                )
            }
        }
    }

    fun peopleRows(maxRows: Int?) {
        val rowCount = (people.size + columns - 1) / columns
        val shownRows = maxRows?.coerceAtMost(rowCount) ?: rowCount
        items(count = shownRows, key = { row -> "desktop_search_people_row_$row" }) { row ->
            val first = row * columns
            CompositionLocalProvider(LocalControllerGroupKey provides "desktop_search_people_row_$row") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val rowPeople = people.subList(first, minOf(first + columns, people.size))
                    rowPeople.forEach { person ->
                        DesktopSearchPersonCard(
                            person = person,
                            onClick = onPersonClick?.let { { it(person) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowPeople.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    when (activeTab) {
        DesktopSearchTab.All -> {
            listOf(DesktopSearchTab.Movies, DesktopSearchTab.Series, DesktopSearchTab.Anime, DesktopSearchTab.Other)
                .forEach { tab ->
                    val items = groups.titlesFor(tab)
                    if (items.isEmpty()) return@forEach
                    item(key = "desktop_search_header_${tab.name}") {
                        DesktopSearchGroupHeader(
                            tab = tab,
                            count = items.size,
                            canShowAll = items.size > columns * ALL_TAB_ROWS_PER_GROUP,
                            onShowAll = { onTabSelected(tab) },
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        )
                    }
                    posterRows(tab, items, ALL_TAB_ROWS_PER_GROUP)
                }
            if (people.isNotEmpty()) {
                item(key = "desktop_search_header_people") {
                    DesktopSearchGroupHeader(
                        tab = DesktopSearchTab.People,
                        count = people.size,
                        canShowAll = people.size > columns,
                        onShowAll = { onTabSelected(DesktopSearchTab.People) },
                        modifier = Modifier.padding(horizontal = horizontalPadding),
                    )
                }
                peopleRows(maxRows = 1)
            }
        }

        DesktopSearchTab.People -> peopleRows(maxRows = null)
        else -> posterRows(activeTab, groups.titlesFor(activeTab), maxRows = null)
    }
}

@Composable
private fun DesktopSearchTabBar(
    query: String,
    tabs: List<DesktopSearchTab>,
    selectedTab: DesktopSearchTab,
    counts: (DesktopSearchTab) -> Int,
    isLoading: Boolean,
    onTabSelected: (DesktopSearchTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                DesktopSearchTabChip(
                    label = stringResource(tab.label),
                    count = counts(tab),
                    selected = tab == selectedTab,
                    onClick = { onTabSelected(tab) },
                    focusId = "desktop_search_tab_${tab.name}",
                )
            }
            Spacer(Modifier.weight(1f))
            if (isLoading) {
                NuvioLoadingIndicator(size = 18.dp)
                Text(
                    text = stringResource(Res.string.search_searching_more),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.colors.textMuted,
                )
            }
        }
        Text(
            text = stringResource(Res.string.search_results_summary, counts(DesktopSearchTab.All), query),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DesktopSearchTabChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    focusId: String,
) {
    val tokens = MaterialTheme.nuvio
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        targetValue = when {
            selected -> tokens.colors.accent
            hovered -> Color.White.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        label = "desktopSearchTabBackground",
    )
    val content = if (selected) tokens.colors.onAccent else Color.White
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .hoverable(interaction)
            .nuvioFocusBorder(CircleShape)
            .controllerFocusable(id = focusId, groupKey = "desktop_search_tabs", shape = CircleShape, onSelect = onClick)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = content,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = content.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun DesktopSearchGroupHeader(
    tab: DesktopSearchTab,
    count: Int,
    canShowAll: Boolean,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .padding(vertical = 2.dp)
                .clip(tokens.shapes.chip)
                .background(tokens.colors.accent)
                .aspectRatio(0.18f),
        )
        Text(
            text = stringResource(tab.label),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = tokens.colors.textPrimary,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = tokens.colors.textMuted,
        )
        Spacer(Modifier.weight(1f))
        if (canShowAll) {
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Text(
                text = stringResource(Res.string.search_show_all, count),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (hovered) tokens.colors.textPrimary else tokens.colors.accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .hoverable(interaction)
                    .nuvioFocusBorder(CircleShape)
                    .controllerFocusable(id = "desktop_search_show_all_${tab.name}", shape = CircleShape, onSelect = onShowAll)
                    .clickable(interactionSource = interaction, indication = null, onClick = onShowAll)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun DesktopSearchPersonCard(
    person: SearchPersonResult,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = modifier
            .clip(tokens.shapes.card)
            .background(if (hovered) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .hoverable(interaction)
            .nuvioFocusBorder(tokens.shapes.card)
            .then(
                if (onClick != null) {
                    Modifier
                        .controllerFocusable(id = "desktop_search_person_${person.id}", onSelect = onClick)
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(tokens.colors.surface)
                .border(
                    width = if (hovered) 2.dp else 0.dp,
                    color = if (hovered) tokens.colors.accent else Color.Transparent,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (person.photo != null) {
                NuvioAsyncImage(
                    model = person.photo,
                    contentDescription = person.name,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = person.name.split(' ').filter { it.isNotBlank() }.take(2)
                        .joinToString("") { it.first().uppercase() },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = tokens.colors.textSecondary,
                )
            }
        }
        Text(
            text = person.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val detail = listOfNotNull(person.department, person.knownFor).joinToString(" · ")
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
