package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PreferredLanguageMemoryTest {
    @Test
    fun trackCodesBecomeTheCodeUsedInSettings() {
        assertEquals("hi", trackLanguageToRemember("hin"))
        assertEquals("en", trackLanguageToRemember("en-US"))
        assertEquals("pt-br", trackLanguageToRemember("pt-BR"))
    }

    @Test
    fun tracksWithoutARealLanguageAreNotRemembered() {
        assertNull(trackLanguageToRemember(null))
        assertNull(trackLanguageToRemember(""))
        assertNull(trackLanguageToRemember("und"))
        assertNull(trackLanguageToRemember("mul"))
    }
}
