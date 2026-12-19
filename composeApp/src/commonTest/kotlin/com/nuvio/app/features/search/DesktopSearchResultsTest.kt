package com.nuvio.app.features.search

import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopSearchResultsTest {
    private fun section(type: String, catalogId: String, vararg items: MetaPreview) = HomeCatalogSection(
        key = "$type:$catalogId",
        title = catalogId,
        subtitle = "",
        addonName = "addon",
        target = CatalogTarget.Addon(manifestUrl = "https://example.org/manifest.json", contentType = type, catalogId = catalogId),
        items = items.toList(),
    )

    private fun meta(id: String, type: String) = MetaPreview(id = id, type = type, name = id)

    @Test
    fun `groups by type, interleaves sources and drops duplicates`() {
        val groups = groupDesktopSearchResults(
            listOf(
                section("movie", "top", meta("m1", "movie"), meta("m2", "movie"), meta("m3", "movie")),
                section("movie", "popular", meta("m4", "movie"), meta("m1", "movie")),
                section("series", "top", meta("s1", "series")),
            ),
        )

        assertEquals(listOf("m1", "m4", "m2", "m3"), groups.movies.map { it.id })
        assertEquals(listOf("s1"), groups.series.map { it.id })
        assertEquals(5, groups.titleCount)
    }

    @Test
    fun `anime catalogs go to the anime group and sports items are left out`() {
        val groups = groupDesktopSearchResults(
            listOf(
                section("series", "kitsu-anime-list", meta("kitsu:1", "series")),
                section("anime", "search", meta("kitsu:2", "movie")),
                section("tv", "channels", meta("nuvio_sport_123", "tv"), meta("ch1", "tv")),
            ),
        )

        assertEquals(listOf("kitsu:1", "kitsu:2"), groups.anime.map { it.id })
        assertEquals(listOf("ch1"), groups.other.map { it.id })
        assertEquals(emptyList(), groups.series)
    }

    @Test
    fun `tabs only list groups with results`() {
        val groups = DesktopSearchGroups(movies = listOf(meta("m1", "movie")))
        assertEquals(
            listOf(DesktopSearchTab.All, DesktopSearchTab.Movies, DesktopSearchTab.People),
            desktopSearchAvailableTabs(groups, peopleCount = 2),
        )
    }
}
