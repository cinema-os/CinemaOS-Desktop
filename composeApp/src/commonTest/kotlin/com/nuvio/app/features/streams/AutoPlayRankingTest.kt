package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AutoPlayRankingTest {
    @Test
    fun everyMovieSourceHasItsOwnPlaceInTheOrder() {
        val order = listOf(
            "Movy", "HdHub", "Wing", "MovieBox", "4Movies", "LMScript", "MoveNerds", "Hindmoviez", "4KHDHub", "VegaMovies",
            "HDhub4u", "Movies4u", "MoviesDrive", "VidRock", "Punkflix", "PurStream", "NetMovie", "111477", "DesiFlix",
        )
        val ranks = order.map { AutoPlayRanking.providerRank("CinemaOS · $it") }
        assertEquals(ranks.sortedDescending(), ranks)
        assertEquals(order.size, ranks.toSet().size)
        assertTrue(ranks.all { it > 0 })
    }
}
