package com.nuvio.app.features.home

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.components.HomeCatalogRowSection
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.home_because_you_watched
import org.jetbrains.compose.resources.stringResource

internal data class HomeRecommendationSeed(val id: String, val type: String, val title: String)

/** "Because you watched X": TMDB recommendations for the most recently finished title that has any. */
@Composable
internal fun HomeWatchRecommendationsRow(
    profileId: Int,
    seeds: List<HomeRecommendationSeed>,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
) {
    val settings by TmdbSettingsRepository.uiState.collectAsStateWithLifecycle()
    var recommendation by remember(profileId, seeds, settings.language) {
        mutableStateOf<Pair<HomeRecommendationSeed, List<MetaPreview>>?>(null)
    }
    LaunchedEffect(profileId, seeds, settings.language) {
        for (seed in seeds) {
            val entries = TmdbMetadataService.fetchHomeRecommendations(seed.id, seed.type, settings.language)
                .distinctBy { it.stableKey() }
                .take(15)
            if (entries.isNotEmpty()) {
                recommendation = seed to entries
                break
            }
        }
    }
    val (seed, entries) = recommendation ?: return
    HomeCatalogRowSection(
        section = HomeCatalogSection(
            key = "because_watched_${seed.type}_${seed.id}",
            title = stringResource(Res.string.home_because_you_watched, seed.title),
            subtitle = "",
            addonName = "TMDB",
            target = CatalogTarget.Addon("", seed.type, "watch_recommendations"),
            items = entries,
        ),
        entries = entries,
        modifier = Modifier.padding(bottom = 12.dp),
        sectionPadding = sectionPadding,
        onPosterClick = onPosterClick,
    )
}
