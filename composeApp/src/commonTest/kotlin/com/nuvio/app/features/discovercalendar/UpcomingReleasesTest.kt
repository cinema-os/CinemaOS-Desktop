package com.nuvio.app.features.discovercalendar

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.notifications.reminderRequests
import kotlin.test.Test
import kotlin.test.assertEquals

class UpcomingReleasesTest {
    private fun entry(id: String, date: String, followed: Boolean, movie: Boolean = false) = CalendarEntry(
        key = "$id:$date",
        dateIso = date,
        preview = MetaPreview(id = id, type = if (movie) "movie" else "series", name = id),
        title = id,
        poster = null,
        isMovie = movie,
        seasonNumber = if (movie) null else 1,
        episodeNumbers = if (movie) emptyList() else listOf(2),
        fromUserList = followed,
    )

    @Test
    fun followingListsOwnShowsAndMoviesFromTodayOn() {
        val entries = listOf(
            entry("late", "2027-01-10", followed = true),
            entry("past", "2026-12-26", followed = true),
            entry("film", "2026-12-27", followed = true, movie = true),
            entry("other", "2026-12-27", followed = false),
            entry("film", "2026-12-27", followed = true, movie = true),
        )
        val days = upcomingDays(entries, today = "2026-12-27", following = true)
        assertEquals(listOf("2026-12-27", "2027-01-10"), days.map { it.dateIso })
        assertEquals(listOf("film"), days.first().entries.map { it.title })
        assertEquals(listOf("other"), upcomingDays(entries, "2026-12-27", following = false).flatMap { it.entries }.map { it.title })
    }

    @Test
    fun tomorrowCrossesMonthAndYear() {
        assertEquals("2027-01-01", nextIsoDate("2026-12-31"))
        assertEquals("2026-12-28", nextIsoDate("2026-12-27"))
        assertEquals("2028-02-29", nextIsoDate("2028-02-28"))
    }

    @Test
    fun bellRemindersSkipWhatIsPastOrAlreadyCovered() {
        val show = entry("tt1", "2027-01-03", followed = true).toReminder()
        val film = entry("tt2", "2027-01-14", followed = false, movie = true).toReminder()
        val past = entry("tt3", "2026-12-01", followed = false).toReminder()
        fun requests(automatic: List<com.nuvio.app.features.notifications.EpisodeReleaseNotificationRequest>) =
            reminderRequests(listOf(show, film, past), automatic, profileId = 1, todayIsoDate = "2026-12-27") { it.title }
        val all = requests(emptyList())
        assertEquals(listOf("tt1", "tt2"), all.map { it.notificationTitle })
        assertEquals(listOf("tt2"), requests(all.take(1)).map { it.notificationTitle })
    }
}
