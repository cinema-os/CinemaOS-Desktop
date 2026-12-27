package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.player.PlayerControlsState
import com.nuvio.app.features.player.PlayerControlSourceItem
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerControlsJsonTest {
    @Test
    fun loadingStyleDoesNotBreakThePlayerControlsMessage() {
        for (look in listOf("Title", "Cover", "Poster", "Classic", "Original")) {
            val state = PlayerControlsState(
                openingLook = look,
                openingSpinnerOnly = look == "Original",
                showSources = true,
                nowPlayingLabel = "Now playing",
                themeAccentColor = "#abcd12",
                sourceItems = listOf("CinemaOS", "Movy").map { PlayerControlSourceItem(addonName = it) },
            )
            val payload = Json.parseToJsonElement(state.toControlsJson(false) {}).jsonObject
            assertEquals("true", payload.getValue("showSources").jsonPrimitive.content)
            assertEquals("Now playing", payload.getValue("nowPlayingLabel").jsonPrimitive.content)
            assertEquals("#abcd12", payload.getValue("themeAccentColor").jsonPrimitive.content)
            assertEquals(listOf("CinemaOS", "Movy"), payload.getValue("sourceItems").jsonArray.map {
                it.jsonObject.getValue("addonName").jsonPrimitive.content
            })
            assertEquals(look, payload.getValue("openingLook").jsonPrimitive.content)
            assertEquals(state.openingSpinnerOnly.toString(), payload.getValue("openingSpinnerOnly").jsonPrimitive.content)
            assertEquals(state.showOpeningOverlay.toString(), payload.getValue("showOpeningOverlay").jsonPrimitive.content)
        }
    }
}
