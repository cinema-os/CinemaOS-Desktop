package com.nuvio.app.features.discovercalendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.core.format.formatDateSkeleton
import com.nuvio.app.core.ui.CubesBackground
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.cubesPointer
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.core.ui.rememberCubesState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.components.HomeEmptyStateCard
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_retry
import nuvio.composeapp.generated.resources.calendar_today
import nuvio.composeapp.generated.resources.calendar_tomorrow
import nuvio.composeapp.generated.resources.calendar_view_month
import nuvio.composeapp.generated.resources.discover_calendar_episode_count
import nuvio.composeapp.generated.resources.discover_calendar_episode_range
import nuvio.composeapp.generated.resources.discover_calendar_episode_single
import nuvio.composeapp.generated.resources.discover_calendar_load_failed
import nuvio.composeapp.generated.resources.discover_calendar_movie_release
import nuvio.composeapp.generated.resources.upcoming_coming_soon
import nuvio.composeapp.generated.resources.upcoming_empty_action
import nuvio.composeapp.generated.resources.upcoming_empty_message
import nuvio.composeapp.generated.resources.upcoming_empty_title
import nuvio.composeapp.generated.resources.upcoming_following
import nuvio.composeapp.generated.resources.upcoming_kicker
import nuvio.composeapp.generated.resources.upcoming_reminder_off
import nuvio.composeapp.generated.resources.upcoming_reminder_on
import nuvio.composeapp.generated.resources.upcoming_show_more
import nuvio.composeapp.generated.resources.upcoming_subtitle
import nuvio.composeapp.generated.resources.upcoming_title
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val FIRST_MONTHS = 2
private const val MAX_MONTHS = 12

/**
 * The one release calendar: new episodes and movies day by day, for the titles the user follows or for
 * everything coming soon, each with a reminder. [monthView] is the month grid, one tap away.
 */
@Composable
fun UpcomingScreen(
    onBack: () -> Unit,
    onOpenMeta: (MetaPreview) -> Unit,
    monthView: @Composable (onClose: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMonth by rememberSaveable { mutableStateOf(false) }
    PlatformBackHandler(enabled = showMonth) { showMonth = false }
    var following by rememberSaveable { mutableStateOf(true) }
    var monthCount by rememberSaveable { mutableIntStateOf(FIRST_MONTHS) }
    val followingList = rememberLazyListState()
    val comingSoonList = rememberLazyListState()
    if (showMonth) {
        monthView { showMonth = false }
        return
    }

    val today = remember { CurrentDateProvider.todayIsoDate().take(10) }
    val firstMonth = remember(today) { CalendarMonth.fromIso(today) ?: CalendarMonth(2026, 1) }
    val libraryState by remember {
        LibraryRepository.ensureLoaded()
        LibraryRepository.uiState
    }.collectAsStateWithLifecycle()
    val progressState by remember {
        WatchProgressRepository.ensureLoaded()
        WatchProgressRepository.uiState
    }.collectAsStateWithLifecycle()
    val sources = remember(libraryState.items, progressState.entries) {
        (libraryCalendarSources(libraryState.items) + continueWatchingCalendarSources(progressState.entries))
            .distinctBy { it.key }
    }
    val notifications by remember {
        EpisodeReleaseNotificationsRepository.ensureLoaded()
        EpisodeReleaseNotificationsRepository.uiState
    }.collectAsStateWithLifecycle()
    val reminderKeys = remember(notifications.reminders) { notifications.reminders.map { it.key }.toSet() }

    var months by remember { mutableStateOf<Map<String, List<CalendarEntry>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(sources, monthCount, retry) {
        loading = true
        failed = false
        // The nearest month shows as soon as it is there; later ones are added below it.
        for (offset in 0 until monthCount) {
            val month = firstMonth.plusMonths(offset)
            try {
                months = months + (month.key to CalendarRepository.loadMonth(month, sources))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failed = true
            }
        }
        loading = false
    }
    val days = remember(months, following, today) {
        upcomingDays(months.entries.sortedBy { it.key }.flatMap { it.value }, today, following)
    }
    val listState = if (following) followingList else comingSoonList

    val cubes = rememberCubesState()
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).cubesPointer(cubes)) {
        CubesBackground(cubes)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp,
                bottom = nuvioSafeBottomPadding(28.dp),
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                UpcomingHeader(following, onFollowingChange = { following = it }, onShowMonth = { showMonth = true })
            }
            days.forEach { day ->
                item(key = "day_${day.dateIso}") {
                    Text(
                        text = upcomingDayTitle(day.dateIso, today),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.upcomingWidth().padding(top = 18.dp, bottom = 2.dp),
                    )
                }
                items(day.entries, key = { "entry_${it.key}" }) { entry ->
                    val reminder = remember(entry) { entry.toReminder() }
                    UpcomingRow(
                        entry = entry,
                        reminded = reminder.key in reminderKeys,
                        // What is out today needs no reminder any more.
                        onToggleReminder = if (day.dateIso > today) {
                            { EpisodeReleaseNotificationsRepository.toggleReminder(reminder) }
                        } else {
                            null
                        },
                        onClick = { onOpenMeta(entry.preview) },
                    )
                }
            }
            item(key = "footer") {
                Box(Modifier.upcomingWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                    when {
                        loading -> NuvioLoadingIndicator(Modifier.size(28.dp))
                        failed && days.isEmpty() -> HomeEmptyStateCard(
                            title = stringResource(Res.string.discover_calendar_load_failed),
                            message = "",
                            actionLabel = stringResource(Res.string.action_retry),
                            onActionClick = { retry++ },
                        )
                        days.isEmpty() && following -> HomeEmptyStateCard(
                            title = stringResource(Res.string.upcoming_empty_title),
                            message = stringResource(Res.string.upcoming_empty_message),
                            actionLabel = stringResource(Res.string.upcoming_empty_action),
                            onActionClick = { following = false },
                        )
                        failed -> UpcomingPill(stringResource(Res.string.action_retry), selected = false) { retry++ }
                        monthCount < MAX_MONTHS ->
                            UpcomingPill(stringResource(Res.string.upcoming_show_more), selected = false) { monthCount++ }
                    }
                }
            }
        }
        NuvioBackButton(
            onClick = onBack,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 12.dp, top = 4.dp)
                .align(Alignment.TopStart),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            iconSize = 24.dp,
        )
    }
}

private fun Modifier.upcomingWidth(): Modifier = widthIn(max = 860.dp).fillMaxWidth()

@Composable
private fun UpcomingHeader(following: Boolean, onFollowingChange: (Boolean) -> Unit, onShowMonth: () -> Unit) {
    Column(Modifier.upcomingWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.upcoming_kicker),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.5.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(Res.string.upcoming_title),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(Res.string.upcoming_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpcomingPill(stringResource(Res.string.upcoming_following), following) { onFollowingChange(true) }
            UpcomingPill(stringResource(Res.string.upcoming_coming_soon), !following) { onFollowingChange(false) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onShowMonth) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = stringResource(Res.string.calendar_view_month),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun UpcomingPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (selected) colors.onPrimary else colors.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
    )
}

@Composable
private fun upcomingDayTitle(dateIso: String, today: String): String {
    val localeTag = Locale.current.toLanguageTag()
    val tomorrow = remember(today) { nextIsoDate(today) }
    return when (dateIso) {
        today -> stringResource(Res.string.calendar_today)
        tomorrow -> stringResource(Res.string.calendar_tomorrow)
        else -> remember(dateIso, localeTag) {
            runCatching { formatDateSkeleton(dateIso, localeTag, "EEEEMMMMd") }.getOrDefault(dateIso)
        }
    }
}

internal fun nextIsoDate(iso: String): String {
    val month = CalendarMonth.fromIso(iso) ?: return iso
    val day = iso.substring(8, 10).toInt()
    return if (day < month.dayCount) month.dayIso(day + 1) else month.plusMonths(1).startIso
}

@Composable
private fun UpcomingRow(
    entry: CalendarEntry,
    reminded: Boolean,
    onToggleReminder: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .upcomingWidth()
            .clip(shape)
            .background(colors.surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, colors.onSurface.copy(alpha = 0.08f), shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AsyncImage(
            model = entry.poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 60.dp, height = 90.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(upcomingReleaseLabel(entry), entry.episodeTitle).joinToString(" \u00B7 "),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggleReminder != null) {
            IconButton(
                onClick = onToggleReminder,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (reminded) colors.primary else colors.surfaceVariant),
            ) {
                Icon(
                    imageVector = if (reminded) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                    contentDescription = stringResource(
                        if (reminded) Res.string.upcoming_reminder_on else Res.string.upcoming_reminder_off,
                        entry.title,
                    ),
                    tint = if (reminded) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun upcomingReleaseLabel(entry: CalendarEntry): String {
    val season = entry.seasonNumber
    val episodes = entry.episodeNumbers
    return when {
        entry.isMovie || season == null || episodes.isEmpty() -> stringResource(Res.string.discover_calendar_movie_release)
        episodes.size == 1 -> stringResource(Res.string.discover_calendar_episode_single, season, episodes.first())
        else -> stringResource(
            Res.string.discover_calendar_episode_range,
            season,
            episodes.first(),
            episodes.last(),
            pluralStringResource(Res.plurals.discover_calendar_episode_count, episodes.size, episodes.size),
        )
    }
}
