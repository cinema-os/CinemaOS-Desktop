package com.nuvio.app.features.livetv

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Fixed content canvas limit prevents Live TV controls from stretching on ultrawide displays. */
internal val LiveTvMaxContentWidth = 1440.dp

/** Viewport gutters tuned for handset, tablet, TV and desktop breakpoints. */
internal fun liveTvHorizontalPadding(maxWidth: Dp): Dp = when {
    maxWidth >= 1600.dp -> 56.dp
    maxWidth >= 1200.dp -> 44.dp
    maxWidth >= 840.dp -> 32.dp
    maxWidth >= 600.dp -> 24.dp
    else -> 16.dp
}
