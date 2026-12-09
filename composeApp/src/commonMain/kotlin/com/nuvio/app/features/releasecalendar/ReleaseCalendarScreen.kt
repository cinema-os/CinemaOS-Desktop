package com.nuvio.app.features.releasecalendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.CubesBackground
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.nuvioFocusBorder
import com.nuvio.app.features.settings.ThemeSettingsRepository
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.calendar_mode_all
import nuvio.composeapp.generated.resources.calendar_mode_my_shows
import nuvio.composeapp.generated.resources.calendar_my_shows_empty
import org.jetbrains.compose.resources.stringResource
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.cubesPointer
import com.nuvio.app.core.ui.rememberCubesState
import com.nuvio.app.features.discovercalendar.CalendarMonth
import com.nuvio.app.features.discovercalendar.dayOfWeekMondayFirst
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watchprogress.CurrentDateProvider

private val Glass = Color.White.copy(alpha = 0.06f)
private val GlassBorder = Color.White.copy(alpha = 0.10f)
private val Muted = Color.White.copy(alpha = 0.55f)
private val MonthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
private val Weekdays = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val WeekdayLong = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private enum class Filter(val label: String) { All("All"), Tv("Shows"), Movie("Movies") }

/** Desktop release calendar, a copy of cinemaos.tech/calendar built from TMDB. */
@Composable
fun ReleaseCalendarScreen(onBack: () -> Unit, onOpenMeta: (MetaPreview) -> Unit, openMyShows: Boolean = false) {
    val savedMyShows by ThemeSettingsRepository.calendarMyShows.collectAsStateWithLifecycle()
    var selectedMode by rememberSaveable(openMyShows) { mutableStateOf<Boolean?>(if (openMyShows) true else null) }
    val myShows = selectedMode ?: savedMyShows
    val followed by ReleaseCalendarRepository.followedShows
        .collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(openMyShows) {
        ThemeSettingsRepository.ensureLoaded()
        ReleaseCalendarRepository.ensureSourcesLoaded()
        if (openMyShows) ThemeSettingsRepository.setCalendarMyShows(true)
    }
    val today = remember { CurrentDateProvider.todayIsoDate().take(10) }
    val thisMonth = remember { CalendarMonth.fromIso(today) ?: CalendarMonth(2026, 1) }
    var month by remember { mutableStateOf(thisMonth) }
    var selected by rememberSaveable { mutableStateOf(today) }
    var gridView by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var entries by remember { mutableStateOf<List<ReleaseEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(month, retry, myShows, if (myShows) followed else null) {
        failed = false
        entries = null
        val shows = if (myShows) followed else null
        val cached = ReleaseCalendarRepository.cached(month, shows)
        val loaded = cached ?: ReleaseCalendarRepository.month(month, shows)
        failed = !myShows && loaded.isEmpty()
        entries = loaded
    }
    fun goMonth(m: CalendarMonth) {
        month = m
        entries = null
        selected = if (m == thisMonth) today else m.dayIso(1)
    }
    val all = entries.orEmpty()
    val visible = all.filter { filter == Filter.All || (filter == Filter.Tv) == it.isTv }
    val byDate = visible.groupBy { it.date }
    val open: (ReleaseEntry) -> Unit = { e ->
        onOpenMeta(
            MetaPreview(
                id = e.sourceId ?: "tmdb:${e.tmdbId}",
                type = if (e.isTv) "series" else "movie",
                name = e.title,
                poster = e.poster,
                banner = e.backdrop,
            ),
        )
    }

    val cubes = rememberCubesState()
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().cubesPointer(cubes)) {
            CubesBackground(cubes)
            val wide = maxWidth >= 1100.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = 48.dp, end = 48.dp, top = 96.dp, bottom = 48.dp),
            ) {
                Header(month, all, entries == null, filter, { filter = it }, gridView, { gridView = it }, month != thisMonth,
                    myShows = myShows, onModeChange = { mode ->
                        if (myShows != mode) {
                            entries = null
                            selectedMode = mode
                            filter = Filter.All
                            ThemeSettingsRepository.setCalendarMyShows(mode)
                        }
                    },
                    onToday = { goMonth(thisMonth) }, onPrev = { goMonth(month.plusMonths(-1)) }, onNext = { goMonth(month.plusMonths(1)) })
                Spacer(Modifier.height(28.dp))
                when {
                    failed && all.isEmpty() -> GlassBox(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Couldn't load the calendar.", color = Muted)
                            Spacer(Modifier.height(12.dp))
                            Pill("Retry", active = true) { retry++ }
                        }
                    }
                    myShows && entries?.isEmpty() == true -> Text(
                        stringResource(Res.string.calendar_my_shows_empty),
                        color = Muted,
                    )
                    !gridView -> ListView(byDate, today, entries == null, open)
                    wide -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        MonthGrid(month, byDate, selected, today, entries == null, { selected = it }, Modifier.weight(1f))
                        DayPanel(selected, byDate[selected].orEmpty(), selected == today, open, Modifier.width(380.dp))
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        MonthGrid(month, byDate, selected, today, entries == null, { selected = it }, Modifier.fillMaxWidth())
                        DayPanel(selected, byDate[selected].orEmpty(), selected == today, open, Modifier.fillMaxWidth())
                    }
                }
            }
            NuvioBackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Header(
    month: CalendarMonth, all: List<ReleaseEntry>, loading: Boolean,
    filter: Filter, onFilter: (Filter) -> Unit, grid: Boolean, onGrid: (Boolean) -> Unit,
    showToday: Boolean, onToday: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit,
    myShows: Boolean, onModeChange: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(24.dp).height(1.dp).background(Color.White.copy(alpha = 0.4f)))
                Spacer(Modifier.width(8.dp))
                Text("RELEASE CALENDAR", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.6.sp, color = Muted)
            }
            Spacer(Modifier.height(8.dp))
            Text("${MonthNames[month.month - 1]} ${month.year}", fontSize = 56.sp, fontWeight = FontWeight.Black, lineHeight = 60.sp)
            Spacer(Modifier.height(6.dp))
            if (loading) {
                Box(Modifier.width(220.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.1f)))
            } else {
                val shows = all.filter { it.isTv }
                val episodes = shows.sumOf { maxOf(1, it.episodeNumbers.size) }
                Text(
                    "$episodes episodes across ${shows.map { it.tmdbId }.toSet().size} shows · ${all.count { !it.isTv }} movie releases",
                    fontSize = 14.sp, color = Muted,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented {
                Pill(stringResource(Res.string.calendar_mode_all), !myShows) { onModeChange(false) }
                Pill(stringResource(Res.string.calendar_mode_my_shows), myShows) { onModeChange(true) }
            }
            if (!myShows) Segmented {
                Filter.entries.forEach { f -> Pill(f.label, filter == f) { onFilter(f) } }
            }
            Segmented {
                IconPill(Icons.Rounded.GridView, grid) { onGrid(true) }
                IconPill(Icons.AutoMirrored.Rounded.List, !grid) { onGrid(false) }
            }
            Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.15f)))
            if (showToday) {
                Box(
                    Modifier.height(40.dp).clip(CircleShape).background(Glass).border(1.dp, GlassBorder, CircleShape)
                        .clickable(onClick = onToday).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Today", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, onPrev)
            RoundIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, onNext)
        }
    }
}

@Composable
private fun Segmented(content: @Composable () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Glass).border(1.dp, GlassBorder, CircleShape).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Pill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(CircleShape).background(if (active) Color.White else Color.Transparent)
            .nuvioFocusBorder(CircleShape).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color.Black else Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun IconPill(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 40.dp, height = 32.dp).clip(CircleShape).background(if (active) Color.White else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(16.dp), tint = if (active) Color.Black else Color.White.copy(alpha = 0.6f)) }
}

@Composable
private fun RoundIcon(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Glass).border(1.dp, GlassBorder, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(20.dp)) }
}

@Composable
private fun GlassBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape).background(Glass).border(1.dp, GlassBorder, shape)) { content() }
}

@Composable
private fun MonthGrid(
    month: CalendarMonth, byDate: Map<String, List<ReleaseEntry>>, selected: String, today: String,
    loading: Boolean, onSelect: (String) -> Unit, modifier: Modifier,
) {
    GlassBox(modifier) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Weekdays.forEachIndexed { i, d ->
                    Text(
                        d, Modifier.weight(1f).padding(vertical = 10.dp), fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.8.sp, color = if (i >= 5) Muted.copy(alpha = 0.35f) else Muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            val lead = month.leadingBlankDays
            val total = ((lead + month.dayCount + 6) / 7) * 7
            for (week in 0 until total / 7) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0 until 7) {
                        val day = week * 7 + col - lead + 1
                        val cell = Modifier.weight(1f).heightIn(min = 92.dp)
                        if (day < 1 || day > month.dayCount) {
                            Box(cell)
                        } else if (loading) {
                            Box(cell.height(88.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.06f)))
                        } else {
                            val iso = month.dayIso(day)
                            DayCell(day, byDate[iso].orEmpty(), iso == selected, iso == today, { onSelect(iso) }, cell)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: Int, entries: List<ReleaseEntry>, selected: Boolean, isToday: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val n = entries.size
    Column(
        modifier.clip(shape)
            .background(
                when {
                    selected -> Color.White.copy(alpha = 0.10f)
                    n > 0 -> Color.White.copy(alpha = 0.04f)
                    else -> Color.Transparent
                },
            )
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.4f) else if (n > 0) Color.White.copy(alpha = 0.07f) else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CircleShape)
                    .background(if (isToday) Color.White else Color.Transparent).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$day", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = when { isToday -> Color.Black; n > 0 -> Color.White; else -> Muted },
                )
            }
            Spacer(Modifier.weight(1f))
            if (n > 0) Text("$n", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Muted)
        }
        if (n > 0) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                entries.take(3).forEachIndexed { i, e ->
                    Poster(e.poster, Modifier.offset(x = (-8 * i).dp).size(width = 28.dp, height = 42.dp).clip(RoundedCornerShape(5.dp)))
                }
                if (n > 3) Text("+${n - 3}", Modifier.offset(x = (-12).dp).padding(start = 4.dp), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Muted)
            }
        }
    }
}

@Composable
private fun Poster(url: String?, modifier: Modifier) {
    if (url == null) Box(modifier.background(Color.White.copy(alpha = 0.1f)))
    else NuvioAsyncImage(model = url, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

private fun formatDayLong(iso: String): String {
    val m = iso.substring(5, 7).toIntOrNull() ?: return iso
    val d = iso.substring(8, 10).toIntOrNull() ?: return iso
    val wd = dayOfWeekMondayFirst(iso)?.let { WeekdayLong[it] } ?: ""
    return "$wd, ${MonthNames[m - 1]} $d"
}

private fun subtitle(e: ReleaseEntry): String {
    if (!e.isTv) return "Movie release"
    val parts = mutableListOf<String>()
    e.seasonNumber?.let { parts += "S$it" }
    val eps = e.episodeNumbers
    if (eps.size == 1) parts += "E${eps[0]}" else if (eps.size > 1) parts += "E${eps.min()}–E${eps.max()}"
    if (eps.size <= 1 && e.episodeTitle != null) parts += "“${e.episodeTitle}”"
    return parts.joinToString(" · ").ifEmpty { "New episode" }
}

@Composable
private fun DayPanel(date: String, entries: List<ReleaseEntry>, isToday: Boolean, onOpen: (ReleaseEntry) -> Unit, modifier: Modifier) {
    val lead = entries.firstOrNull()?.takeIf { it.backdrop != null }
    val shows = entries.count { it.isTv }
    val movies = entries.size - shows
    GlassBox(modifier) {
        Column {
            if (lead != null) {
                Box(Modifier.fillMaxWidth().aspectRatio(2f).clickable { onOpen(lead) }) {
                    NuvioAsyncImage(model = lead.backdrop, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66000000), Color(0xF0050505)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Text("SPOTLIGHT", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, color = Color.White.copy(alpha = 0.7f))
                        Text(lead.title, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle(lead), fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatDayLong(date), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (isToday) {
                        Spacer(Modifier.width(8.dp))
                        Text("Today", Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        listOfNotNull(
                            shows.takeIf { it > 0 }?.let { "$it ${if (it == 1) "show" else "shows"}" },
                            movies.takeIf { it > 0 }?.let { "$it ${if (it == 1) "movie" else "movies"}" },
                        ).joinToString(" · "),
                        fontSize = 12.sp, color = Muted,
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (entries.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Nothing airs on this day", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Pick another date on the calendar", fontSize = 12.sp, color = Muted)
                    }
                } else {
                    (if (lead != null) entries.drop(1) else entries).forEach { EntryRow(it) { onOpen(it) } }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(e: ReleaseEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Poster(e.poster, Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(e.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle(e), fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            if (e.isTv) "SHOW" else "MOVIE",
            Modifier.clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun ListView(byDate: Map<String, List<ReleaseEntry>>, today: String, loading: Boolean, onOpen: (ReleaseEntry) -> Unit) {
    if (loading) {
        GlassBox(Modifier.fillMaxWidth().height(256.dp)) {}
        return
    }
    if (byDate.isEmpty()) {
        GlassBox(Modifier.fillMaxWidth()) {
            Text("Nothing airs this month", Modifier.fillMaxWidth().padding(vertical = 64.dp), color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        byDate.keys.sorted().forEach { d ->
            GlassBox(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDayLong(d), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (d == today) {
                            Spacer(Modifier.width(8.dp))
                            Text("TODAY", Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        }
                        Spacer(Modifier.weight(1f))
                        Text("${byDate[d]!!.size}", fontSize = 12.sp, color = Muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    byDate[d]!!.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { e -> Box(Modifier.weight(1f)) { EntryRow(e) { onOpen(e) } } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}
