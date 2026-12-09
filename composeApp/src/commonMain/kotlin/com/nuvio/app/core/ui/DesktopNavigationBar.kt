package com.nuvio.app.core.ui

import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.RegisterControllerHandler
import com.nuvio.app.core.ui.jelly.JellyNavigationBar
import com.nuvio.app.features.settings.NavBarStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val DesktopNavPillShape = RoundedCornerShape(50)
@Composable
internal fun DesktopNavigationBar(
    items: List<FloatingNavigationItem>,
    modifier: Modifier = Modifier,
    scrollState: NuvioNavBarScrollState? = null,
    hazeState: HazeState? = null,
    contentPadding: PaddingValues = PaddingValues(top = 10.dp, bottom = 8.dp),
    navBarStyle: NavBarStyle = NavBarStyle.ADAPTIVE,
    isHeroEnabled: Boolean = false,
    profileSwitcherOpen: Boolean = false,
    windowWidth: Dp? = null,
    glowEnabled: Boolean = true,
    solid: Boolean = false,
    focusIds: List<String> = emptyList(),
) {
    if (items.isEmpty()) return
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isHomeSelected = items.first().selected
    val isSettingsSelected = items.last().selected
    val scrollThreshold = if (isSettingsSelected) 70f else 35f
    val isScrolledAwayFromTop by remember(scrollState, scrollThreshold) {
        derivedStateOf { (scrollState?.totalScrollOffset ?: 0f) > scrollThreshold }
    }
    val labelFraction by animateFloatAsState(
        targetValue = desktopNavigationLabelFraction(navBarStyle, isHomeSelected, isHeroEnabled, isHovered, profileSwitcherOpen, isScrolledAwayFromTop),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "desktop_nav_labels",
    )
    val glowStrength by animateFloatAsState(
        targetValue = if (glowEnabled) 1f else 0f,
        animationSpec = tween(420, easing = NuvioTokens.Motion.standard),
        label = "desktop_nav_glow",
    )
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().nuvioTrackTopBarFocus().padding(contentPadding).padding(horizontal = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val viewportWidth = windowWidth ?: maxWidth
        val iconSize = when {
            viewportWidth < 800.dp -> 26.dp
            viewportWidth > 1600.dp -> 30.dp
            else -> 28.dp
        }
        val trackWidth = ((iconSize + 20.dp + 64.dp * labelFraction) * items.size + 8.dp).coerceAtMost(maxWidth)
        JellyNavigationBar(
            items = items,
            labelFraction = labelFraction,
            glowStrength = glowStrength,
            horizontalLabels = true,
            iconSize = iconSize,
            modifier = Modifier.width(trackWidth).height(iconSize + 20.dp).hoverable(interactionSource),
            focusIdForIndex = { index ->
                focusIds.getOrNull(index) ?: ("top_nav_" + when (index) {
                    0 -> "home"
                    1 -> "search"
                    2 -> "library"
                    3 -> "settings"
                    else -> "item_$index"
                })
            },
        ) {
            Box(modifier = Modifier.matchParentSize().desktopNavigationGlass(hazeState, solid))
        }
    }
}

@Composable
internal fun DesktopBrowseMenu(
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
    solid: Boolean,
    providersLabel: String,
    calendarLabel: String,
    myShowsLabel: String? = null,
    onMyShowsClick: () -> Unit = {},
    onProvidersClick: () -> Unit,
    onCalendarClick: () -> Unit,
) {
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    LaunchedEffect(hovered) {
        if (hovered) onOpen()
    }
    Box(Modifier.fillMaxWidth().height(28.dp).hoverable(hoverSource)) {
        val menuShape = RoundedCornerShape(24.dp)
        val firstItem = remember { FocusRequester() }
        val colors = MaterialTheme.colorScheme
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onCancel,
            offset = DpOffset(0.dp, 10.dp),
            properties = PopupProperties(focusable = true, dismissOnBackPress = true),
            modifier = Modifier.widthIn(min = 220.dp)
                .desktopNavigationBorder(colors.onSurface, menuShape)
                .padding(vertical = 2.dp),
            shape = menuShape,
            containerColor = if (solid) DesktopNavSolidColor else colors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            shadowElevation = 18.dp,
        ) {
            val focusManager = LocalFocusManager.current
            if (expanded) {
                DisposableEffect(focusManager) {
                    val previous = ControllerFocusEngine.deferNavigationToCompose
                    ControllerFocusEngine.deferNavigationToCompose = true
                    ComposePopupFocus.push(focusManager)
                    onDispose {
                        ComposePopupFocus.pop(focusManager)
                        ControllerFocusEngine.deferNavigationToCompose = previous
                    }
                }
                PlatformBackHandler(enabled = true, onBack = onCancel)
                RegisterControllerHandler(key = "browse_menu", onBack = { onCancel(); true })
            }
            Column(Modifier
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> { focusManager.moveFocus(FocusDirection.Next); true }
                        Key.DirectionUp -> { focusManager.moveFocus(FocusDirection.Previous); true }
                        Key.Escape -> { onCancel(); true }
                        else -> false
                    }
                }
            ) {
                LaunchedEffect(expanded) {
                    if (expanded) {
                        withFrameNanos { }
                        firstItem.requestFocus()
                    }
                }
                BrowseMenuItem(Icons.Rounded.Apps, providersLabel, Modifier.focusRequester(firstItem)) {
                    onDismiss()
                    onProvidersClick()
                }
                BrowseMenuItem(Icons.Rounded.CalendarMonth, calendarLabel) {
                    onDismiss()
                    onCalendarClick()
                }
                if (myShowsLabel != null) {
                    BrowseMenuItem(Icons.Rounded.CalendarMonth, myShowsLabel) {
                        onDismiss()
                        onMyShowsClick()
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.8f)) },
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier.padding(horizontal = 6.dp)
            .clip(DesktopNavPillShape)
            .background(Color.White.copy(alpha = if (focused || hovered) 0.14f else 0f)),
        colors = MenuDefaults.itemColors(textColor = Color.White),
    )
}

private val DesktopNavSolidColor = Color(0xFF141416)

private fun Modifier.desktopNavigationBorder(color: Color, shape: Shape): Modifier =
    border(1.dp, Brush.verticalGradient(listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.08f))), shape)

@Composable
private fun Modifier.desktopNavigationGlass(hazeState: HazeState?, solid: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    val surface = colors.surface
    return shadow(14.dp, DesktopNavPillShape, clip = false, ambientColor = colors.scrim, spotColor = colors.scrim)
        .clip(DesktopNavPillShape)
        .then(
            if (!solid && hazeState != null) {
                Modifier.hazeEffect(state = hazeState) {
                    blurEnabled = true
                    blurRadius = 32.dp
                    backgroundColor = surface
                    tints = listOf(HazeTint(surface.copy(alpha = 0.28f)))
                    noiseFactor = 0.08f
                }
            } else {
                Modifier
            },
        )
        .background(if (solid) DesktopNavSolidColor else surface.copy(alpha = if (hazeState != null) 0.12f else 0.94f))
        .desktopNavigationBorder(colors.onSurface, DesktopNavPillShape)
}

internal fun desktopNavigationLabelFraction(
    style: NavBarStyle,
    isHomeSelected: Boolean,
    isHeroEnabled: Boolean,
    isHovered: Boolean,
    profileSwitcherOpen: Boolean,
    isScrolledAwayFromTop: Boolean,
): Float = when (style) {
    NavBarStyle.EXPANDED -> 1f
    NavBarStyle.COMPACT -> 0f
    else -> when {
        isHovered || profileSwitcherOpen -> 1f
        isHomeSelected && isHeroEnabled -> 0f
        isHomeSelected && isScrolledAwayFromTop -> 0f
        else -> 1f
    }
}
