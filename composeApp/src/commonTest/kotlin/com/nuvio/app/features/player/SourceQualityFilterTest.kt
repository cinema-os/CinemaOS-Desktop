package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals

class SourceQualityFilterTest {
    @Test
    fun onlyQualitiesFoundAreOfferedBestFirst() {
        assertEquals(
            listOf("4K", "1080p", "480p", "SD", "Auto"),
            sourceQualityFilters(listOf(0, 480, 1080, 2160, 360, 1080)),
        )
        assertEquals(emptyList(), sourceQualityFilters(emptyList()))
    }

    @Test
    fun oddHeightsFallIntoTheClassBelow() {
        assertEquals("1080p", sourceQualityFilterLabel(1200))
        assertEquals("SD", sourceQualityFilterLabel(240))
        assertEquals("Auto", sourceQualityFilterLabel(0))
    }
}
