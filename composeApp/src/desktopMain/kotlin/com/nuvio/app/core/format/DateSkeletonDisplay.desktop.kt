package com.nuvio.app.core.format

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Formats [isoDate] for a CLDR-style skeleton such as "MMMMy" or "EEEMMMd". The JDK resolves the
 * locale's own field order; a fixed pattern is the fallback if the skeleton is not understood.
 */
internal actual fun formatDateSkeleton(isoDate: String, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    val date = LocalDate.parse(isoDate)
    return runCatching { DateTimeFormatter.ofLocalizedPattern(skeleton).withLocale(locale).format(date) }
        .getOrElse { DateTimeFormatter.ofPattern(fallbackPattern(skeleton), locale).format(date) }
}

private fun fallbackPattern(skeleton: String): String {
    val weekday = skeleton.takeWhile { it == 'E' }
    val month = skeleton.dropWhile { it == 'E' }.takeWhile { it == 'M' }
    val hasDay = skeleton.contains('d')
    val hasYear = skeleton.contains('y')
    return buildString {
        if (weekday.isNotEmpty()) append(weekday).append(if (month.isNotEmpty() || hasDay) ", " else "")
        if (hasDay) append("d ")
        if (month.isNotEmpty()) append(month).append(' ')
        if (hasYear) append("yyyy")
    }.trim().ifEmpty { "d MMM yyyy" }
}

internal actual fun firstDayOfWeek(): Int {
    val first: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return first.value
}
