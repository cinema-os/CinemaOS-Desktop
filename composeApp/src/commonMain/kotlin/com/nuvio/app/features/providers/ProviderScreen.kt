package com.nuvio.app.features.providers

import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.controller.RegisterControllerVerticalScroll
import com.nuvio.app.isDesktop
import androidx.compose.foundation.shape.CircleShape
import com.nuvio.app.core.ui.nuvioFocusBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import com.nuvio.app.core.ui.heroStretchOverscroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.Chip
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.core.ui.withDuplicateSafeLazyKeys
import com.nuvio.app.features.catalog.CatalogPosterTile
import com.nuvio.app.features.catalog.catalogGridColumnsForWidth
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.components.HomeEmptyStateCard
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watching.application.WatchingState
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_retry
import nuvio.composeapp.generated.resources.providers_empty_message
import nuvio.composeapp.generated.resources.providers_empty_title
import nuvio.composeapp.generated.resources.providers_load_failed
import nuvio.composeapp.generated.resources.providers_region
import nuvio.composeapp.generated.resources.providers_sort_newest
import nuvio.composeapp.generated.resources.providers_sort_popular
import nuvio.composeapp.generated.resources.providers_sort_top_rated
import nuvio.composeapp.generated.resources.providers_streaming_on
import nuvio.composeapp.generated.resources.providers_tab_movies
import nuvio.composeapp.generated.resources.providers_tab_series
import org.jetbrains.compose.resources.stringResource

private data class ProviderGridState(
    val items: List<MetaPreview> = emptyList(),
    val nextPage: Int = 1,
    val hasMore: Boolean = true,
    val isLoading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Provider page: logo + name header, Movies/Series tabs, sort and an infinite grid backed by
 * TMDB `/discover/{movie|tv}?with_watch_providers=..&watch_region=..`.
 */
@Composable
fun ProviderScreen(
    providerId: Int,
    providerName: String,
    logoPath: String?,
    onBack: () -> Unit,
    onOpenMeta: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val region = remember { deviceWatchRegion() }
    var isTv by rememberSaveable(providerId) { mutableStateOf(false) }
    var sortName by rememberSaveable(providerId) { mutableStateOf(ProviderSort.Popular.name) }
    val sort = ProviderSort.entries.firstOrNull { it.name == sortName } ?: ProviderSort.Popular
    var reloadToken by remember { mutableIntStateOf(0) }
    var state by remember(providerId) { mutableStateOf(ProviderGridState()) }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val posterCardStyle = rememberPosterCardStyleUiState()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val provider = remember(providerId, logoPath) {
        val known = ProvidersRepository.cachedProvidersWithLogos().firstOrNull { it.id == providerId }
        StreamingProvider(id = providerId, name = providerName, logoPath = logoPath ?: known?.logoPath)
    }

    fun loadMore() {
        val current = state
        if (current.isLoading || !current.hasMore) return
        val key = Triple(isTv, sortName, reloadToken)
        state = current.copy(isLoading = true, failed = false)
        scope.launch {
            val result = runCatching {
                ProvidersRepository.discover(
                    providerId = providerId,
                    isTv = key.first,
                    sort = ProviderSort.entries.firstOrNull { it.name == key.second } ?: ProviderSort.Popular,
                    page = current.nextPage,
                    region = region,
                )
            }
            // Drop the result if the tab or sort changed while it was loading.
            if (key != Triple(isTv, sortName, reloadToken)) return@launch
            state = result.fold(
                onSuccess = { page ->
                    state.copy(
                        items = (state.items + page.items).distinctBy { it.stableKey() },
                        nextPage = current.nextPage + 1,
                        hasMore = page.hasMore,
                        isLoading = false,
                    )
                },
                onFailure = { state.copy(isLoading = false, failed = true) },
            )
        }
    }

    LaunchedEffect(providerId, isTv, sortName, reloadToken) {
        state = ProviderGridState()
        gridState.scrollToItem(0)
        loadMore()
    }

    LaunchedEffect(gridState, state.items.size, state.hasMore) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 8
        }
            .distinctUntilChanged()
            .collect { nearEnd -> if (nearEnd && state.items.isNotEmpty()) loadMore() }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        1f to MaterialTheme.colorScheme.background.copy(alpha = 0f),
                    ),
                ),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columns = remember(maxWidth) { catalogGridColumnsForWidth(maxWidth) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = statusTop + 56.dp,
                    end = 16.dp,
                    bottom = nuvioSafeBottomPadding(28.dp),
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "provider_header") {
                    ProviderHeader(
                        provider = provider,
                        region = region,
                        isTv = isTv,
                        sort = sort,
                        onTabChange = { tv -> if (tv != isTv) isTv = tv },
                        onSortChange = { next -> sortName = next.name },
                    )
                }
                items(
                    items = state.items.withDuplicateSafeLazyKeys { item -> item.stableKey() },
                    key = { item -> item.lazyKey },
                ) { keyedItem ->
                    val item = keyedItem.value
                    CatalogPosterTile(
                        item = item,
                        cornerRadiusDp = posterCardStyle.cornerRadiusDp,
                        hideLabels = posterCardStyle.hideLabelsEnabled,
                        isWatched = WatchingState.isPosterWatched(
                            watchedKeys = watchedUiState.watchedKeys,
                            item = item,
                            fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                        ),
                        onClick = { onOpenMeta(item) },
                    )
                }
                when {
                    state.isLoading -> item(span = { GridItemSpan(maxLineSpan) }, key = "provider_loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            NuvioLoadingIndicator(modifier = Modifier.size(28.dp))
                        }
                    }

                    state.failed -> item(span = { GridItemSpan(maxLineSpan) }, key = "provider_failed") {
                        HomeEmptyStateCard(
                            title = stringResource(Res.string.providers_load_failed, provider.name),
                            message = "",
                            actionLabel = stringResource(Res.string.action_retry),
                            onActionClick = {
                                if (state.items.isEmpty()) reloadToken += 1 else loadMore()
                            },
                        )
                    }

                    state.items.isEmpty() && !state.hasMore -> item(
                        span = { GridItemSpan(maxLineSpan) },
                        key = "provider_empty",
                    ) {
                        HomeEmptyStateCard(
                            title = stringResource(Res.string.providers_empty_title),
                            message = stringResource(Res.string.providers_empty_message),
                        )
                    }
                }
            }
        }

        NuvioBackButton(
            onClick = onBack,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 12.dp, top = 4.dp)
                .align(Alignment.TopStart),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            iconSize = 24.dp,
        )
    }
}

@Composable
private fun ProviderHeader(
    provider: StreamingProvider,
    region: String,
    isTv: Boolean,
    sort: ProviderSort,
    onTabChange: (Boolean) -> Unit,
    onSortChange: (ProviderSort) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ProviderLogo(provider = provider, size = 68.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.providers_streaming_on).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = provider.name,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.providers_region, region),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        ProviderTabs(isTv = isTv, onTabChange = onTabChange)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProviderSort.entries.forEach { option ->
                Chip(
                    label = stringResource(
                        when (option) {
                            ProviderSort.Popular -> Res.string.providers_sort_popular
                            ProviderSort.TopRated -> Res.string.providers_sort_top_rated
                            ProviderSort.Newest -> Res.string.providers_sort_newest
                        },
                    ),
                    selected = option == sort,
                    onClick = { onSortChange(option) },
                )
            }
        }
    }
}

@Composable
internal fun ProviderTabs(
    isTv: Boolean,
    onTabChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(false to Res.string.providers_tab_movies, true to Res.string.providers_tab_series).forEach { (tv, label) ->
            val selected = tv == isTv
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .then(if (isDesktop) {
                        Modifier.nuvioFocusBorder(shape).controllerFocusable(
                            id = "provider_media_type_$tv",
                            groupKey = "provider_media_type",
                            shape = shape,
                            onSelect = { onTabChange(tv) },
                        )
                    } else Modifier)
                    .clickable { onTabChange(tv) }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

private val desktopProviderInset = 36.dp

@Composable
internal fun DesktopProviderScreen(
    providerId: Int,
    providerName: String,
    logoPath: String?,
    onBack: () -> Unit,
    onOpenMeta: (MetaPreview) -> Unit,
    onPlayMeta: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    val provider = remember(providerId, providerName, logoPath) { StreamingProvider(providerId, providerName, logoPath) }
    val region = remember { deviceWatchRegion() }
    var isTv by rememberSaveable(providerId) { mutableStateOf(false) }
    var selectedTabManually by rememberSaveable(providerId) { mutableStateOf(false) }
    var popularMovies by remember(providerId, region) { mutableStateOf<Result<List<MetaPreview>>?>(null) }
    var popularShows by remember(providerId, region) { mutableStateOf<Result<List<MetaPreview>>?>(null) }
    var retry by remember(providerId, region) { mutableIntStateOf(0) }
    LaunchedEffect(providerId, region, retry) {
        coroutineScope {
            val movieRequest = async { loadPopularTitles(providerId, false, region) }
            val showRequest = async { loadPopularTitles(providerId, true, region) }
            popularMovies = movieRequest.await()
            popularShows = showRequest.await()
        }
        if (!selectedTabManually) {
            isTv = popularMovies?.getOrNull().isNullOrEmpty() && !popularShows?.getOrNull().isNullOrEmpty()
        }
    }
    val baseHeroItems = remember(popularMovies, popularShows) {
        (popularMovies?.getOrNull().orEmpty().filter { it.banner != null }.take(5) +
            popularShows?.getOrNull().orEmpty().filter { it.banner != null }.take(5))
            .distinctBy { it.stableKey() }
    }
    // Title logos (as on the Home carousel) instead of plain text titles.
    var heroLogos by remember(baseHeroItems) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(baseHeroItems) {
        heroLogos = kotlinx.coroutines.coroutineScope {
            baseHeroItems.filter { it.logo.isNullOrBlank() }.map { item ->
                async { item.id to ProvidersRepository.titleLogo(item.id, item.type != "movie") }
            }.mapNotNull { it.await().let { (k, v) -> v?.let { k to it } } }.toMap()
        }
    }
    val heroItems = remember(baseHeroItems, heroLogos) {
        baseHeroItems.map { item -> heroLogos[item.id]?.let { item.copy(logo = it) } ?: item }
    }
    val selected = if (isTv) popularShows else popularMovies
    val popular = selected?.getOrNull().orEmpty()
    val year = remember { CurrentDateProvider.todayIsoDate().take(4).toIntOrNull() }
    val recent = remember(popular, year) {
        if (year == null) emptyList()
        else popular.filter { (it.releaseInfo?.toIntOrNull() ?: 0) >= year - 1 }
    }
    val gems = remember(popular) {
        popular.filter { it.tmdbRating?.toDoubleOrNull()?.let { rating -> rating >= 6.0 && rating < 7.5 } == true }
    }

    var ambientHeroItem by remember { mutableStateOf<MetaPreview?>(null) }
    val brandColor = providerBrandFor(providerId).color
    // Texts here sit on dark artwork, not a Surface, so give them a light default colour.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val pageHeight = maxHeight
        com.nuvio.app.core.ui.HeroAmbientBackdrop(ambientHeroItem ?: heroItems.firstOrNull())
        // Provider's brand colour glows over the page top, like the website's provider page.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to brandColor.copy(alpha = 0.30f),
                    0.55f to Color.Transparent,
                ),
            ),
        )
        val listState = rememberLazyListState()
        val heroStretchState = com.nuvio.app.core.ui.rememberHeroStretchState(listState)
        LazyColumn(
            // Same scroll behaviour as Home: overscroll stretch + parallax driven by the list.
            modifier = Modifier.fillMaxSize().heroStretchOverscroll(heroStretchState)
                .then(RegisterControllerVerticalScroll(lazyListState = listState)),
            state = listState,
            contentPadding = PaddingValues(
                top = if (heroItems.isEmpty() && popularMovies != null && popularShows != null) topInset + 70.dp else 0.dp,
                bottom = 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val heroLoading = popularMovies == null || popularShows == null
            if (heroItems.isEmpty() && heroLoading) {
                // Same key and height as the carousel, so the header doesn't jump when it arrives.
                item(key = "hero") {
                    com.nuvio.app.features.home.components.HomeSkeletonHero(viewportHeight = pageHeight)
                }
            }
            if (heroItems.isNotEmpty()) {
                item(key = "hero") {
                    run {
                        com.nuvio.app.features.home.components.HomeHeroSection(
                            items = heroItems,
                            viewportHeight = pageHeight,
                            listState = listState,
                            stretchPx = { heroStretchState.stretchPx },
                            onItemClick = onOpenMeta,
                            onItemPlay = onPlayMeta,
                            focusGroup = "provider_hero_$providerId",
                            onActiveItemChange = { ambientHeroItem = it },
                        )
                    }
                }
            }
            item(key = "header") {
                // Compact identity bar like the website: square icon, small label, name, tabs on the right.
                val barShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = desktopProviderInset)
                        .clip(barShape)
                        .background(Color.Black.copy(alpha = 0.40f))
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to brandColor.copy(alpha = 0.28f),
                                0.6f to Color.Transparent,
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.10f), barShape)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        ProviderBrandArt(
                            provider,
                            provider.logoUrl,
                            Modifier.size(72.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(Res.string.providers_streaming_on).uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.45f),
                                letterSpacing = 1.8.sp,
                            )
                            Text(
                                providerName,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(Res.string.providers_region, region),
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.5f),
                            )
                        }
                    }
                    ProviderTabs(isTv = isTv, onTabChange = {
                        selectedTabManually = true
                        isTv = it
                    })
                }
            }
            item(key = "top-ten-$isTv") {
                when {
                    selected == null -> Box(
                        Modifier.fillMaxWidth().height(110.dp),
                        contentAlignment = Alignment.Center,
                    ) { NuvioLoadingIndicator(modifier = Modifier.size(28.dp)) }
                    selected.isFailure -> Box(Modifier.padding(horizontal = desktopProviderInset)) {
                        HomeEmptyStateCard(
                            title = stringResource(Res.string.providers_load_failed, provider.name),
                            message = stringResource(Res.string.providers_sort_popular),
                            actionLabel = stringResource(Res.string.action_retry),
                            onActionClick = {
                                if (isTv) popularShows = null else popularMovies = null
                                retry++
                            },
                        )
                    }
                    popular.isEmpty() -> Text(
                        stringResource(Res.string.providers_empty_title),
                        modifier = Modifier.padding(horizontal = desktopProviderInset),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> ProviderPosterRow("Top 10 on $providerName", popular.take(10), onOpenMeta, onPlayMeta)
                }
            }
            listOf(ProviderSort.Newest, ProviderSort.TopRated).forEach { sort ->
                item(key = "${sort.name}-$isTv") {
                    key(providerId, isTv, sort) {
                        ProviderCarousel(provider, sort, isTv, region, onOpenMeta, onPlayMeta)
                    }
                }
            }
            if (year != null && recent.size >= 4) {
                item(key = "recent-$isTv") {
                    ProviderPosterRow("$year releases", recent, onOpenMeta, onPlayMeta)
                }
            }
            if (gems.size >= 5) {
                item(key = "gems-$isTv") {
                    ProviderPosterRow("Hidden gems", gems, onOpenMeta, onPlayMeta)
                }
            }
        }
        NuvioBackButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = topInset + 14.dp)
                .controllerFocusable(id = "provider_detail_back_$providerId", shape = CircleShape, onSelect = onBack),
        )
    }
    }
}

private suspend fun loadPopularTitles(providerId: Int, isTv: Boolean, region: String): Result<List<MetaPreview>> =
    try {
        Result.success(ProvidersRepository.discover(providerId, isTv, ProviderSort.Popular, 1, region).items)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

@Composable
private fun ProviderPosterRow(
    title: String,
    entries: List<MetaPreview>,
    onOpenMeta: (MetaPreview) -> Unit,
    onPlayMeta: (MetaPreview) -> Unit,
    state: LazyListState = rememberLazyListState(),
) {
    NuvioShelfSection(
        title = title,
        entries = entries,
        headerHorizontalPadding = desktopProviderInset,
        rowContentPadding = PaddingValues(horizontal = desktopProviderInset),
        key = { it.stableKey() },
        state = state,
    ) { item ->
        // Exactly like a Home catalog row: same card, same style settings, no extra play button.
        HomePosterCard(
            item = item,
            useLandscapeBackdropMode = com.nuvio.app.core.ui.rememberPosterCardStyleUiState().catalogLandscapeModeEnabled,
            onClick = { onOpenMeta(item) },
        )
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

    val title = when (sort) {
        ProviderSort.Popular -> stringResource(Res.string.providers_sort_popular)
        ProviderSort.TopRated -> "Best of ${provider.name}"
        ProviderSort.Newest -> "New on ${provider.name}"
    }
    if (entries.isNotEmpty()) {
        ProviderPosterRow(title, entries, onOpenMeta, onPlayMeta, state = rowState)
    }
    when {
        failed -> Box(Modifier.padding(horizontal = desktopProviderInset)) {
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
            modifier = Modifier.padding(horizontal = desktopProviderInset),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
