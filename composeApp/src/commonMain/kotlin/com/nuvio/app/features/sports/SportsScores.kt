package com.nuvio.app.features.sports

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Game state as ESPN reports it. */
enum class SportsScoreState { Upcoming, Live, Final }

data class SportsScoreTeam(
    val name: String,
    val shortName: String,
    val abbreviation: String?,
    val logo: String?,
    val score: String?,
)

/** One fixture or result from ESPN's public scoreboard. */
data class SportsScoreEvent(
    val id: String,
    val leagueLabel: String,
    val sportKey: String,
    /** ISO-8601 start time, as ESPN sends it (UTC). */
    val startTime: String,
    val state: SportsScoreState,
    /** ESPN's short status line, such as "45'", "Q3 5:12", "FT" or "Sat, December 20th at 3:00 PM EST". */
    val detail: String,
    val home: SportsScoreTeam,
    val away: SportsScoreTeam,
)

/** A league on ESPN's public scoreboard API, grouped under one of the Sports tab's filters. */
internal data class EspnLeague(val sportKey: String, val path: String, val label: String)

internal val EspnLeagues: List<EspnLeague> = listOf(
    EspnLeague("football", "soccer/eng.1", "Premier League"),
    EspnLeague("football", "soccer/uefa.champions", "Champions League"),
    EspnLeague("football", "soccer/esp.1", "LaLiga"),
    EspnLeague("football", "soccer/ita.1", "Serie A"),
    EspnLeague("football", "soccer/ger.1", "Bundesliga"),
    EspnLeague("football", "soccer/fra.1", "Ligue 1"),
    EspnLeague("football", "soccer/usa.1", "MLS"),
    EspnLeague("basketball", "basketball/nba", "NBA"),
    EspnLeague("basketball", "basketball/mens-college-basketball", "NCAA Basketball"),
    EspnLeague("american_football", "football/nfl", "NFL"),
    EspnLeague("american_football", "football/college-football", "NCAA Football"),
    EspnLeague("hockey", "hockey/nhl", "NHL"),
    EspnLeague("baseball", "baseball/mlb", "MLB"),
    EspnLeague("mma", "mma/ufc", "UFC"),
)

/**
 * Fixtures and scores from ESPN's public, signed-out scoreboard (the same feed VyseTV reads). Each league loads on
 * its own with a short time limit, so one slow league never holds up the rest.
 */
object SportsScoresRepository {
    private const val BASE_URL = "https://site.api.espn.com/apis/site/v2/sports/"
    private const val LEAGUE_TIMEOUT_MS = 6_000L
    private const val CACHE_MS = 60_000L

    private val log = Logger.withTag("SportsScores")
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<String, Pair<Long, List<SportsScoreEvent>>>()

    /** Scores for [sportKey] (null = every league), live games first, then upcoming by start time, then results. */
    suspend fun load(sportKey: String?, nowMs: Long, forceRefresh: Boolean = false): List<SportsScoreEvent> =
        withContext(Dispatchers.Default) {
            val leagues = EspnLeagues.filter { sportKey == null || it.sportKey == sportKey }
            coroutineScope {
                leagues.map { league ->
                    async { loadLeague(league, nowMs, forceRefresh) }
                }.awaitAll()
            }.flatten().sortedWith(scoreOrder)
        }

    private suspend fun loadLeague(league: EspnLeague, nowMs: Long, forceRefresh: Boolean): List<SportsScoreEvent> {
        val cached = cache[league.path]
        if (!forceRefresh && cached != null && nowMs - cached.first < CACHE_MS) return cached.second
        return try {
            val body = withTimeoutOrNull(LEAGUE_TIMEOUT_MS) { httpGetText("$BASE_URL${league.path}/scoreboard") }
                ?: return cached?.second.orEmpty()
            val events = parseEspnScoreboard(body, league, json)
            cache[league.path] = nowMs to events
            events
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.w { "ESPN ${league.path} failed: ${error.message}" }
            cached?.second.orEmpty()
        }
    }

    private val scoreOrder = compareBy<SportsScoreEvent>(
        {
            when (it.state) {
                SportsScoreState.Live -> 0
                SportsScoreState.Upcoming -> 1
                SportsScoreState.Final -> 2
            }
        },
        { if (it.state == SportsScoreState.Final) "" else it.startTime },
    ).thenByDescending { if (it.state == SportsScoreState.Final) it.startTime else "" }
}

internal fun parseEspnScoreboard(body: String, league: EspnLeague, json: Json = Json): List<SportsScoreEvent> {
    val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
    val events = root["events"] as? JsonArray ?: return emptyList()
    return events.mapNotNull { element ->
        val event = element as? JsonObject ?: return@mapNotNull null
        val competition = (event["competitions"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
        val competitors = (competition["competitors"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (competitors.size < 2) return@mapNotNull null
        val home = competitors.firstOrNull { it.string("homeAway") == "home" } ?: competitors[0]
        val away = competitors.firstOrNull { it !== home } ?: return@mapNotNull null
        val status = (competition["status"] as? JsonObject) ?: (event["status"] as? JsonObject)
        val type = status?.get("type") as? JsonObject
        val state = when (type?.string("state")) {
            "in" -> SportsScoreState.Live
            "post" -> SportsScoreState.Final
            else -> SportsScoreState.Upcoming
        }
        SportsScoreEvent(
            id = event.string("id") ?: return@mapNotNull null,
            leagueLabel = league.label,
            sportKey = league.sportKey,
            startTime = event.string("date") ?: competition.string("date").orEmpty(),
            state = state,
            detail = type?.string("shortDetail") ?: type?.string("detail").orEmpty(),
            home = home.toTeam(showScore = state != SportsScoreState.Upcoming),
            away = away.toTeam(showScore = state != SportsScoreState.Upcoming),
        )
    }
}

private fun JsonObject.toTeam(showScore: Boolean): SportsScoreTeam {
    val team = (this["team"] as? JsonObject) ?: (this["athlete"] as? JsonObject)
    val name = team?.string("displayName") ?: team?.string("name") ?: "?"
    val logo = team?.string("logo")
        ?: ((team?.get("logos") as? JsonArray)?.firstOrNull() as? JsonObject)?.string("href")
        ?: ((team?.get("flag") as? JsonObject)?.string("href"))
    return SportsScoreTeam(
        name = name,
        shortName = team?.string("shortDisplayName") ?: name,
        abbreviation = team?.string("abbreviation"),
        logo = logo,
        score = if (showScore) string("score") else null,
    )
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonElement)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }

private val NON_ALNUM = Regex("[^a-z0-9]+")

private fun String.matchTokens(): String = lowercase().replace(NON_ALNUM, " ").trim()

private val COMMON_SUFFIXES = setOf("fc", "cf", "sc", "afc", "the", "de", "club")

/** Words that identify a team in a stream title: its full name, short name and nickname, minus "FC" and the like. */
internal fun SportsScoreTeam.nameKeys(): List<String> {
    val candidates = listOfNotNull(name, shortName, abbreviation?.takeIf { it.length >= 3 })
        .map { it.matchTokens() }
        .flatMap { value ->
            val words = value.split(' ').filter { it.isNotBlank() && it !in COMMON_SUFFIXES }
            listOfNotNull(words.joinToString(" ").takeIf { it.isNotBlank() }, words.lastOrNull()?.takeIf { it.length >= 4 })
        }
    return candidates.distinct()
}

/**
 * How well [title] names both teams of [event]: null when either team is missing, otherwise the length of the
 * longest name matched for each team added together, so "Manchester United" beats a bare "United".
 */
internal fun SportsScoreEvent.matchScore(title: String): Int? {
    val normalized = " ${title.matchTokens()} "
    fun SportsScoreTeam.best(): Int? = nameKeys().filter { key -> " $key " in normalized }.maxOfOrNull { it.length }
    val home = home.best() ?: return null
    val away = away.best() ?: return null
    return home + away
}

/** True when [title] names both teams of [event]: how a fixture is matched to the stream showing it. */
internal fun SportsScoreEvent.matchesTitle(title: String): Boolean = matchScore(title) != null

/** The listing in [items] that names this game's teams best, or null. */
internal fun SportsScoreEvent.findStream(items: List<MetaPreview>): MetaPreview? =
    items.mapNotNull { item -> matchScore(item.name)?.let { item to it } }.maxByOrNull { it.second }?.first

private const val DAY_MS = 86_400_000L
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** Milliseconds since the epoch for ESPN's ISO time ("2026-12-20T15:00Z"), or null. */
internal fun parseEspnTimeMs(value: String): Long? {
    val normalized = if (Regex("T\\d{2}:\\d{2}Z$").containsMatchIn(value)) value.dropLast(1) + ":00Z" else value
    return runCatching { kotlin.time.Instant.parse(normalized).toEpochMilliseconds() }.getOrNull()
}

/** The device's current offset from UTC in ms, worked out from the start of today in local time. */
internal fun localUtcOffsetMs(nowMs: Long): Long {
    val today = com.nuvio.app.features.watchprogress.CurrentDateProvider.todayIsoDate()
    val localMidnight = com.nuvio.app.features.watchprogress.CurrentDateProvider.localStartOfDayEpochMs(today) ?: return 0L
    val utcMidnight = parseEspnTimeMs("${today}T00:00:00Z") ?: return 0L
    return utcMidnight - localMidnight
}

/** Kick-off in the device's time: "Today 20:30", "Tomorrow 01:00" or "Dec 24 18:00". */
internal fun formatKickoff(startTime: String, nowMs: Long, todayLabel: String, tomorrowLabel: String): String? {
    val startMs = parseEspnTimeMs(startTime) ?: return null
    val offset = localUtcOffsetMs(nowMs)
    val local = startMs + offset
    val dayIndex = local.floorDiv(DAY_MS)
    val todayIndex = (nowMs + offset).floorDiv(DAY_MS)
    val minuteOfDay = local.mod(DAY_MS) / 60_000L
    val clock = "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"
    val day = when (dayIndex - todayIndex) {
        0L -> todayLabel
        1L -> tomorrowLabel
        else -> {
            val iso = runCatching { kotlin.time.Instant.fromEpochMilliseconds(local).toString() }.getOrNull() ?: return clock
            val month = iso.substring(5, 7).toIntOrNull()?.let { MONTHS.getOrNull(it - 1) } ?: return clock
            "$month ${iso.substring(8, 10).trimStart('0')}"
        }
    }
    return "$day $clock"
}
