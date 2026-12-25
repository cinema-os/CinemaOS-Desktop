package com.nuvio.app

import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.RegisterControllerHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.rounded.GridView
import nuvio.composeapp.generated.resources.calendar_my_shows_shortcut
import nuvio.composeapp.generated.resources.calendar_title
import nuvio.composeapp.generated.resources.providers_row_title
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.withFrameNanos
import com.nuvio.app.controller.ControllerManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.core.ui.LocalNuvioNavBarScrollState
import com.nuvio.app.core.ui.NuvioNavBarScrollState
import com.nuvio.app.core.ui.NuvioClassicNavigationBar
import com.nuvio.app.core.ui.DesktopNavigationBar
import com.nuvio.app.core.ui.DesktopBrowseMenu
import com.nuvio.app.core.ui.FloatingNavigationBar
import com.nuvio.app.core.ui.FloatingNavigationItem
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.rememberNuvioNavBarScrollState
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileSwitcherTab
import com.nuvio.app.features.providers.DesktopProviderScreen
import com.nuvio.app.features.providers.ProvidersDirectory
import com.nuvio.app.features.providers.StreamingProvider
import com.nuvio.app.features.providers.StreamingProviderSaver
import com.nuvio.app.features.providers.rememberProviderTitleAction
import com.nuvio.app.features.settings.DesktopNavigationLayout
import com.nuvio.app.features.settings.NavBarStyle
import com.nuvio.app.features.settings.ThemeSettingsRepository
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_nav_anime
import nuvio.composeapp.generated.resources.nav_browse
import nuvio.composeapp.generated.resources.compose_nav_home
import nuvio.composeapp.generated.resources.compose_nav_library
import nuvio.composeapp.generated.resources.compose_nav_sports
import nuvio.composeapp.generated.resources.music_title
import nuvio.composeapp.generated.resources.compose_nav_profile
import nuvio.composeapp.generated.resources.compose_nav_search
import nuvio.composeapp.generated.resources.compose_nav_settings
import nuvio.composeapp.generated.resources.sidebar_anime
import nuvio.composeapp.generated.resources.sidebar_library
import nuvio.composeapp.generated.resources.sidebar_search
import org.jetbrains.compose.resources.stringResource
@Composable
internal fun MainTabsDestination(
    selectedTab: AppScreenTab,
    initialHomeReady: Boolean,
    rootRouteActive: Boolean,
    useTabletFloatingTabBar: Boolean,
    useNativeNavigation: Boolean,
    useNativeTabBar: Boolean,
    liquidGlassNativeTabBarSupported: Boolean,
    liquidGlassNativeTabBarEnabled: Boolean,
    desktopNavigationLayout: DesktopNavigationLayout,
    requests: AppTabRequests,
    state: AppTabState,
    actions: (isTabletLayout: Boolean) -> AppTabActions,
    onBack: () -> Unit,
    onTabSelected: (AppScreenTab) -> Unit,
    onProfileSelected: (NuvioProfile) -> Unit,
    onAddProfileRequested: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val isTabletLayout = useTabletFloatingTabBar || screenWidth >= 768.dp
        val baseActions = remember(actions, isTabletLayout) { actions(isTabletLayout) }
        var showProviders by rememberSaveable(state.profileId) { mutableStateOf(false) }
        var provider by rememberSaveable(state.profileId, stateSaver = StreamingProviderSaver) {
            mutableStateOf<StreamingProvider?>(null)
        }
        val providerPageState = rememberSaveableStateHolder()
        val providerPageOpen = isDesktop && (showProviders || provider != null)
        val backFromProviders = {
            if (provider != null) provider = null else showProviders = false
        }
        val selectTab: (AppScreenTab) -> Unit = { tab ->
            showProviders = false
            provider = null
            onTabSelected(tab)
        }
        val tabActions = remember(baseActions, state.profileId) {
            if (isDesktop) {
                baseActions.copy(
                    onProvidersClick = {
                        showProviders = true
                        provider = null
                    },
                    onProviderClick = { provider = it },
                )
            } else baseActions
        }
        val showMyShowsCalendar by ThemeSettingsRepository.showMyShowsCalendar.collectAsStateWithLifecycle()
        val hiddenPages by ThemeSettingsRepository.hiddenNavigationPages.collectAsStateWithLifecycle()
        val useNativeBottomTabs = hiddenPages.isEmpty() && if (useNativeNavigation) {
            useNativeTabBar
        } else {
            liquidGlassNativeTabBarSupported && liquidGlassNativeTabBarEnabled && initialHomeReady
        }
        val useDesktopSidebar = isDesktop &&
            isTabletLayout &&
            !useNativeBottomTabs &&
            !providerPageOpen &&
            desktopNavigationLayout == DesktopNavigationLayout.Sidebar
        val useDesktopTopBar = isDesktop && !useNativeBottomTabs && !useDesktopSidebar
        val useFloatingTopBar = !isDesktop && isTabletLayout && !useNativeBottomTabs
        val topChromePadding = if (useFloatingTopBar || useDesktopTopBar) {
            val statusBarPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            if (useDesktopTopBar) {
                statusBarPadding + 48.dp + 64.dp
            } else {
                max(statusBarPadding + 24.dp, 48.dp) + 64.dp
            }
        } else {
            null
        }
        val tabsRouteActiveState = rememberUpdatedState(rootRouteActive && !providerPageOpen)
        val navBarScrollState = rememberNuvioNavBarScrollState()
        LaunchedEffect(selectedTab) {
            navBarScrollState.switchToTab(selectedTab)
        }
        val navBarHazeState = rememberHazeState()
        val navBarStyleSetting by remember { ThemeSettingsRepository.navBarStyle }.collectAsStateWithLifecycle()
        val homeCatalogSettingsUiState by remember { HomeCatalogSettingsRepository.uiState }.collectAsStateWithLifecycle()

        val isSidebarAlwaysExpanded = useDesktopSidebar && navBarStyleSetting == NavBarStyle.EXPANDED
        val contentStartPadding = if (useDesktopSidebar) {
            if (isSidebarAlwaysExpanded) DesktopSidebarExpandedWidth else DesktopSidebarCollapsedWidth
        } else {
            0.dp
        }
        val solidNavigationBar by ThemeSettingsRepository.solidNavigationBar.collectAsStateWithLifecycle()
        val navBarGlowEnabled by ThemeSettingsRepository.navBarGlowEnabled.collectAsStateWithLifecycle()
        var isTopProfileSwitcherOpen by remember { mutableStateOf(false) }
        var browseOpen by remember(rootRouteActive, useDesktopTopBar) { mutableStateOf(false) }
        var restoreBrowseFocus by remember { mutableStateOf(false) }
        LaunchedEffect(restoreBrowseFocus, browseOpen) {
            if (restoreBrowseFocus && !browseOpen) {
                withFrameNanos { }
                ControllerFocusEngine.focusNodeById("top_nav_browse", triggerScroll = false)
                restoreBrowseFocus = false
            }
        }
        PlatformBackHandler(
            enabled = rootRouteActive && (!isDesktop || (providerPageOpen && !browseOpen && !isTopProfileSwitcherOpen)),
            onBack = if (isDesktop) backFromProviders else onBack,
        )
        if (rootRouteActive && providerPageOpen) {
            RegisterControllerHandler(key = "providers_back", onBack = {
                backFromProviders()
                true
            })
        }
        LaunchedEffect(rootRouteActive, selectedTab, providerPageOpen, provider?.id) {
            if (isDesktop && rootRouteActive) {
                ControllerFocusEngine.isHomeTabActive = !providerPageOpen && selectedTab == AppScreenTab.Home
                val key = when {
                    provider != null -> "Provider:${provider?.id}:$selectedTab"
                    providerPageOpen -> "Providers:$selectedTab"
                    else -> "TabsRoute:$selectedTab"
                }
                ControllerFocusEngine.onRouteOrTabChanged(key)
            }
        }
        val needsFloatingNavigationItems = useDesktopTopBar ||
            (isTabletLayout && !useNativeBottomTabs && !isDesktop) ||
            (!isDesktop && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting != NavBarStyle.CLASSIC)
        val floatingNavigationItems = if (needsFloatingNavigationItems) {
            buildList {
                add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Home,
                    onClick = { selectTab(AppScreenTab.Home) },
                    icon = Icons.Filled.Home,
                    label = stringResource(Res.string.compose_nav_home),
                ))
                if (!useDesktopTopBar || "Anime" !in hiddenPages) add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Anime,
                    onClick = { selectTab(AppScreenTab.Anime) },
                    drawable = Res.drawable.sidebar_anime,
                    label = stringResource(Res.string.compose_nav_anime),
                ))
                if (!useDesktopTopBar || "Search" !in hiddenPages) add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Search,
                    onClick = { selectTab(AppScreenTab.Search) },
                    drawable = Res.drawable.sidebar_search,
                    label = stringResource(Res.string.compose_nav_search),
                ))
                if (!useDesktopTopBar || "Library" !in hiddenPages) add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Library,
                    onClick = { selectTab(AppScreenTab.Library) },
                    drawable = Res.drawable.sidebar_library,
                    label = stringResource(Res.string.compose_nav_library),
                ))
                if (useDesktopTopBar && "Sports" !in hiddenPages) add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Sports,
                    onClick = { selectTab(AppScreenTab.Sports) },
                    icon = Icons.Filled.Sensors,
                    label = stringResource(Res.string.compose_nav_sports),
                ))
                if (useDesktopTopBar && "Music" !in hiddenPages) add(FloatingNavigationItem(
                    selected = false,
                    onClick = { tabActions.onMusicClick() },
                    icon = Icons.Filled.MusicNote,
                    label = stringResource(Res.string.music_title),
                ))
                if (useDesktopTopBar) {
                    val providersLabel = stringResource(Res.string.providers_row_title)
                    val calendarLabel = stringResource(Res.string.calendar_title)
                    add(
                        FloatingNavigationItem(
                            label = stringResource(Res.string.nav_browse),
                            selected = browseOpen || providerPageOpen,
                            onClick = { browseOpen = !browseOpen },
                            icon = Icons.Rounded.GridView,
                            content = {
                                DesktopBrowseMenu(
                                    expanded = browseOpen,
                                    onOpen = { browseOpen = true },
                                    onDismiss = { browseOpen = false },
                                    onCancel = {
                                        restoreBrowseFocus = ControllerManager.isNavigationActive.value
                                        browseOpen = false
                                    },
                                    solid = solidNavigationBar,
                                    providersLabel = providersLabel,
                                    calendarLabel = calendarLabel,
                                    myShowsLabel = if (showMyShowsCalendar) stringResource(Res.string.calendar_my_shows_shortcut) else null,
                                    onMyShowsClick = tabActions.onMyShowsCalendarClick,
                                    onProvidersClick = { tabActions.onProvidersClick?.invoke() },
                                    onCalendarClick = tabActions.onCalendarClick,
                                )
                            },
                        ),
                    )
                }
                add(FloatingNavigationItem(
                    selected = !providerPageOpen && selectedTab == AppScreenTab.Settings,
                    onClick = { selectTab(AppScreenTab.Settings) },
                    label = stringResource(if (isDesktop) Res.string.compose_nav_settings else Res.string.compose_nav_profile),
                    content = { onClick ->
                        ProfileSwitcherTab(
                            selected = !providerPageOpen && selectedTab == AppScreenTab.Settings,
                            onClick = onClick,
                            onProfileSelected = onProfileSelected,
                            onAddProfileRequested = onAddProfileRequested,
                            hazeState = navBarHazeState,
                            onPopupStateChanged = { isTopProfileSwitcherOpen = it },
                            avatarSize = if (isDesktop && screenWidth < 800.dp) 26 else if (isDesktop && screenWidth > 1600.dp) 30 else 28,
                            popupBelowAnchor = isDesktop || isTabletLayout,
                        )
                    },
                ))
            }
        } else {
            emptyList()
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (initialHomeReady) 1f else 0f),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (!isDesktop && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting == NavBarStyle.CLASSIC) {
                    NuvioClassicNavigationBar {
                        NavItem(
                            selected = selectedTab == AppScreenTab.Home,
                            onClick = { onTabSelected(AppScreenTab.Home) },
                            icon = Icons.Filled.Home,
                            contentDescription = stringResource(Res.string.compose_nav_home),
                        )
                        NavItem(
                            selected = selectedTab == AppScreenTab.Search,
                            onClick = { onTabSelected(AppScreenTab.Search) },
                            icon = Res.drawable.sidebar_search,
                            contentDescription = stringResource(Res.string.compose_nav_search),
                        )
                        NavItem(
                            selected = selectedTab == AppScreenTab.Library,
                            onClick = { onTabSelected(AppScreenTab.Library) },
                            icon = Res.drawable.sidebar_library,
                            contentDescription = stringResource(Res.string.compose_nav_library),
                        )
                        NavItem(
                            selected = selectedTab == AppScreenTab.Settings,
                            onClick = { onTabSelected(AppScreenTab.Settings) },
                        ) {
                            ProfileSwitcherTab(
                                selected = selectedTab == AppScreenTab.Settings,
                                onClick = { onTabSelected(AppScreenTab.Settings) },
                                onProfileSelected = onProfileSelected,
                                onAddProfileRequested = onAddProfileRequested,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                val requiresNavBarHaze = if (useDesktopTopBar) {
                    !solidNavigationBar
                } else if (isTabletLayout) {
                    useFloatingTopBar
                } else {
                    !useNativeBottomTabs && navBarStyleSetting != NavBarStyle.CLASSIC
                }
                val navBarUsesScrollState = !useDesktopSidebar && (
                    useDesktopTopBar ||
                        useFloatingTopBar ||
                        (!isDesktop && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting != NavBarStyle.CLASSIC)
                    )
                val shouldAttachNestedScroll = navBarUsesScrollState && if (isDesktop || isTabletLayout) {
                    true
                } else {
                    navBarStyleSetting == NavBarStyle.ADAPTIVE
                }
                CompositionLocalProvider(
                    LocalNuvioBottomNavigationOverlayPadding provides if (useNativeBottomTabs) 49.dp else if (!isDesktop && !isTabletLayout && navBarStyleSetting != NavBarStyle.CLASSIC) 72.dp else 0.dp,
                    LocalNuvioNavBarScrollState provides if (navBarUsesScrollState) navBarScrollState else null,
                ) {
                    AppTabHost(
                        selectedTab = selectedTab,
                        requests = requests,
                        state = state.copy(
                            tabsRouteActiveState = tabsRouteActiveState,
                            topChromePadding = topChromePadding,
                        ),
                        actions = tabActions,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (providerPageOpen) Modifier.layout { measurable, constraints ->
                                val tabContent = measurable.measure(constraints)
                                // Keep the tab state but remove its content from drawing, input and focus.
                                layout(tabContent.width, tabContent.height) {}
                            } else Modifier)
                            .then(if (requiresNavBarHaze && !providerPageOpen) Modifier.hazeSource(state = navBarHazeState) else Modifier)
                            .then(if (shouldAttachNestedScroll) Modifier.nestedScroll(navBarScrollState.nestedScrollConnection) else Modifier)
                            .padding(innerPadding)
                            .padding(start = contentStartPadding),
                    )
                    if (providerPageOpen) {
                        val activeProvider = provider
                        val providerModifier = Modifier.padding(innerPadding)
                            .then(if (requiresNavBarHaze) Modifier.hazeSource(state = navBarHazeState) else Modifier)
                        val providerTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp
                        CompositionLocalProvider(LocalScreenActive provides rootRouteActive) {
                            if (activeProvider != null) {
                                key(activeProvider.id) {
                                    DesktopProviderScreen(
                                        providerId = activeProvider.id,
                                        providerName = activeProvider.name,
                                        logoPath = activeProvider.logoPath,
                                        onBack = backFromProviders,
                                        onOpenMeta = rememberProviderTitleAction(baseActions.onPosterClick),
                                        onPlayMeta = rememberProviderTitleAction(baseActions.onAnimePosterPlay),
                                        modifier = providerModifier,
                                        topInset = providerTopInset,
                                    )
                                }
                            } else {
                                providerPageState.SaveableStateProvider(state.profileId ?: "guest") {
                                    ProvidersDirectory(
                                        onBack = backFromProviders,
                                        onProviderClick = { provider = it },
                                        modifier = providerModifier,
                                        topInset = providerTopInset,
                                    )
                                }
                            }
                        }
                    }
                }

                if (useDesktopSidebar) {
                    DesktopHoverSidebarHost(
                        selectedTab = selectedTab,
                        navBarStyleSetting = navBarStyleSetting,
                        onTabSelected = onTabSelected,
                        onProfileSelected = onProfileSelected,
                        onAddProfileRequested = onAddProfileRequested,
                        onProvidersClick = { tabActions.onProvidersClick?.invoke() },
                        onCalendarClick = tabActions.onCalendarClick,
                        onMusicClick = tabActions.onMusicClick,
                        onMyShowsCalendarClick = tabActions.onMyShowsCalendarClick.takeIf { showMyShowsCalendar },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }

                if (useFloatingTopBar) {
                    TabletFloatingTopBar(
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                        onProfileSelected = onProfileSelected,
                        onAddProfileRequested = onAddProfileRequested,
                        navBarStyleSetting = navBarStyleSetting,
                        isHeroEnabled = homeCatalogSettingsUiState.heroEnabled,
                        hazeState = navBarHazeState,
                        scrollState = navBarScrollState,
                        windowWidth = screenWidth,
                    )
                }

                if (isTabletLayout && !useNativeBottomTabs && !isDesktop) {
                    val tabletNavBarScrollState = remember { NuvioNavBarScrollState().apply { collapse() } }
                    FloatingNavigationBar(
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 416.dp),
                        scrollState = tabletNavBarScrollState,
                        hazeState = navBarHazeState,
                        contentPadding = PaddingValues(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp,
                            bottom = 8.dp,
                        ),
                        compactSize = true,
                        items = floatingNavigationItems,
                        glowEnabled = navBarGlowEnabled,
                    )
                }

                if (useDesktopTopBar) {
                    DesktopNavigationBar(
                        items = floatingNavigationItems,
                        modifier = Modifier.align(Alignment.TopCenter),
                        contentPadding = PaddingValues(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp,
                            bottom = 8.dp,
                        ),
                        scrollState = navBarScrollState,
                        hazeState = navBarHazeState,
                        navBarStyle = navBarStyleSetting,
                        isHeroEnabled = homeCatalogSettingsUiState.heroEnabled && !providerPageOpen,
                        profileSwitcherOpen = isTopProfileSwitcherOpen || browseOpen,
                        windowWidth = screenWidth,
                        glowEnabled = navBarGlowEnabled && !solidNavigationBar,
                        solid = solidNavigationBar,
                        focusIds = buildList {
                            add("top_nav_home")
                            if ("Anime" !in hiddenPages) add("top_nav_anime")
                            if ("Search" !in hiddenPages) add("top_nav_search")
                            if ("Library" !in hiddenPages) add("top_nav_library")
                            if ("Sports" !in hiddenPages) add("top_nav_sports")
                            if ("Music" !in hiddenPages) add("top_nav_music")
                            add("top_nav_browse")
                            add("top_nav_settings")
                        },
                    )
                }

                if (!isDesktop && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting != NavBarStyle.CLASSIC) {
                    when (navBarStyleSetting) {
                        NavBarStyle.EXPANDED -> navBarScrollState.expand()
                        NavBarStyle.COMPACT -> navBarScrollState.collapse()
                        else -> {}
                    }
                    FloatingNavigationBar(
                        modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 500.dp),
                        scrollState = navBarScrollState,
                        hazeState = navBarHazeState,
                        items = floatingNavigationItems,
                        glowEnabled = navBarGlowEnabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopHoverSidebarHost(
    selectedTab: AppScreenTab,
    navBarStyleSetting: NavBarStyle,
    onTabSelected: (AppScreenTab) -> Unit,
    onProfileSelected: (NuvioProfile) -> Unit,
    onAddProfileRequested: () -> Unit,
    onCalendarClick: () -> Unit,
    onMyShowsCalendarClick: (() -> Unit)?,
    onProvidersClick: () -> Unit,
    onMusicClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val sidebarHoverSource = remember { MutableInteractionSource() }
    val isSidebarHovered by sidebarHoverSource.collectIsHoveredAsState()
    var isProfileStackVisible by remember { mutableStateOf(false) }

    val isSidebarExpanded = when (navBarStyleSetting) {
        NavBarStyle.EXPANDED -> true
        NavBarStyle.COMPACT -> isProfileStackVisible
        else -> isSidebarHovered || isProfileStackVisible
    }

    val animatedSidebarWidth by animateDpAsState(
        targetValue = if (isSidebarExpanded) DesktopSidebarExpandedWidth else DesktopSidebarCollapsedWidth,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "desktop_sidebar_width",
    )

    DesktopHoverSidebar(
        selectedTab = selectedTab,
        onTabSelected = onTabSelected,
        onProfileSelected = onProfileSelected,
        onAddProfileRequested = onAddProfileRequested,
        sidebarExpanded = isSidebarExpanded,
        sidebarWidth = animatedSidebarWidth,
        hoverSource = sidebarHoverSource,
        onCalendarClick = onCalendarClick,
        onMyShowsCalendarClick = onMyShowsCalendarClick,
        onProvidersClick = onProvidersClick,
        onMusicClick = onMusicClick,
        profileStackVisible = isProfileStackVisible,
        onProfileStackVisibleChange = { isProfileStackVisible = it },
        modifier = modifier,
    )
}
