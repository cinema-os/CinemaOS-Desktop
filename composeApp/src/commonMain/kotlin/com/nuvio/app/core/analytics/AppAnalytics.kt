package com.nuvio.app.core.analytics

import com.nuvio.app.core.sync.AppForegroundMonitor
import com.nuvio.app.core.sync.AppVisibility
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.cinemaos.CinemaOsAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal expect object AnalyticsPlatform {
    val platform: String
    val appVersion: String
    val os: String
    val osVersion: String
    val device: String
    val language: String

    fun load(key: String): String?
    fun save(key: String, value: String?)
}

@Serializable
internal data class SourceCount(val plays: Int = 0, val failures: Int = 0)

@Serializable
internal data class UsageCounts(
    val sessions: Int = 0,
    val minutes: Int = 0,
    val watchMinutes: Int = 0,
    val sources: Map<String, SourceCount> = emptyMap(),
) {
    val isEmpty: Boolean get() = this == UsageCounts()

    fun withSource(name: String, plays: Int = 0, failures: Int = 0): UsageCounts {
        val old = sources[name] ?: SourceCount()
        return copy(sources = sources + (name to SourceCount(old.plays + plays, old.failures + failures)))
    }

    /** What is left after [sent] reached the website. */
    operator fun minus(sent: UsageCounts): UsageCounts = UsageCounts(
        sessions = (sessions - sent.sessions).coerceAtLeast(0),
        minutes = (minutes - sent.minutes).coerceAtLeast(0),
        watchMinutes = (watchMinutes - sent.watchMinutes).coerceAtLeast(0),
        sources = sources.mapValues { (name, count) ->
            val gone = sent.sources[name] ?: SourceCount()
            SourceCount(
                (count.plays - gone.plays).coerceAtLeast(0),
                (count.failures - gone.failures).coerceAtLeast(0),
            )
        }.filterValues { it != SourceCount() },
    )

    /** The most the website accepts at once, for a device that was offline for very long. */
    fun limited(): UsageCounts = UsageCounts(
        sessions = sessions.coerceAtMost(1_000),
        minutes = minutes.coerceAtMost(20_000),
        watchMinutes = watchMinutes.coerceAtMost(20_000),
        sources = sources.entries.take(60).associate { (name, count) ->
            name to SourceCount(count.plays.coerceAtMost(2_000), count.failures.coerceAtMost(2_000))
        },
    )
}

@Serializable
private data class UsageReport(
    val installId: String,
    val sessionId: Int,
    val newInstall: Boolean,
    val platform: String,
    val version: String,
    val os: String,
    val osVersion: String,
    val device: String,
    val language: String,
    val signedIn: Boolean,
    val sessions: Int,
    val minutes: Int,
    val watchMinutes: Int,
    val sources: List<ReportedSource>,
)

@Serializable
private data class ReportedSource(val name: String, val plays: Int, val failures: Int)

private val builtInSource = Regex("[A-Za-z0-9 .&+-]{1,40}")

/** Only built-in sources are named: an add-on or home server can carry a private name. */
internal fun analyticsSourceName(providerName: String): String {
    val name = providerName.trim()
    val builtIn = name.substringAfter("CinemaOS · ", "").trim()
    return when {
        builtIn.matches(builtInSource) -> builtIn
        name == "CinemaOS Sources" -> name
        else -> "Other add-on or plugin"
    }
}

/**
 * Counts how the app is used and sends the totals to the CinemaOS website, which passes them to
 * Google Analytics: no titles, links or account details. The install id is random, and turning this off forgets it.
 */
internal object AppAnalytics {
    private const val ENDPOINT = "https://cinemaos.in/api/apps/analytics"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_INSTALL = "install_id"
    private const val KEY_REPORTED = "install_reported"
    private const val KEY_COUNTS = "counts"
    private const val REPORT_EVERY_MINUTES = 30
    private val newSessionAfter = 30.minutes
    private val minReportGap = 50.seconds
    private val playingWindow: Duration = 70.seconds

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reporting = Mutex()
    private val counts = MutableStateFlow(UsageCounts())

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private var loaded = false
    private var sessionStarted = false
    private var sessionId = newSessionId()
    private var leftAt: TimeMark? = null
    private var lastReportAt: TimeMark? = null
    private var lastPlayingAt: TimeMark? = null
    private var playedKey: String? = null
    private var failedKey: String? = null

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        _enabled.value = AnalyticsPlatform.load(KEY_ENABLED) != "false"
        AnalyticsPlatform.load(KEY_COUNTS)?.let { saved ->
            runCatching { json.decodeFromString<UsageCounts>(saved) }.getOrNull()?.let { counts.value = it }
        }
    }

    fun setEnabled(enabled: Boolean) {
        ensureLoaded()
        _enabled.value = enabled
        AnalyticsPlatform.save(KEY_ENABLED, enabled.toString())
        if (!enabled) {
            counts.value = UsageCounts()
            AnalyticsPlatform.save(KEY_COUNTS, null)
            AnalyticsPlatform.save(KEY_INSTALL, null)
            AnalyticsPlatform.save(KEY_REPORTED, null)
        }
    }

    /** Runs for as long as the app's main screen does. */
    suspend fun run() {
        ensureLoaded()
        AppForegroundMonitor.events().collectLatest { visibility ->
            val inFront = visibility == AppVisibility.Foreground
            if (inFront) {
                if (!sessionStarted || (leftAt?.elapsedNow() ?: Duration.ZERO) > newSessionAfter) {
                    sessionStarted = true
                    sessionId = newSessionId()
                    count { it.copy(sessions = it.sessions + 1) }
                }
                delay(5_000)
                report()
            } else if (sessionStarted) {
                leftAt = TimeSource.Monotonic.markNow()
                report()
            }
            var open = 0
            while (true) {
                delay(60_000)
                val playing = lastPlayingAt?.let { it.elapsedNow() < playingWindow } == true
                // A video can keep playing in a window that is not in front.
                if (!inFront && !playing) break
                count { it.copy(minutes = it.minutes + 1, watchMinutes = it.watchMinutes + if (playing) 1 else 0) }
                persist()
                if (++open % REPORT_EVERY_MINUTES == 0) report()
            }
        }
    }

    /** Called with every player update while a video plays. [key] tells one link from the next and stays here. */
    fun onPlaying(key: String, providerName: String) {
        lastPlayingAt = TimeSource.Monotonic.markNow()
        if (playedKey == key) return
        playedKey = key
        failedKey = null
        count { it.withSource(analyticsSourceName(providerName), plays = 1) }
    }

    fun onSourceFailed(key: String, providerName: String) {
        if (failedKey == key) return
        failedKey = key
        count { it.withSource(analyticsSourceName(providerName), failures = 1) }
    }

    private fun count(change: (UsageCounts) -> UsageCounts) {
        ensureLoaded()
        if (_enabled.value) counts.update(change)
    }

    private suspend fun persist() = withContext(Dispatchers.Default) {
        if (_enabled.value) AnalyticsPlatform.save(KEY_COUNTS, json.encodeToString(counts.value))
    }

    private fun newSessionId(): Int = Random.nextInt(1, Int.MAX_VALUE)

    @OptIn(ExperimentalUuidApi::class)
    private fun installId(): String = AnalyticsPlatform.load(KEY_INSTALL)
        ?: Uuid.random().toString().also { AnalyticsPlatform.save(KEY_INSTALL, it) }

    private fun report() {
        if (!_enabled.value || lastReportAt?.let { it.elapsedNow() < minReportGap } == true) return
        lastReportAt = TimeSource.Monotonic.markNow()
        scope.launch {
            if (!reporting.tryLock()) return@launch
            try {
                val sent = counts.value.limited()
                val body = UsageReport(
                    installId = installId(),
                    sessionId = sessionId,
                    newInstall = AnalyticsPlatform.load(KEY_REPORTED) == null,
                    platform = AnalyticsPlatform.platform,
                    version = AnalyticsPlatform.appVersion.ifBlank { "dev" }.take(30),
                    os = AnalyticsPlatform.os.take(200),
                    osVersion = AnalyticsPlatform.osVersion.take(200),
                    device = AnalyticsPlatform.device.take(200),
                    language = AnalyticsPlatform.language.take(12),
                    signedIn = CinemaOsAccount.service.session.value != null,
                    sessions = sent.sessions,
                    minutes = sent.minutes,
                    watchMinutes = sent.watchMinutes,
                    sources = sent.sources.map { (name, count) -> ReportedSource(name, count.plays, count.failures) },
                )
                httpPostJson(ENDPOINT, json.encodeToString(body))
                counts.update { it - sent }
                if (_enabled.value) AnalyticsPlatform.save(KEY_REPORTED, "true")
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                // Offline or the website is down: the counts stay for the next report.
            } finally {
                reporting.unlock()
                persist()
            }
        }
    }
}
