package com.nuvio.app.features.providers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.components.HomeEmptyStateCard
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.stableKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private val providerInset = 36.dp

@Composable
internal fun ProvidersDirectory(
    onBack: () -> Unit,
    onProviderClick: (StreamingProvider) -> Unit,
) {
    var providers by remember { mutableStateOf(ProvidersRepository.cachedProvidersWithLogos()) }
    LaunchedEffect(Unit) {
        providers = ProvidersRepository.providersWithLogos()
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(208.dp),
            contentPadding = PaddingValues(start = providerInset, end = providerInset, top = 84.dp, bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(Res.string.providers_row_title), style = MaterialTheme.typography.headlineLarge)
            }
            items(providers, key = { it.id }) { provider ->
                ProviderLogoTile(provider, onClick = { onProviderClick(provider) })
            }
        }
        NuvioBackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(18.dp))
    }
}

@Composable
internal fun DesktopProviderScreen(
    providerId: Int,
    providerName: String,
    logoPath: String?,
    onBack: () -> Unit,
    onOpenMeta: (MetaPreview) -> Unit,
    onPlayMeta: (MetaPreview) -> Unit,
) {
    val provider = remember(providerId, providerName, logoPath) { StreamingProvider(providerId, providerName, logoPath) }
    val region = remember { deviceWatchRegion() }
    var isTv by rememberSaveable(providerId) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(
            Modifier.fillMaxWidth().height(420.dp).background(
                Brush.verticalGradient(listOf(providerBrandFor(providerId).color.copy(alpha = 0.28f), Color.Transparent)),
            ),
        )
        LazyColumn(
            contentPadding = PaddingValues(top = 88.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item(key = "header") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = providerInset),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProviderBrandArt(provider, provider.logoUrl, Modifier.width(210.dp).height(118.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(Res.string.providers_streaming_on), style = MaterialTheme.typography.labelLarge)
                            Text(providerName, style = MaterialTheme.typography.displaySmall)
                            Text(
                                stringResource(Res.string.providers_region, region),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ProviderTabs(isTv = isTv, onTabChange = { isTv = it })
                }
            }
            ProviderSort.entries.forEach { sort ->
                item(key = sort.name) {
                    key(providerId, isTv, sort) {
                        ProviderCarousel(provider, sort, isTv, region, onOpenMeta, onPlayMeta)
                    }
                }
            }
        }
        NuvioBackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(18.dp))
    }
}

@Composable
private fun ProviderCarousel(
    provider: StreamingProvider,
    sort: ProviderSort,
    isTv: Boolean,
    region: String,
    onOpenMeta: (MetaPreview) -> Unit,
    onPlayMeta: (MetaPreview) -> Unit,
) {
    val rowState = rememberLazyListState()
    var entries by remember { mutableStateOf(emptyList<MetaPreview>()) }
    var nextPage by remember { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(retry) {
        failed = false
        while (true) {
            loading = true
            val page = try {
                ProvidersRepository.discover(provider.id, isTv, sort, nextPage, region)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failed = true
                loading = false
                return@LaunchedEffect
            }
            entries = (entries + page.items).distinctBy { it.stableKey() }
            nextPage++
            loading = false
            if (!page.hasMore || page.items.isEmpty()) break
            snapshotFlow {
                val lastVisible = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= 0 && lastVisible >= entries.lastIndex - 3
            }.first { it }
        }
    }

    val title = stringResource(when (sort) {
        ProviderSort.Popular -> Res.string.providers_sort_popular
        ProviderSort.TopRated -> Res.string.providers_sort_top_rated
        ProviderSort.Newest -> Res.string.providers_sort_newest
    })
    if (entries.isNotEmpty()) {
        NuvioShelfSection(
            title = title,
            entries = entries,
            headerHorizontalPadding = providerInset,
            rowContentPadding = PaddingValues(horizontal = providerInset),
            key = { it.stableKey() },
            state = rowState,
        ) { item ->
            HomePosterCard(item = item, onClick = { onOpenMeta(item) }, onPlay = { onPlayMeta(item) })
        }
    }
    when {
        failed -> Box(Modifier.padding(horizontal = providerInset)) {
            HomeEmptyStateCard(
                title = stringResource(Res.string.providers_load_failed, provider.name),
                message = title,
                actionLabel = stringResource(Res.string.action_retry),
                onActionClick = { retry++ },
            )
        }
        entries.isEmpty() && loading -> Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
            NuvioLoadingIndicator(modifier = Modifier.size(28.dp))
        }
        entries.isEmpty() -> Text(
            stringResource(Res.string.providers_empty_title),
            modifier = Modifier.padding(horizontal = providerInset),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
