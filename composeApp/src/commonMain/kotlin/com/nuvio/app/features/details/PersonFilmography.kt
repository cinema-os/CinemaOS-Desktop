package com.nuvio.app.features.details

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.details.components.DetailPosterRailSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.streams.FilterChip
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

internal enum class FilmographyFilter { ALL, MOVIES, SERIES }

/** Titles that started in one decade, newest first. A null [decade] holds the titles with no date yet. */
internal data class FilmographyDecade(val decade: Int?, val titles: List<MetaPreview>)

internal fun List<MetaPreview>.filteredBy(filter: FilmographyFilter): List<MetaPreview> = when (filter) {
    FilmographyFilter.ALL -> this
    FilmographyFilter.MOVIES -> filter { it.type == "movie" }
    FilmographyFilter.SERIES -> filter { it.type != "movie" }
}

internal fun filmographyByDecade(credits: List<MetaPreview>): List<FilmographyDecade> =
    credits
        .groupBy { credit ->
            credit.rawReleaseDate?.take(4)?.toIntOrNull()?.takeIf { it > 0 }?.let { it / 10 * 10 }
        }
        .map { (decade, titles) ->
            FilmographyDecade(decade, titles.sortedByDescending { it.rawReleaseDate.orEmpty() })
        }
        .sortedByDescending { it.decade ?: Int.MAX_VALUE }

/** Every title of a person, one rail per decade, with All / Movies / Series on top. */
@Composable
internal fun PersonFilmographySection(
    credits: List<MetaPreview>,
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
    horizontalPadding: Dp,
    onOpenMeta: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (credits.isEmpty()) return
    var filter by rememberSaveable { mutableStateOf(FilmographyFilter.ALL) }
    val movieCount = remember(credits) { credits.filteredBy(FilmographyFilter.MOVIES).size }
    val seriesCount = credits.size - movieCount
    val decades = remember(credits, filter) { filmographyByDecade(credits.filteredBy(filter)) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.person_filmography),
                modifier = Modifier.padding(horizontal = horizontalPadding),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            if (movieCount > 0 && seriesCount > 0) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple(FilmographyFilter.ALL, Res.string.collections_tab_all, credits.size),
                        Triple(FilmographyFilter.MOVIES, Res.string.media_movies, movieCount),
                        Triple(FilmographyFilter.SERIES, Res.string.media_series, seriesCount),
                    ).forEach { (option, label, count) ->
                        FilterChip(
                            label = "${stringResource(label)} $count",
                            isSelected = filter == option,
                            onClick = { filter = option },
                        )
                    }
                }
            }
        }
        decades.forEach { group ->
            DetailPosterRailSection(
                title = group.decade?.let { stringResource(Res.string.person_filmography_decade, it) }
                    ?: stringResource(Res.string.person_filmography_undated),
                items = group.titles,
                watchedKeys = watchedKeys,
                fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                headerHorizontalPadding = horizontalPadding,
                onPosterClick = onOpenMeta,
            )
        }
    }
}
