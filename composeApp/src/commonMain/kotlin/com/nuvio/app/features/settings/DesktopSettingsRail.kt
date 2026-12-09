package com.nuvio.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_settings_page_root
import org.jetbrains.compose.resources.stringResource

private val DesktopSettingsRailWidth = 220.dp
private val DesktopSettingsRailShape = RoundedCornerShape(50) // TV settings rail: full pill

internal val desktopSettingsRailPages = listOf(
    SettingsPage.Root, // The Account entry opens the existing account, profile, and watch-party group.
    SettingsPage.Appearance,
    SettingsPage.Layout,
    SettingsPage.ContentDiscovery,
    SettingsPage.Playback,
    SettingsPage.Integrations,
    SettingsPage.TraktAuthentication,
    SettingsPage.Advanced,
    SettingsPage.About,
    SettingsPage.Notifications,
)

@Composable
internal fun DesktopSettingsRail(
    pages: List<SettingsPage>,
    selected: SettingsPage,
    topPadding: Dp,
    onSelect: (SettingsPage) -> Unit,
    onEnterContent: (SettingsPage) -> Unit,
) {
    val requesters = remember(pages) { pages.map { FocusRequester() } }
    Column(
        modifier = Modifier.width(DesktopSettingsRailWidth)
            .padding(top = topPadding, start = 12.dp, end = 4.dp, bottom = 12.dp),
    ) {
        Text(
            text = stringResource(Res.string.compose_settings_page_root),
            modifier = Modifier.padding(start = 14.dp, bottom = 12.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Column(
            modifier = Modifier.weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            pages.forEachIndexed { index, page ->
                val item = if (page == SettingsPage.Root) SettingsPage.Account else page
                var focused by remember(page) { mutableStateOf(false) }
                val isSelected = page == selected
                val colors = MaterialTheme.colorScheme
                val textColor = if (focused || isSelected) colors.onSurface else colors.onSurfaceVariant
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(DesktopSettingsRailShape)
                        .background(if (focused || isSelected) colors.onSurface.copy(alpha = 0.08f) else Color.Transparent)
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = when {
                                focused -> colors.onSurface.copy(alpha = 0.85f)
                                isSelected -> colors.onSurface.copy(alpha = 0.22f)
                                else -> Color.Transparent
                            },
                            shape = DesktopSettingsRailShape,
                        )
                        .focusRequester(requesters[index])
                        .focusProperties {
                            up = requesters.getOrNull(index - 1) ?: FocusRequester.Cancel
                            down = requesters.getOrNull(index + 1) ?: FocusRequester.Cancel
                        }
                        .onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key == Key.Enter || event.key == Key.DirectionRight)
                            ) {
                                onEnterContent(page)
                                true
                            } else {
                                false
                            }
                        }
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(page) })
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(item.icon, null, Modifier.size(18.dp), tint = textColor)
                    Text(
                        text = stringResource(item.titleRes),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = textColor,
                        fontWeight = if (focused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        null,
                        Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }
}
