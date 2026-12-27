package com.nuvio.app.features.discovercalendar

import com.nuvio.app.features.notifications.ReleaseReminder

/** One day of the release list with what comes out on it. */
internal data class UpcomingDay(val dateIso: String, val entries: List<CalendarEntry>)

/**
 * Releases from [today] on, a day at a time. [following] keeps the titles the user follows (library and
 * Continue Watching, movies included); without it, everything else that comes out is listed.
 */
internal fun upcomingDays(entries: List<CalendarEntry>, today: String, following: Boolean): List<UpcomingDay> =
    entries
        .filter { it.dateIso >= today && it.fromUserList == following }
        .distinctBy { it.key }
        .groupBy { it.dateIso }
        .map { (date, dayEntries) -> UpcomingDay(date, dayEntries) }
        .sortedBy { it.dateIso }

internal fun CalendarEntry.toReminder(): ReleaseReminder = ReleaseReminder(
    contentType = if (isMovie) "movie" else "series",
    contentId = preview.id,
    title = title,
    releaseDateIso = dateIso,
    season = seasonNumber,
    episode = episodeNumbers.firstOrNull(),
    episodeTitle = episodeTitle,
    imageUrl = poster,
)
