package com.nuvio.app.features.details

import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PersonPagesTest {
    private fun match(id: Int, name: String, department: String, popularity: Double = 1.0) =
        PersonMatch(id, name, department, popularity)

    @Test
    fun namesakesAreSplitByJobThenPopularity() {
        val found = listOf(
            match(1, "Steve McQueen", "Acting", 9.0),
            match(2, "Steve McQueen", "Directing", 2.0),
            match(3, "Steve McQueen", "Acting", 1.0),
        )
        assertEquals(2, pickPersonByName(found, "Steve McQueen", isCrew = true)?.id)
        assertEquals(1, pickPersonByName(found, "Steve McQueen", isCrew = false)?.id)
    }

    @Test
    fun accentsAndDotsDoNotMatterButOtherNamesNeverMatch() {
        val found = listOf(match(1, "Penélope Cruz", "Acting"), match(2, "Robert Downey Jr.", "Acting"))
        assertEquals(1, pickPersonByName(found, "Penelope Cruz", isCrew = false)?.id)
        assertEquals(2, pickPersonByName(found, "robert downey jr", isCrew = false)?.id)
        assertNull(pickPersonByName(found, "Robert Downey", isCrew = false))
        assertNull(pickPersonByName(found, "  ", isCrew = false))
    }

    private fun title(id: String, type: String, date: String?) =
        MetaPreview(id = id, type = type, name = id, rawReleaseDate = date)

    @Test
    fun filmographyGroupsByDecadeNewestFirstWithUndatedOnTop() {
        val credits = listOf(
            title("a", "movie", "1999-05-01"),
            title("b", "series", "2021-01-01"),
            title("c", "movie", "2026-12-16"),
            title("d", "movie", null),
            title("e", "movie", ""),
        )
        val decades = filmographyByDecade(credits)
        assertEquals(listOf(null, 2020, 1990), decades.map { it.decade })
        assertEquals(listOf("c", "b"), decades[1].titles.map { it.id })
        assertEquals(listOf("b"), credits.filteredBy(FilmographyFilter.SERIES).map { it.id })
        assertEquals(4, credits.filteredBy(FilmographyFilter.MOVIES).size)
    }
}
