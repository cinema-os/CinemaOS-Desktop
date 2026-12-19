package com.nuvio.app.features.search

import com.nuvio.app.core.ui.landscapePosterWidth
import com.nuvio.app.core.ui.desktopCatalogShelfPosterBaseWidthDp
import com.nuvio.app.controller.RegisterControllerHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import com.nuvio.app.core.ui.CubesBackground
import com.nuvio.app.core.ui.cubesPointer
import com.nuvio.app.core.ui.rememberCubesState
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.core.ui.nuvioFocusBorder
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.stableKey
import kotlinx.coroutines.CancellationException
import nuvio.composeapp.generated.resources.home_hero_trending
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.ControllerManager
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.network.NetworkCondition
import com.nuvio.app.core.network.NetworkStatusRepository
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.NuvioScreen
import com.nuvio.app.core.ui.NuvioNetworkOfflineCard
import com.nuvio.app.core.ui.NuvioScreenHeader
import com.nuvio.app.core.ui.nuvioConsumePointerEvents
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.core.ui.withDuplicateSafeLazyKeys
import com.nuvio.app.core.ui.ScreenActivityEffect
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.firstEnabledManifestError
import com.nuvio.app.features.addons.hasPendingEnabledManifests
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.buildAddonCatalogRefreshSignature
import com.nuvio.app.features.home.components.HomeCatalogRowSection
import com.nuvio.app.features.home.components.HomeEmptyStateCard
import com.nuvio.app.features.home.components.homeSectionHorizontalPaddingForWidth
import com.nuvio.app.features.home.components.HomeSkeletonRow
import com.nuvio.app.features.home.components.PosterGridSkeletonRow
import com.nuvio.app.core.ui.posterGridColumnCountForCatalogWidth
import com.nuvio.app.features.home.components.posterGridColumnCountForWidth
import com.nuvio.app.isDesktop
import com.nuvio.app.features.watched.WatchedRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_retry
import nuvio.composeapp.generated.resources.compose_nav_search
import nuvio.composeapp.generated.resources.home_empty_no_sources_title
import nuvio.composeapp.generated.resources.search_empty_no_sources_message
import nuvio.composeapp.generated.resources.compose_search_clear
import nuvio.composeapp.generated.resources.compose_search_empty_failed_message
import nuvio.composeapp.generated.resources.compose_search_empty_failed_title
import nuvio.composeapp.generated.resources.compose_search_empty_no_results_message
import nuvio.composeapp.generated.resources.compose_search_empty_no_results_title
import nuvio.composeapp.generated.resources.compose_search_empty_no_search_catalogs_message
import nuvio.composeapp.generated.resources.compose_search_empty_no_search_catalogs_title
import nuvio.composeapp.generated.resources.compose_search_placeholder
import nuvio.composeapp.generated.resources.compose_search_recent_searches
import nuvio.composeapp.generated.resources.compose_search_remove_recent_search
import nuvio.composeapp.generated.resources.search_keyboard_hint
import org.jetbrains.compose.resources.stringResource

@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    topChromePadding: Dp? = null,
    listState: LazyListState = rememberLazyListState(),
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    onPersonClick: ((SearchPersonResult) -> Unit)? = null,
    searchFocusRequestCount: Int = 0,
    scrollToTopRequests: Flow<Unit> = emptyFlow(),
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }

    ScreenActivityEffect(listState) { screenActive ->
        if (!screenActive) {
            isSearchFocused = false
            focusRequester.freeFocus()
            listState.stopScroll()
        }
    }

    var handledFocusRequests by rememberSaveable { mutableStateOf(0) }
    ScreenActivityEffect(searchFocusRequestCount) { screenActive ->
        if (screenActive && (isDesktop || searchFocusRequestCount > 0)) {
            val fresh = searchFocusRequestCount > handledFocusRequests
            handledFocusRequests = searchFocusRequestCount
            if (isDesktop || fresh || !ControllerManager.isNavigationActive.value) {
                focusRequester.requestFocus()
            }
        }
    }

    LaunchedEffect(Unit) {
        AddonRepository.initialize()
        WatchedRepository.ensureLoaded()
        SearchHistoryRepository.ensureLoaded()
    }

    val addonsUiState by AddonRepository.uiState.collectAsStateWithLifecycle()
    val uiState by SearchRepository.uiState.collectAsStateWithLifecycle()
    val discoverUiState by SearchRepository.discoverUiState.collectAsStateWithLifecycle()
    val homeCatalogSettingsUiState by remember {
        HomeCatalogSettingsRepository.snapshot()
        HomeCatalogSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val recentSearches by SearchHistoryRepository.uiState.collectAsStateWithLifecycle()
    val watchedUiState by WatchedRepository.uiState.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val networkStatusUiState by NetworkStatusRepository.uiState.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var lastRequestedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var observedOfflineState by remember { mutableStateOf(false) }
    val cubes = if (isDesktop) rememberCubesState() else null
    var trending by remember { mutableStateOf(emptyList<MetaPreview>()) }
    var desktopTab by rememberSaveable { mutableStateOf(DesktopSearchTab.All) }
    var people by remember { mutableStateOf(emptyList<SearchPersonResult>()) }
    val desktopGroups = remember(uiState.sections) {
        if (isDesktop) groupDesktopSearchResults(uiState.sections) else DesktopSearchGroups()
    }
    ScreenActivityEffect(query.isBlank()) { active ->
        if (isDesktop && active && query.isBlank() && trending.isEmpty()) {
            trending = try {
                TmdbDiscoverService.trending()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val canClearSearch = isDesktop && LocalScreenActive.current && query.isNotEmpty()
    if (canClearSearch) {
        RegisterControllerHandler(key = "search_clear_query", onBack = {
            query = ""
            focusRequester.requestFocus()
            true
        })
    }
    PlatformBackHandler(enabled = canClearSearch) {
        query = ""
        focusRequester.requestFocus()
    }


    ScreenActivityEffect(scrollToTopRequests) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        scrollToTopRequests.collect {
            listState.animateScrollToItem(0)
        }
    }

    val addonRefreshKey = remember(addonsUiState.addons) {
        buildAddonCatalogRefreshSignature(addonsUiState.addons)
    }
    val addonManifestsLoading = addonsUiState.addons.hasPendingEnabledManifests()

    ScreenActivityEffect(addonRefreshKey, homeCatalogSettingsUiState.hideUnreleasedContent) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        SearchRepository.refreshDiscover(addonsUiState.addons)
    }

    ScreenActivityEffect(query, addonRefreshKey, homeCatalogSettingsUiState.hideUnreleasedContent) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) {
            lastRequestedQuery = null
            SearchRepository.clear()
        } else {
            delay(350)
            lastRequestedQuery = normalizedQuery
            SearchRepository.search(
                query = normalizedQuery,
                addons = addonsUiState.addons,
            )
        }
    }

    ScreenActivityEffect(query) { screenActive ->
        if (!isDesktop || !screenActive) return@ScreenActivityEffect
        val normalizedQuery = query.trim()
        desktopTab = DesktopSearchTab.All
        if (normalizedQuery.length < 2) {
            people = emptyList()
            return@ScreenActivityEffect
        }
        delay(450)
        people = try {
            TmdbDiscoverService.searchPeople(normalizedQuery)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
    }

    ScreenActivityEffect(listState, query, discoverUiState.canLoadMore, discoverUiState.isLoading) { screenActive ->
        if (!screenActive || query.isNotBlank()) return@ScreenActivityEffect

        snapshotFlow { listState.layoutInfo }
            .map { layoutInfo ->
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layoutInfo.totalItemsCount - 4
            }
            .distinctUntilChanged()
            .filter { it && discoverUiState.canLoadMore && !discoverUiState.isLoading }
            .collect {
                SearchRepository.loadMoreDiscover()
            }
    }

    ScreenActivityEffect(query, lastRequestedQuery, uiState.isLoading, uiState.sections) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) return@ScreenActivityEffect
        if (lastRequestedQuery != normalizedQuery) return@ScreenActivityEffect
        if (uiState.isLoading || uiState.sections.isEmpty()) return@ScreenActivityEffect
        SearchHistoryRepository.recordSearch(normalizedQuery)
    }

    ScreenActivityEffect(networkStatusUiState.condition, query, addonRefreshKey) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        when (networkStatusUiState.condition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> {
                observedOfflineState = true
            }

            NetworkCondition.Online -> {
                if (!observedOfflineState) return@ScreenActivityEffect
                observedOfflineState = false

                val normalizedQuery = query.trim()
                if (normalizedQuery.isBlank()) {
                    SearchRepository.refreshDiscover(
                        addons = addonsUiState.addons,
                        forceRefresh = true,
                    )
                } else {
                    SearchRepository.search(
                        query = normalizedQuery,
                        addons = addonsUiState.addons,
                        forceRefresh = true,
                    )
                }
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val posterCardStyle = rememberPosterCardStyleUiState()
        val discoverColumns = remember(maxWidth, posterCardStyle.widthDp, posterCardStyle.catalogLandscapeModeEnabled) {
            if (isDesktop) {
                if (posterCardStyle.catalogLandscapeModeEnabled) {
                    val card = landscapePosterWidth(desktopCatalogShelfPosterBaseWidthDp(posterCardStyle.widthDp))
                    ((maxWidth.value - 20f) / (card.value + 12f)).toInt().coerceAtLeast(1)
                } else {
                    posterGridColumnCountForCatalogWidth(
                        screenWidth = maxWidth,
                        basePosterWidthDp = posterCardStyle.widthDp,
                    )
                }
            } else {
                posterGridColumnCountForWidth(maxWidth)
            }
        }
        val homeSectionPadding = remember(maxWidth) {
            homeSectionHorizontalPaddingForWidth(maxWidth.value)
        }
        // Discover has its own large page header below the search field, so the sticky title stays "Search".
        val headerTitle = stringResource(Res.string.compose_nav_search)

        val colors = MaterialTheme.colorScheme
        MaterialTheme(colorScheme = if (isDesktop) colors.copy(
            onBackground = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = Color.White,
        ) else colors) {
            NuvioScreen(
                horizontalPadding = 0.dp,
                topPadding = if (topChromePadding != null) 0.dp else null,
                listState = listState,
                modifier = Modifier.fillMaxSize().then(if (cubes != null) Modifier.cubesPointer(cubes) else Modifier),
                backdrop = if (cubes != null) ({ CubesBackground(cubes) }) else null,
            ) {
            stickyHeader {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(MaterialTheme.colorScheme.background)
                            .nuvioConsumePointerEvents(),
                    )
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        NuvioScreenHeader(
                            title = headerTitle,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            topPadding = topChromePadding,
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                        androidx.compose.foundation.layout.Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            if (isDesktop) {
                                DesktopSearchField(
                                    query = query,
                                    onQueryChange = { query = it },
                                    onDown = { focusManager.moveFocus(FocusDirection.Down) },
                                    onSubmit = {
                                        val submitted = query.trim()
                                        if (submitted.isNotBlank()) {
                                            SearchHistoryRepository.recordSearch(submitted)
                                            focusManager.moveFocus(FocusDirection.Down)
                                        }
                                    },
                                    modifier = Modifier.focusRequester(focusRequester)
                                        .controllerFocusable(
                                            id = "desktop_search",
                                            shape = CircleShape,
                                            isTextInput = true,
                                            onSelect = { focusRequester.requestFocus() },
                                        ),
                                )
                            } else NuvioInputField(
                                value = query,
                                onValueChange = {
                                    focusRequester.captureFocus()
                                    query = it
                                },
                                placeholder = stringResource(Res.string.compose_search_placeholder),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                                shape = RoundedCornerShape(NuvioTokens.Radius.xl),
                                modifier = Modifier
                                    .focusRequester(focusRequester)
                                    .controllerFocusable(
                                        id = "search_input_field",
                                        zone = ControllerFocusZone.Content,
                                        groupKey = "search_header",
                                        isTextInput = true,
                                        selectLabel = "Search",
                                        onSelect = { focusRequester.requestFocus() },
                                    )
                                    .onFocusChanged {
                                        isSearchFocused = it.isFocused
                                        if (query.isNotBlank()) focusRequester.captureFocus()
                                    },
                                trailingContent = if (query.isNotBlank()) {
                                    {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(Res.string.compose_search_clear),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        if (isDesktop && query.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.search_keyboard_hint),
                                modifier = Modifier.padding(start = 34.dp, end = 16.dp, top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(14.dp))
                    }
                }
            }

            if (query.isBlank()) {
                if ((isDesktop || isSearchFocused) && recentSearches.isNotEmpty()) {
                    if (!isDesktop) focusRequester.captureFocus()
                    item(key = "recent_searches") {
                        SearchRecentSection(
                            recentSearches = recentSearches,
                            onSearchPress = { recentQuery -> query = recentQuery },
                            onRemoveSearch = SearchHistoryRepository::removeSearch,
                        )
                    }
                }
                    if (isDesktop && trending.isNotEmpty()) {
                        item(key = "search_trending") {
                            NuvioShelfSection(
                                title = stringResource(Res.string.home_hero_trending),
                                entries = trending,
                                key = { it.stableKey() },
                                headerHorizontalPadding = homeSectionPadding,
                                rowContentPadding = PaddingValues(horizontal = homeSectionPadding),
                            ) { item ->
                                HomePosterCard(
                                    item = item,
                                    onClick = onPosterClick?.let { { it(item) } },
                                    onLongClick = onPosterLongClick?.let { { it(item) } },
                                )
                            }
                        }
                    }
                    discoverContent(
                        state = discoverUiState,
                        isSourceLoading = addonManifestsLoading,
                        columns = discoverColumns,
                        networkCondition = networkStatusUiState.condition,
                        onTypeSelected = SearchRepository::selectDiscoverType,
                        onCatalogSelected = SearchRepository::selectDiscoverCatalog,
                        onGenreSelected = SearchRepository::selectDiscoverGenre,
                        onFiltersChange = SearchRepository::updateDiscoverFilters,
                        onClearFilters = SearchRepository::clearDiscoverFilters,
                        onRetry = {
                            NetworkStatusRepository.requestRefresh(force = true)
                            if (addonsUiState.addons.firstEnabledManifestError() != null) {
                                AddonRepository.refreshAll()
                            } else {
                                SearchRepository.refreshDiscover(
                                    addons = addonsUiState.addons,
                                    forceRefresh = true,
                                )
                            }
                        },
                        watchedKeys = watchedUiState.watchedKeys,
                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                        onPosterClick = onPosterClick,
                        onPosterLongClick = onPosterLongClick,
                    )
                } else {
                    val normalizedQuery = query.trim()
                    val isWaitingForSearch = normalizedQuery.isNotBlank() && lastRequestedQuery != normalizedQuery
                    when {
                        isWaitingForSearch -> {
                            items(if (isDesktop) 3 else 2) {
                                if (isDesktop) {
                                    PosterGridSkeletonRow(
                                        columns = discoverColumns,
                                        modifier = Modifier.padding(horizontal = homeSectionPadding, vertical = 6.dp),
                                    )
                                } else {
                                    HomeSkeletonRow(
                                        horizontalPadding = homeSectionPadding,
                                    )
                                }
                            }
                        }

                        (uiState.isLoading || addonManifestsLoading) && uiState.sections.isEmpty() -> {
                            items(if (isDesktop) 3 else 2) {
                                if (isDesktop) {
                                    PosterGridSkeletonRow(
                                        columns = discoverColumns,
                                        modifier = Modifier.padding(horizontal = homeSectionPadding, vertical = 6.dp),
                                    )
                                } else {
                                    HomeSkeletonRow(
                                        horizontalPadding = homeSectionPadding,
                                    )
                                }
                            }
                        }

                        uiState.sections.isEmpty() && !(isDesktop && people.isNotEmpty()) -> {
                            item {
                                SearchEmptyStateCard(
                                    reason = uiState.emptyStateReason,
                                    errorMessage = uiState.errorMessage,
                                    networkCondition = networkStatusUiState.condition,
                                    onRetry = {
                                        if (normalizedQuery.isNotBlank()) {
                                            NetworkStatusRepository.requestRefresh(force = true)
                                            if (addonsUiState.addons.firstEnabledManifestError() != null) {
                                                AddonRepository.refreshAll()
                                            } else {
                                                SearchRepository.search(
                                                    query = normalizedQuery,
                                                    addons = addonsUiState.addons,
                                                    forceRefresh = true,
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = homeSectionPadding),
                                )
                            }
                        }

                        isDesktop && (desktopGroups.titleCount > 0 || people.isNotEmpty()) -> {
                            desktopSearchResults(
                                query = normalizedQuery,
                                groups = desktopGroups,
                                people = people,
                                selectedTab = desktopTab,
                                onTabSelected = { tab ->
                                    desktopTab = tab
                                    focusManager.clearFocus()
                                },
                                columns = discoverColumns,
                                isLoading = uiState.isLoading,
                                horizontalPadding = homeSectionPadding,
                                watchedKeys = watchedUiState.watchedKeys,
                                fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                onPosterClick = onPosterClick,
                                onPosterLongClick = onPosterLongClick,
                                onPersonClick = onPersonClick,
                            )
                        }

                        else -> {
                            items(
                                items = uiState.sections.withDuplicateSafeLazyKeys { section -> section.key },
                                key = { section -> section.lazyKey },
                            ) { keyedSection ->
                                val section = keyedSection.value
                                HomeCatalogRowSection(
                                    section = section,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                    watchedKeys = watchedUiState.watchedKeys,
                                    fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                    onPosterClick = onPosterClick,
                                    onPosterLongClick = onPosterLongClick,
                                )
                            }
                            if (uiState.isLoading) {
                                item(key = "search_loading_more") {
                                    HomeSkeletonRow(
                                        horizontalPadding = homeSectionPadding,
                                    )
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
private fun DesktopSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onDown: () -> Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val placeholder = stringResource(Res.string.compose_search_placeholder)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White, textDirection = TextDirection.Content),
        cursorBrush = SolidColor(Color.White),
        modifier = modifier.widthIn(max = 740.dp).fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> onDown()
                    Key.Enter, Key.NumPadEnter -> {
                        onSubmit()
                        true
                    }
                    Key.Escape -> if (query.isNotEmpty()) {
                        onQueryChange("")
                        true
                    } else {
                        false
                    }
                    else -> false
                }
            }
            .semantics { contentDescription = placeholder },
        decorationBox = { input ->
            Row(
                Modifier.height(52.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = if (focused) 0.16f else 0.08f))
                    .border(1.dp, if (focused) Color.White else Color.Transparent, CircleShape)
                    .padding(start = 18.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color.White)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(placeholder, color = Color.White)
                    input()
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.nuvioFocusBorder(CircleShape)
                            .controllerFocusable(id = "desktop_search_clear", shape = CircleShape, onSelect = { onQueryChange("") }),
                    ) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.compose_search_clear), tint = Color.White)
                    }
                }
            }
        },
    )
}

@Composable
private fun SearchEmptyStateCard(
    reason: SearchEmptyStateReason?,
    errorMessage: String?,
    networkCondition: NetworkCondition,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (
        reason == SearchEmptyStateReason.RequestFailed &&
        (networkCondition == NetworkCondition.NoInternet || networkCondition == NetworkCondition.ServersUnreachable)
    ) {
        NuvioNetworkOfflineCard(
            condition = networkCondition,
            modifier = modifier,
            onRetry = onRetry,
        )
        return
    }

    val title: String
    val message: String

    when (reason) {
        SearchEmptyStateReason.NoActiveAddons -> {
            title = stringResource(Res.string.home_empty_no_sources_title)
            message = stringResource(Res.string.search_empty_no_sources_message)
        }

        SearchEmptyStateReason.NoSearchCatalogs -> {
            title = stringResource(Res.string.compose_search_empty_no_search_catalogs_title)
            message = stringResource(Res.string.compose_search_empty_no_search_catalogs_message)
        }

        SearchEmptyStateReason.RequestFailed -> {
            title = stringResource(Res.string.compose_search_empty_failed_title)
            message = errorMessage ?: stringResource(Res.string.compose_search_empty_failed_message)
        }

        SearchEmptyStateReason.NoResults, null -> {
            title = stringResource(Res.string.compose_search_empty_no_results_title)
            message = stringResource(Res.string.compose_search_empty_no_results_message)
        }
    }

    HomeEmptyStateCard(
        modifier = modifier,
        title = title,
        message = message,
        actionLabel = if (reason == SearchEmptyStateReason.RequestFailed) {
            stringResource(Res.string.action_retry)
        } else {
            null
        },
        onActionClick = if (reason == SearchEmptyStateReason.RequestFailed) onRetry else null,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchRecentSection(
    recentSearches: List<String>,
    onSearchPress: (String) -> Unit,
    onRemoveSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.compose_search_recent_searches),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (isDesktop) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                recentSearches.forEach { recentQuery ->
                    Row(
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            recentQuery,
                            modifier = Modifier.nuvioFocusBorder(CircleShape)
                                .controllerFocusable(id = "desktop_recent_$recentQuery", groupKey = "desktop_recent_searches", shape = CircleShape, onSelect = { onSearchPress(recentQuery) })
                                .clickable { onSearchPress(recentQuery) }.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                            color = Color.White,
                        )
                        IconButton(
                            onClick = { onRemoveSearch(recentQuery) },
                            modifier = Modifier.nuvioFocusBorder(CircleShape)
                                .controllerFocusable(id = "desktop_recent_remove_$recentQuery", groupKey = "desktop_recent_searches", shape = CircleShape, onSelect = { onRemoveSearch(recentQuery) }),
                        ) {
                            Icon(Icons.Rounded.Close, stringResource(Res.string.compose_search_remove_recent_search), tint = Color.White)
                        }
                    }
                }
            }
        } else {
            recentSearches.forEach { recentQuery ->
                SearchRecentRow(
                    query = recentQuery,
                    onSearchPress = { onSearchPress(recentQuery) },
                    onRemovePress = { onRemoveSearch(recentQuery) },
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
internal fun SearchRecentRow(
    query: String,
    onSearchPress: () -> Unit,
    onRemovePress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSearchPress)
            .padding(vertical = 2.dp)
            .background(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = query,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onRemovePress) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(Res.string.compose_search_remove_recent_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
