package com.nuvio.app.features.livetv

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTvLayoutTest {
    @Test
    fun handsetViewportUsesCompactGutters() {
        assertEquals(16.dp, liveTvHorizontalPadding(390.dp))
    }

    @Test
    fun tabletViewportScalesGuttersWithoutStretchingContent() {
        assertEquals(24.dp, liveTvHorizontalPadding(700.dp))
        assertEquals(32.dp, liveTvHorizontalPadding(1024.dp))
    }

    @Test
    fun largeDisplayViewportUsesWiderGuttersAndFixedContentMaximum() {
        assertEquals(44.dp, liveTvHorizontalPadding(1366.dp))
        assertEquals(56.dp, liveTvHorizontalPadding(1920.dp))
        assertEquals(1440.dp, LiveTvMaxContentWidth)
    }
}
