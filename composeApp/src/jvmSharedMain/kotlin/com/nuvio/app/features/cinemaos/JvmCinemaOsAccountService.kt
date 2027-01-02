package com.nuvio.app.features.cinemaos

import androidx.compose.ui.graphics.ImageBitmap
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.profiles.MAX_PROFILES
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.watching.application.WatchingActions
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private const val SITE_BASE_URL = "https://cinemaos.in"

/** Public Firebase web client key (same value as the website's lib/firebase.ts, project cinemaos-v3); not a secret. */
private const val FIREBASE_WEB_API_KEY = "AIzaSyAW0OmHCatRci3Qksp0ApnGEw0O3YdATlo"

private const val TAG = "CinemaOsAccount"

private class CinemaOsAuthException(val code: String) : Exception(code)

/**
 * Shared (Android and desktop) implementation of the CinemaOS account: device login against the website's /api/device routes
 * routes, Firebase custom-token sign-in over the Identity Toolkit REST API (no Firebase SDK), and
 * Continue Watching / Watchlist sync against /api/watch-history and /api/watchlist (Bearer ID token).
 * Ported from the CinemaOS TV app (core/cinemaos/account/), which mirrors the website's
 * continue-watching-service.ts, watchlist-service.ts and storage.ts write queue.
 *
 * Content ids: the site uses TMDB ids; the app keys content by IMDb id ("tt...") with "tmdb:<id>" as
 * fallback. Anime rows from the site (media_type "anime", AniList ids) are ignored on mobile.
 * Pulls write through the repositories' external-apply paths so nothing echoes back to the site.
 *
 * Profiles: the website has no profile concept, so every pushed row carries a client-side marker
 * (see [CinemaOsProfileMarker]). Pulls only apply rows whose marker matches the active local profile;
 * unmarked rows (website writes, pre-profile data) belong to profile "1". The server's row id has no
 * profile in it and its upsert never rewrites `description`, so the first profile to write a title
 * owns that row: pushes/deletes for a row owned by another profile are skipped (kept local only).
 */
open class JvmCinemaOsAccountService internal constructor(
    private val platform: CinemaOsPlatform,
) : CinemaOsAccountService {
    private val store = platform.sessionStore
    private val http = OkHttpClient.Builder().dns(com.nuvio.app.core.network.IPv4FirstDns()).build()
    private val json = "application/json".toMediaType()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = platform.syncPrefs

    private var stored: CinemaOsStoredSession? = store.load()
    private val _session = MutableStateFlow(stored?.toPublic())
    override val session: StateFlow<CinemaOsAccountSession?> = _session.asStateFlow()
    override val isSupported: Boolean = true

    private val _lastSyncedAt = MutableStateFlow(prefs.getLong(K_LAST_SYNC, 0L))
    override val lastSyncedAt: StateFlow<Long> = _lastSyncedAt.asStateFlow()
    private val _isSyncing = MutableStateFlow(false)
    override val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val refreshMutex = Mutex()
    private val pullMutex = Mutex()
    private val flushMutex = Mutex()
    private val queueLock = Any()
    private val lastPushAt = ConcurrentHashMap<String, Long>()
    private val pendingPush = ConcurrentHashMap<String, Pair<WatchProgressEntry, Int>>()

    private fun CinemaOsStoredSession.toPublic() = CinemaOsAccountSession(label = label, uid = uid, displayName = displayName)
    private val isSignedIn: Boolean get() = stored != null

    /** Pulls when a user signs in (and on app start if already signed in); then every 10 minutes. */
    fun start() {
        scope.launch {
            _session.map { it?.uid }.distinctUntilChanged().collect { uid ->
                if (uid != null) pullAll()
            }
        }
        scope.launch {
            while (true) {
                delay(PERIODIC_SYNC_MS)
                if (isSignedIn) pullAll()
            }
        }
        // Switching profile reloads Continue Watching / library from the cloud for the new profile.
        scope.launch {
            ProfileRepository.state.map { it.activeProfile?.profileIndex }
                .distinctUntilChanged()
                .drop(1)
                .collect { index -> if (index != null && isSignedIn) pullAll() }
        }
    }

    // ---------------------------------------------------------------- Profiles

    private fun activeProfileIndex(): Int = ProfileRepository.activeProfileId

    private fun profileName(index: Int): String =
        ProfileRepository.state.value.profiles.firstOrNull { it.profileIndex == index }?.name.orEmpty()

    /** Per-profile key for local bookkeeping; profile 1 keeps the pre-profile key so existing data carries over. */
    private fun profileKey(base: String, index: Int): String = if (index == 1) base else base + "_p" + index

    // ---------------------------------------------------------------- Auth

    override suspend fun startDeviceLogin(): Result<CinemaOsDeviceCode> = runCatching {
        val res = postJson(
            "$SITE_BASE_URL/api/device/start",
            JSONObject().put("deviceName", platform.deviceName),
        )
        CinemaOsDeviceCode(
            deviceCode = res.getString("deviceCode"),
            userCode = res.getString("userCode"),
            verificationUrl = "$SITE_BASE_URL/tv-login",
            verificationUrlComplete = "$SITE_BASE_URL/tv-login?code=${res.getString("userCode")}",
            expiresInSec = res.optInt("expiresIn", 600),
            intervalSec = res.optInt("interval", 5).coerceAtLeast(1),
        )
    }

    override suspend fun pollDeviceLogin(deviceCode: String): Result<CinemaOsPollResult> = runCatching {
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$SITE_BASE_URL/api/device/poll")
                .post(JSONObject().put("deviceCode", deviceCode).toString().toRequestBody(json))
                .build()
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                val o = runCatching { JSONObject(text) }.getOrNull()
                when (o?.optString("status")) {
                    "approved" -> CinemaOsPollResult.Approved(o.getString("customToken"))
                    "pending" -> CinemaOsPollResult.Pending
                    "slow_down" -> CinemaOsPollResult.SlowDown
                    "expired" -> CinemaOsPollResult.Expired
                    "denied" -> CinemaOsPollResult.Denied
                    else -> when (r.code) {
                        410 -> CinemaOsPollResult.Expired
                        429 -> CinemaOsPollResult.SlowDown
                        403 -> CinemaOsPollResult.Denied
                        else -> throw CinemaOsAuthException("HTTP_${r.code}")
                    }
                }
            }
        }
    }

    override suspend fun completeSignIn(customToken: String): Result<Unit> = runCatching {
        val key = FIREBASE_WEB_API_KEY
        val res = postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken?key=$key",
            JSONObject().put("token", customToken).put("returnSecureToken", true),
        )
        val idToken = res.getString("idToken")
        val lookup = runCatching {
            postJson(
                "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=$key",
                JSONObject().put("idToken", idToken),
            ).optJSONArray("users")?.optJSONObject(0)
        }.getOrNull()
        val label = lookup?.optString("email")?.takeIf { it.isNotBlank() }
            ?: lookup?.optString("displayName")?.takeIf { it.isNotBlank() }
            ?: "CinemaOS account"
        val uid = lookup?.optString("localId")?.takeIf { it.isNotBlank() }
            ?: res.optString("localId").takeIf { it.isNotBlank() }
            ?: throw CinemaOsAuthException("NO_UID")
        val session = CinemaOsStoredSession(
            label = label,
            displayName = lookup?.optString("displayName")?.takeIf(String::isNotBlank),
            uid = uid,
            refreshToken = res.getString("refreshToken"),
            idToken = idToken,
            idTokenExpiresAtMs = expiry(res.optString("expiresIn")),
        )
        store.save(session)
        stored = session
        _session.value = session.toPublic()
    }

    override fun signOut() {
        store.clear()
        stored = null
        _session.value = null
        pendingPush.clear()
        lastPushAt.clear()
        synchronized(queueLock) {
            val edit = prefs.edit()
                .remove(K_QUEUE)
                .remove(K_HISTORY_OWNERS)
                .remove(K_WATCHLIST_OWNERS)
                .remove(K_LAST_SYNC)
            for (index in 1..MAX_PROFILES) {
                edit.remove(profileKey(K_SYNCED_HISTORY, index))
                edit.remove(profileKey(K_TICKED_HISTORY, index))
                edit.remove(profileKey(K_FULL_HISTORY_AT, index))
                edit.remove(profileKey(K_SYNCED_WATCHLIST, index))
                edit.remove(profileKey(K_CLEAR_HISTORY_AT, index))
                edit.remove(profileKey(K_LOCAL_UPLOADED, index))
            }
            // Only what is saved from here on belongs to whoever signs in next.
            edit.putLong(K_SIGNED_OUT_AT, System.currentTimeMillis())
            edit.apply()
        }
        _lastSyncedAt.value = 0L
    }

    /** Returns a valid Firebase ID token (refreshing when near expiry), or null when signed out/failed. */
    private suspend fun getIdToken(forceRefresh: Boolean = false): String? = refreshMutex.withLock {
        val current = stored ?: return null
        if (!forceRefresh && current.idToken.isNotBlank() &&
            System.currentTimeMillis() < current.idTokenExpiresAtMs - 60_000L
        ) {
            return current.idToken
        }
        runCatching {
            val res = withContext(Dispatchers.IO) {
                val form = FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", current.refreshToken)
                    .build()
                val req = Request.Builder()
                    .url("https://securetoken.googleapis.com/v1/token?key=$FIREBASE_WEB_API_KEY")
                    .post(form)
                    .build()
                http.newCall(req).execute().use { r ->
                    val text = r.body?.string().orEmpty()
                    if (!r.isSuccessful) throw CinemaOsAuthException(errorCode(text, r.code))
                    JSONObject(text)
                }
            }
            val updated = current.copy(
                idToken = res.getString("id_token"),
                refreshToken = res.optString("refresh_token", current.refreshToken),
                idTokenExpiresAtMs = expiry(res.optString("expires_in")),
            )
            // Signed out, or signed in to another account, while this was running: keep it that way.
            if (stored?.refreshToken != current.refreshToken) return@runCatching null
            store.save(updated)
            stored = updated
            updated.idToken
        }.getOrElse { error ->
            // A revoked/invalid refresh token means the session is dead; network errors keep it.
            if (error is CinemaOsAuthException &&
                (error.code.contains("TOKEN_EXPIRED") || error.code.contains("USER_DISABLED") ||
                    error.code.contains("USER_NOT_FOUND") || error.code.contains("INVALID_REFRESH_TOKEN")) &&
                stored?.refreshToken == current.refreshToken
            ) {
                signOut()
            }
            null
        }
    }

    private suspend fun postJson(url: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(json)).build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw CinemaOsAuthException(errorCode(text, r.code))
            JSONObject(text)
        }
    }

    private fun errorCode(text: String, httpCode: Int): String =
        runCatching { JSONObject(text).getJSONObject("error").getString("message") }
            .getOrDefault("HTTP_$httpCode")

    private fun expiry(expiresInSeconds: String): Long =
        System.currentTimeMillis() + (expiresInSeconds.toLongOrNull() ?: 3600L) * 1000L

    override fun qrCode(content: String): ImageBitmap? = platform.qrCode(content)

    // ---------------------------------------------------------------- Sync

    override fun syncNow() {
        if (!isSignedIn) return
        scope.launch { pullAll() }
    }

    /** flush the write queue, then pull history + watchlist. */
    private suspend fun pullAll() = pullMutex.withLock {
        _isSyncing.value = true
        try {
            flushQueue()
            val view = runCatching { if (finishHistoryClear()) pullHistory() else null }
                .onFailure { platform.logWarning(TAG, "history pull failed", it) }
            val b = runCatching { pullWatchlist() }.onFailure { platform.logWarning(TAG, "watchlist pull failed", it) }.isSuccess
            view.getOrNull()?.takeIf { b }?.let { loaded ->
                runCatching { uploadLocalData(loaded) }.onFailure { platform.logWarning(TAG, "upload of saved data failed", it) }
            }
            if (view.isSuccess || b) {
                val now = System.currentTimeMillis()
                prefs.edit().putLong(K_LAST_SYNC, now).apply()
                _lastSyncedAt.value = now
            }
        } finally {
            _isSyncing.value = false
        }
    }

    /** Mirrors continue-watching-service buildDocId: season/episode suffix only when non-zero. */
    private fun historyDocId(uid: String, mediaType: String, mediaId: String, season: Int?, episode: Int?) =
        "${uid}_${mediaType}_${mediaId}" +
            (if (season != null && season != 0) "_s$season" else "") +
            (if (episode != null && episode != 0) "_e$episode" else "")

    /** Mirrors watchlist-service buildDocId. */
    private fun watchlistDocId(uid: String, movieType: String, mediaId: String) = "${uid}_${movieType}_$mediaId"

    // ---- Anime: the website stores AniList ids, the anime catalog here uses Kitsu ids ----

    private fun isAnimeId(contentId: String): Boolean = contentId.substringBefore(':', "") in ANIME_ID_PREFIXES

    private val missingIds = ConcurrentHashMap.newKeySet<String>()

    /** [id] of [source] as an id of [target]: null when there is none or it could not be looked up. */
    private suspend fun mappedAnimeId(source: String, id: String, target: String): String? {
        if (id.toIntOrNull() == null) return null
        val key = "anime_${source}_$id"
        prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let { return it }
        if (key in missingIds) return null
        val text = withContext(Dispatchers.IO) {
            val request = Request.Builder().url("https://arm.haglund.dev/api/v2/ids?source=$source&id=$id").get().build()
            http.newCall(request).execute().use { r ->
                if (r.isSuccessful) r.body?.string().orEmpty() else if (r.code == 404) "" else throw IOException("ids ${r.code}")
            }
        }
        val mapped = runCatching { JSONObject(text) }.getOrNull()
            ?.opt(target)?.toString()?.takeIf { it.toIntOrNull() != null }
        if (mapped == null) missingIds += key else prefs.edit().putString(key, mapped).apply()
        return mapped
    }

    /** Website type ("movie", "tv" or "anime") and id of a title here, or null when the website cannot hold it. */
    private suspend fun cloudRef(
        contentId: String,
        isSeries: Boolean,
        tmdbId: Int? = null,
        imdbId: String? = null,
    ): Pair<String, String>? {
        if (isAnimeId(contentId)) {
            val id = contentId.substringAfter(':').substringBefore(':')
            val anilist = if (contentId.startsWith("kitsu:")) mappedAnimeId("kitsu", id, "anilist") else id
            return anilist?.takeIf { it.toIntOrNull() != null }?.let { "anime" to it }
        }
        val type = if (isSeries) "tv" else "movie"
        val id = tmdbId?.toString() ?: TmdbService.ensureTmdbId(contentId, type, imdbId) ?: return null
        return type to id
    }

    private fun isSeriesEntry(e: WatchProgressEntry): Boolean =
        e.parentMetaType.lowercase() in SERIES_TYPES || e.seasonNumber != null

    /** Anime rows carry no season. */
    private fun historyDocId(uid: String, ref: Pair<String, String>, e: WatchProgressEntry): String =
        historyDocId(uid, ref.first, ref.second, e.seasonNumber.takeIf { ref.first != "anime" }, e.episodeNumber)

    // ---- Clearing the whole history ----

    private fun clearPending(profileIndex: Int): Boolean =
        prefs.getLong(profileKey(K_CLEAR_HISTORY_AT, profileIndex), 0L) != 0L

    override fun onHistoryCleared() {
        val uid = stored?.uid ?: return
        val profileIndex = activeProfileIndex()
        pendingPush.keys.removeAll { it.startsWith("$profileIndex|") }
        synchronized(queueLock) {
            saveQueue(
                loadQueue().filterNot {
                    it.uid == uid && it.path == "/api/watch-history" && it.method == "POST" &&
                        runCatching {
                            JSONObject(it.body).getJSONObject("item").optString(CinemaOsProfileMarker.FIELD_PROFILE_ID)
                        }.getOrNull() == profileIndex.toString()
                },
            )
            // Kept until the account is cleared too, so closing the app or being offline only delays it.
            prefs.edit().putLong(profileKey(K_CLEAR_HISTORY_AT, profileIndex), System.currentTimeMillis()).apply()
        }
        scope.launch { pullAll() }
    }

    /**
     * Deletes the rows this profile had when its history was cleared. The website returns the newest
     * rows first and has no "delete all", so this repeats until none are left. False when some are.
     */
    private suspend fun finishHistoryClear(): Boolean {
        val uid = stored?.uid ?: return true
        val profileIndex = activeProfileIndex()
        val key = profileKey(K_CLEAR_HISTORY_AT, profileIndex)
        val clearedAt = prefs.getLong(key, 0L)
        if (clearedAt == 0L) return true
        // Right after the click everything goes; on a later retry keep what was watched since.
        val cutoff = if (System.currentTimeMillis() - clearedAt < CLEAR_NOW_MS) Long.MAX_VALUE else clearedAt + CLEAR_NOW_MS
        repeat(CLEAR_MAX_ROUNDS) {
            val (rows, _) = getJsonArray("/api/watch-history") ?: return false
            val docIds = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.filter { o ->
                CinemaOsProfileMarker.parse(o.optString("description")).profileId == profileIndex.toString() &&
                    toMs(o.opt("watchedAt")) <= cutoff
            }.mapNotNull { o -> o.optString("docId").takeIf { it.startsWith("${uid}_") } }
            if (docIds.isEmpty()) {
                synchronized(queueLock) {
                    // Cleared again meanwhile: that one still has to run.
                    if (prefs.getLong(key, 0L) != clearedAt) return false
                    prefs.edit().remove(key)
                        .remove(profileKey(K_SYNCED_HISTORY, profileIndex))
                        .remove(profileKey(K_TICKED_HISTORY, profileIndex))
                        .apply()
                }
                return true
            }
            for (batch in docIds.chunked(CLEAR_PARALLEL)) {
                val codes = coroutineScope {
                    batch.map { docId ->
                        async { request("DELETE", "/api/watch-history?id=${URLEncoder.encode(docId, "UTF-8")}", null) }
                    }.awaitAll()
                }
                if (codes.any { it !in 200..299 }) return false
            }
        }
        return false
    }

    // ---- What was saved here while signed out ----

    /** The account's history as just loaded: when each row was saved, and the oldest one if there are more. */
    private class HistoryView(val profileIndex: Int, val savedAt: Map<String, Long>, val oldestMs: Long)

    /** Once per sign-in and profile: adds what was watched or saved on this device without an account. */
    private suspend fun uploadLocalData(view: HistoryView) {
        val uid = stored?.uid ?: return
        val profileIndex = view.profileIndex
        val key = profileKey(K_LOCAL_UPLOADED, profileIndex)
        if (prefs.getString(key, null) == uid || activeProfileIndex() != profileIndex) return
        val since = prefs.getLong(K_SIGNED_OUT_AT, 0L)
        // The website stamps rows as they arrive, so the oldest goes first to keep the order.
        val history = WatchProgressRepository.cinemaOsLocalEntries()
            .filter { isPushable(it) && it.lastUpdatedEpochMs > maxOf(since, view.oldestMs) }
            .sortedByDescending { it.lastUpdatedEpochMs }
            .take(UPLOAD_LIMIT)
            .reversed()
        for (e in history) {
            val ref = cloudRef(e.parentMetaId, isSeriesEntry(e)) ?: continue
            if ((view.savedAt[historyDocId(uid, ref, e)] ?: 0L) >= e.lastUpdatedEpochMs) continue
            queueProgress(uid, e, ref, profileIndex)
        }
        val known = loadMap(K_WATCHLIST_OWNERS)
        for (item in LibraryRepository.cinemaOsLocalItems().filter { it.savedAtEpochMs > since }.takeLast(UPLOAD_LIMIT)) {
            if (ServerItemRef.isServerId(item.id)) continue
            val ref = cloudRef(item.id, !item.type.equals("movie", true), item.tmdbId, item.imdbId) ?: continue
            if (watchlistDocId(uid, ref.first, ref.second) in known) continue
            queueLibraryChange(uid, item, ref, added = true, profileIndex)
        }
        if (stored?.uid != uid) return
        prefs.edit().putString(key, uid).apply()
        flushQueue()
    }

    // ---- Pull: watch history ----

    private suspend fun pullHistory(): HistoryView? {
        val uid = stored?.uid ?: return null
        val profileIndex = activeProfileIndex()
        val profileId = profileIndex.toString()
        val (rows, fullView) = loadHistoryRows(profileIndex)
        val pendingIds = pendingDocIds("/api/watch-history", uid)
        val previous = loadMap(profileKey(K_SYNCED_HISTORY, profileIndex))
        val owners: MutableMap<String, String> =
            if (fullView) LinkedHashMap() else LinkedHashMap(loadMap(K_HISTORY_OWNERS))
        val newSynced = LinkedHashMap<String, String>()
        // docId -> time of the finished row that already got its tick, so an untick here stays unticked.
        val ticked = LinkedHashMap(loadMap(profileKey(K_TICKED_HISTORY, profileIndex)))
        val ticks = mutableListOf<WatchProgressEntry>()
        val entries = mutableListOf<WatchProgressEntry>()
        val savedAt = HashMap<String, Long>()
        for (o in rows) {
            val idStr = o.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
            val mediaType = o.optString("media_type", "movie")
            val isAnime = mediaType == "anime"
            val isSeries = mediaType == "tv" || isAnime
            val season = if (isSeries && o.has("season") && !o.isNull("season")) o.optInt("season") else null
            val episode = if (isSeries && o.has("episode") && !o.isNull("episode")) o.optInt("episode") else null
            val docId = o.optString("docId").takeIf { it.isNotBlank() }
                ?: historyDocId(uid, mediaType, idStr, season, episode)
            val owner = CinemaOsProfileMarker.parse(o.optString("description")).profileId
            owners[docId] = owner
            savedAt[docId] = toMs(o.opt("watchedAt"))
            if (owner != profileId) continue // another local profile's row
            val tmdbNum = idStr.toIntOrNull() ?: continue
            val contentId = if (isAnime) {
                // Not reachable right now: leave the row for the next sync instead of filing it twice.
                val kitsu = runCatching { mappedAnimeId("anilist", idStr, "kitsu") }.getOrElse { continue }
                if (kitsu != null) "kitsu:$kitsu" else "anime:$idStr"
            } else {
                resolveContentId(tmdbNum, if (isSeries) "tv" else "movie")
            }
            newSynced[docId] = contentId
            if (docId in pendingIds) continue // a queued local write wins over the cloud snapshot
            val durationMs = (o.optDouble("duration", 0.0) * 1000).toLong()
            val positionMs = (o.optDouble("progress", 0.0) * 1000).toLong()
            if (durationMs <= 0L || positionMs <= 0L) continue
            val watchedAt = toMs(o.opt("watchedAt")).takeIf { it > 0L } ?: System.currentTimeMillis()
            // Anime rows carry no season; the anime catalog files their episodes under season 1.
            val localSeason = season ?: if (isAnime && episode != null) 1 else null
            val videoId = when {
                episode == null || localSeason == null -> contentId
                contentId.startsWith("kitsu:") -> "$contentId:$episode"
                else -> "$contentId:$localSeason:$episode"
            }
            val parentType = if (isAnime) "anime" else if (isSeries) "series" else "movie"
            val entry = WatchProgressEntry(
                contentType = parentType,
                parentMetaId = contentId,
                parentMetaType = parentType,
                videoId = videoId,
                title = o.optString("name").ifBlank { "Unknown" },
                background = backdropUrl(o.optString("backdrop_path")),
                seasonNumber = localSeason,
                episodeNumber = episode,
                lastPositionMs = positionMs,
                durationMs = durationMs,
                lastUpdatedEpochMs = watchedAt,
            )
            entries += entry
            if (entry.isEffectivelyCompleted && watchedAt > (ticked[docId]?.toLongOrNull() ?: 0L)) {
                ticks += entry
                ticked[docId] = watchedAt.toString()
            }
        }
        synchronized(queueLock) { saveMap(K_HISTORY_OWNERS, owners) }
        // The user switched profile mid-pull: these rows belong to the previous profile.
        if (activeProfileIndex() != profileIndex) return null
        // History was cleared here while these rows were loading.
        if (clearPending(profileIndex)) return null
        // applyExternalProgress keeps whichever side is newer and never pushes back.
        if (entries.isNotEmpty()) WatchProgressRepository.applyExternalProgress(entries)
        // Finished episodes get a watched mark of their own, which no later sync takes away.
        WatchingActions.keepWatchedMarks(ticks)
        // Rows pulled earlier that are gone from the cloud (and have no pending write) were deleted
        // elsewhere, so they leave Continue Watching here too. Only trust a full view.
        if (fullView) {
            for ((docId, contentId) in previous) {
                // Still in the cloud but now owned by another profile: keep this profile's local copy.
                if (docId in newSynced || docId in pendingIds || docId in owners) continue
                val (type, season, episode) = historyKeyFromDocId(uid, docId) ?: continue
                if (type == "tv" && (season == null || episode == null)) continue
                if (type == "anime" && episode == null) continue
                WatchProgressRepository.removeExternalProgress(contentId, if (type == "anime") 1 else season, episode)
            }
            ticked.keys.retainAll(newSynced.keys)
            prefs.edit().putLong(profileKey(K_FULL_HISTORY_AT, profileIndex), System.currentTimeMillis()).apply()
        }
        saveMap(profileKey(K_TICKED_HISTORY, profileIndex), ticked)
        saveMap(profileKey(K_SYNCED_HISTORY, profileIndex), if (fullView) newSynced else previous + newSynced)
        return HistoryView(profileIndex, savedAt, if (fullView) 0L else savedAt.values.minOrNull() ?: 0L)
    }

    /**
     * History rows, newest first, and whether that is all of them. The first page holds everything
     * that changed lately; the older pages are read once a day, and only when the server offers them.
     */
    private suspend fun loadHistoryRows(profileIndex: Int): Pair<List<JSONObject>, Boolean> {
        val (first, firstNext) = getJsonArray("/api/watch-history") ?: throw IOException("history not loaded")
        val rows = ArrayList<JSONObject>()
        fun add(page: JSONArray) { for (i in 0 until page.length()) page.optJSONObject(i)?.let { rows += it } }
        add(first)
        var next = firstNext ?: return rows to (first.length() < HISTORY_PAGE_LIMIT)
        val lastFull = prefs.getLong(profileKey(K_FULL_HISTORY_AT, profileIndex), 0L)
        if (System.currentTimeMillis() - lastFull < FULL_HISTORY_INTERVAL_MS) return rows to false
        repeat(HISTORY_MAX_PAGES) {
            // A page that fails to load makes the view incomplete, never "the rest was deleted".
            val (page, following) = getJsonArray("/api/watch-history?offset=$next") ?: return rows to false
            add(page)
            if (following == null) return rows to true
            if (following <= next) return rows to false
            next = following
        }
        return rows to false
    }

    /** Splits "<uid>_<type>_<id>[_s<n>][_e<n>]" into (type, season, episode). */
    private fun historyKeyFromDocId(uid: String, docId: String): Triple<String, Int?, Int?>? {
        var rest = docId.removePrefix("${uid}_")
        if (rest == docId) return null
        var episode: Int? = null
        var season: Int? = null
        Regex("_e(\\d+)$").find(rest)?.let { episode = it.groupValues[1].toInt(); rest = rest.removeSuffix(it.value) }
        Regex("_s(\\d+)$").find(rest)?.let { season = it.groupValues[1].toInt(); rest = rest.removeSuffix(it.value) }
        return Triple(rest.substringBefore('_'), season, episode)
    }

    // ---- Pull: watchlist ----

    private suspend fun pullWatchlist() {
        val uid = stored?.uid ?: return
        val profileIndex = activeProfileIndex()
        val profileId = profileIndex.toString()
        val pendingIds = pendingDocIds("/api/watchlist", uid)
        val rows = mutableListOf<JSONObject>()
        var offset = 0
        var guard = 0
        while (guard++ < 40) {
            val (arr, next) = getJsonArray("/api/watchlist?offset=$offset") ?: throw IOException("watchlist not loaded")
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { rows += it }
            if (next == null || next <= offset) break
            offset = next
        }
        val previous = loadMap(profileKey(K_SYNCED_WATCHLIST, profileIndex))
        val owners = LinkedHashMap<String, String>()
        val newSynced = LinkedHashMap<String, String>() // docId -> "<type>|<contentId>"
        for (o in rows) {
            val idStr = o.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
            val movieType = o.optString("movie_type", "movie")
            val docId = watchlistDocId(uid, movieType, idStr)
            val marker = CinemaOsProfileMarker.parse(o.optString("description"))
            owners[docId] = marker.profileId
            if (marker.profileId != profileId) continue // another local profile's row
            val isSeries = movieType != "movie"
            val type = if (isSeries) "series" else "movie"
            val tmdbNum = idStr.toIntOrNull() ?: continue
            val isAnime = movieType == "anime"
            val id = if (isAnime) {
                val kitsu = runCatching { mappedAnimeId("anilist", idStr, "kitsu") }.getOrElse { continue }
                if (kitsu != null) "kitsu:$kitsu" else "anime:$idStr"
            } else {
                resolveContentId(tmdbNum, if (isSeries) "tv" else "movie")
            }
            newSynced[docId] = "$type|$id"
            if (docId in pendingIds) continue
            if (activeProfileIndex() != profileIndex) continue
            if (libraryTypes(id, type).any { LibraryRepository.cinemaOsHasLocal(id, it) }) continue
            LibraryRepository.cinemaOsSave(
                LibraryItem(
                    id = id,
                    type = type,
                    name = o.optString("name").ifBlank { "Unknown" },
                    poster = if (id.startsWith("tt")) "https://images.metahub.space/poster/medium/$id/img" else null,
                    banner = backdropUrl(o.optString("backdrop_path")),
                    description = marker.description.takeIf { it.isNotBlank() },
                    imdbId = id.takeIf { it.startsWith("tt") },
                    tmdbId = tmdbNum.takeIf { !isAnime },
                    savedAtEpochMs = toMs(o.opt("addedAt")).takeIf { it > 0 } ?: System.currentTimeMillis(),
                ),
            )
        }
        synchronized(queueLock) { saveMap(K_WATCHLIST_OWNERS, owners) }
        if (activeProfileIndex() != profileIndex) return
        // Rows synced before but missing now (no pending write) were removed on another device.
        for ((docId, ref) in previous) {
            if (docId in newSynced || docId in pendingIds || docId in owners) continue
            val type = ref.substringBefore('|')
            val id = ref.substringAfter('|', "")
            if (id.isNotBlank()) libraryTypes(id, type).forEach { LibraryRepository.cinemaOsRemove(id, it) }
        }
        saveMap(profileKey(K_SYNCED_WATCHLIST, profileIndex), newSynced)
    }

    /** The anime catalog saves its titles as "series", "anime" or "movie". */
    private fun libraryTypes(id: String, type: String): List<String> =
        if (isAnimeId(id)) listOf("series", "anime", "movie") else listOf(type)

    // ---- Push: watch history ----

    private fun progressKey(e: WatchProgressEntry, profileIndex: Int) =
        "$profileIndex|${e.parentMetaId}|${e.seasonNumber}|${e.episodeNumber}"

    /** True when the last pull saw [docId] owned by a different local profile (see class doc). */
    private fun ownedByOtherProfile(ownersKey: String, docId: String, profileIndex: Int): Boolean {
        val owner = loadMap(ownersKey)[docId] ?: return false
        return owner != profileIndex.toString()
    }

    private fun setOwner(ownersKey: String, docId: String, profileIndex: Int?) = synchronized(queueLock) {
        val map = LinkedHashMap(loadMap(ownersKey))
        if (profileIndex == null) map.remove(docId) else map[docId] = profileIndex.toString()
        saveMap(ownersKey, map)
    }

    private fun isPushable(e: WatchProgressEntry): Boolean =
        isSignedIn && !ServerItemRef.isServerId(e.parentMetaId) && e.durationMs > 0L &&
            (e.isEffectivelyCompleted || e.lastPositionMs >= 5_000L)

    /** Throttled to ~60 s per item (the website saves every 60 s) with a trailing push; completed marks push immediately. */
    override fun onProgressSaved(entry: WatchProgressEntry) {
        if (!isPushable(entry)) return
        val profileIndex = activeProfileIndex()
        val key = progressKey(entry, profileIndex)
        val now = System.currentTimeMillis()
        val last = lastPushAt[key] ?: 0L
        if (now - last >= PUSH_INTERVAL_MS || entry.isEffectivelyCompleted) {
            lastPushAt[key] = now
            pendingPush.remove(key)
            scope.launch { pushProgress(entry, profileIndex) }
        } else if (pendingPush.put(key, entry to profileIndex) == null) {
            scope.launch {
                delay(PUSH_INTERVAL_MS - (now - last))
                pendingPush.remove(key)?.let { (pending, pendingProfile) ->
                    lastPushAt[key] = System.currentTimeMillis()
                    pushProgress(pending, pendingProfile)
                }
            }
        } else {
            pendingPush[key] = entry to profileIndex
        }
    }

    override fun onProgressRemoved(entries: Collection<WatchProgressEntry>) {
        val uid = stored?.uid ?: return
        val profileIndex = activeProfileIndex()
        scope.launch {
            runCatching {
                val synced = loadMap(profileKey(K_SYNCED_HISTORY, profileIndex))
                for (e in entries) {
                    val docId = runCatching { cloudRef(e.parentMetaId, isSeriesEntry(e)) }.getOrNull()
                        ?.let { historyDocId(uid, it, e) }
                        // The id lookup can fail offline; the last sync remembers which row this was.
                        ?: synced.entries.firstOrNull { (doc, contentId) ->
                            contentId == e.parentMetaId && historyKeyFromDocId(uid, doc)?.let { (type, season, episode) ->
                                episode == e.episodeNumber && (type == "anime" || season == e.seasonNumber)
                            } == true
                        }?.key
                        ?: continue
                    // Never delete another profile's cloud row.
                    if (ownedByOtherProfile(K_HISTORY_OWNERS, docId, profileIndex)) continue
                    enqueue(uid, "/api/watch-history", "DELETE", docId, "")
                    setOwner(K_HISTORY_OWNERS, docId, null)
                }
                flushQueue()
            }.onFailure { platform.logWarning(TAG, "history delete failed", it) }
        }
    }

    private suspend fun pushProgress(e: WatchProgressEntry, profileIndex: Int) {
        runCatching {
            val uid = stored?.uid ?: return
            val ref = cloudRef(e.parentMetaId, isSeriesEntry(e)) ?: return
            queueProgress(uid, e, ref, profileIndex)
            flushQueue()
        }.onFailure { platform.logWarning(TAG, "progress push failed", it) }
    }

    private fun queueProgress(uid: String, e: WatchProgressEntry, ref: Pair<String, String>, profileIndex: Int) {
        val (mediaType, mediaId) = ref
        val season = e.seasonNumber.takeIf { mediaType != "anime" }
        val docId = historyDocId(uid, ref, e)
        // The server upsert keeps the first writer's description (marker), so writing here
        // would put this profile's progress on another profile's row. Keep it local instead.
        if (ownedByOtherProfile(K_HISTORY_OWNERS, docId, profileIndex)) return
        val profileName = profileName(profileIndex)
        val completed = e.isEffectivelyCompleted
        val durationSec = e.durationMs / 1000
        val progressSec = if (completed) durationSec else e.lastPositionMs / 1000
        val item = JSONObject()
            .put("id", mediaId)
            .put("name", e.title.ifBlank { "Unknown" })
            .put("media_type", mediaType)
            .put("progress", progressSec)
            .put("duration", durationSec)
            .put("backdrop_path", toBackdropPath(e.background))
            .put("description", CinemaOsProfileMarker.mark(profileIndex.toString(), profileName, ""))
            .put(CinemaOsProfileMarker.FIELD_PROFILE_ID, profileIndex.toString())
            .put(CinemaOsProfileMarker.FIELD_PROFILE_NAME, profileName)
        if (mediaType != "movie" && e.episodeNumber != null) {
            if (season != null) item.put("season", season)
            item.put("episode", e.episodeNumber)
            // Same string the website's TV player sends.
            if (season != null) item.put("lastPosition", "Season $season, Episode ${e.episodeNumber}")
        }
        enqueue(uid, "/api/watch-history", "POST", docId, JSONObject().put("userId", uid).put("item", item).toString())
        setOwner(K_HISTORY_OWNERS, docId, profileIndex)
    }

    // ---- Push: watchlist ----

    override fun onLibraryChanged(item: LibraryItem, added: Boolean) {
        val uid = stored?.uid ?: return
        if (ServerItemRef.isServerId(item.id)) return
        val profileIndex = activeProfileIndex()
        scope.launch {
            runCatching {
                val ref = cloudRef(item.id, !item.type.equals("movie", true), item.tmdbId, item.imdbId) ?: return@launch
                queueLibraryChange(uid, item, ref, added, profileIndex)
                flushQueue()
            }.onFailure { platform.logWarning(TAG, "watchlist push failed", it) }
        }
    }

    private fun queueLibraryChange(uid: String, item: LibraryItem, ref: Pair<String, String>, added: Boolean, profileIndex: Int) {
        val (type, mediaId) = ref
        val docId = watchlistDocId(uid, type, mediaId)
        // Rows owned by another local profile stay untouched (kept local only).
        if (ownedByOtherProfile(K_WATCHLIST_OWNERS, docId, profileIndex)) return
        if (!added) {
            enqueue(uid, "/api/watchlist", "DELETE", docId, "")
            setOwner(K_WATCHLIST_OWNERS, docId, null)
            return
        }
        val profileName = profileName(profileIndex)
        val body = JSONObject().put("id", mediaId).put("name", item.name.ifBlank { "Unknown" })
            .put("movie_type", type)
            .put("backdrop_path", toBackdropPath(item.banner))
            .put(
                "description",
                CinemaOsProfileMarker.mark(profileIndex.toString(), profileName, item.description.orEmpty()),
            )
            .put(CinemaOsProfileMarker.FIELD_PROFILE_ID, profileIndex.toString())
            .put(CinemaOsProfileMarker.FIELD_PROFILE_NAME, profileName)
        enqueue(uid, "/api/watchlist", "POST", docId, JSONObject().put("userId", uid).put("item", body).toString())
        setOwner(K_WATCHLIST_OWNERS, docId, profileIndex)
    }

    // ---- Persistent write queue (mirrors lib/services/storage.ts writeQueue) ----

    private data class Pending(
        val uid: String,
        val path: String,
        val method: String,
        val docId: String,
        val body: String,
        val addedAt: Long,
    )

    private fun loadQueue(): MutableList<Pending> = synchronized(queueLock) {
        val arr = runCatching { JSONArray(prefs.getString(K_QUEUE, "[]")) }.getOrDefault(JSONArray())
        (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let {
                Pending(
                    it.optString("uid"), it.optString("path"), it.optString("method"),
                    it.optString("docId"), it.optString("body"), it.optLong("addedAt"),
                )
            }
        }.toMutableList()
    }

    private fun saveQueue(list: List<Pending>) = synchronized(queueLock) {
        val arr = JSONArray()
        list.takeLast(500).forEach {
            arr.put(
                JSONObject().put("uid", it.uid).put("path", it.path).put("method", it.method)
                    .put("docId", it.docId).put("body", it.body).put("addedAt", it.addedAt),
            )
        }
        prefs.edit().putString(K_QUEUE, arr.toString()).apply()
    }

    /** Latest intent replaces an earlier add/delete for the same account + path + document. */
    private fun enqueue(uid: String, path: String, method: String, docId: String, body: String) =
        synchronized(queueLock) {
            val q = loadQueue().filterNot { it.uid == uid && it.path == path && it.docId == docId }.toMutableList()
            q += Pending(uid, path, method, docId, body, System.currentTimeMillis())
            saveQueue(q)
        }

    private fun pendingDocIds(path: String, uid: String): Set<String> =
        loadQueue().filter { it.uid == uid && it.path == path }.map { it.docId }.toSet()

    /** Sequential; drop on success/4xx, keep on 401/403/429/5xx/network error. */
    private suspend fun flushQueue(): Unit = flushMutex.withLock {
        val uid = stored?.uid ?: return
        val attempted = HashSet<String>()
        while (true) {
            val write = loadQueue().firstOrNull {
                it.uid == uid && "${it.path}|${it.docId}|${it.addedAt}" !in attempted
            } ?: return
            attempted += "${write.path}|${write.docId}|${write.addedAt}"
            val url = if (write.method == "DELETE") {
                "${write.path}?id=${URLEncoder.encode(write.docId, "UTF-8")}"
            } else {
                write.path
            }
            val code = runCatching {
                request(write.method, url, if (write.method == "DELETE") null else write.body)
            }.getOrElse {
                platform.logWarning(TAG, "flush ${write.method} ${write.path} failed", it)
                return
            }
            if (code in 200..299 || (code in 400..499 && code != 401 && code != 403 && code != 429)) {
                synchronized(queueLock) {
                    saveQueue(
                        loadQueue().filterNot {
                            it.uid == write.uid && it.path == write.path && it.docId == write.docId &&
                                it.addedAt == write.addedAt
                        },
                    )
                }
            } else {
                return
            }
        }
    }

    // ---- HTTP (Bearer Firebase ID token; one token refresh + retry on 401) ----

    private suspend fun <T> withAuth(block: suspend (token: String) -> Response, read: (Response) -> T): T? =
        withContext(Dispatchers.IO) {
            var token = getIdToken() ?: return@withContext null
            var resp = block(token)
            if (resp.code == 401) {
                resp.close()
                token = getIdToken(forceRefresh = true) ?: return@withContext null
                resp = block(token)
            }
            resp.use { read(it) }
        }

    private suspend fun request(method: String, path: String, body: String?): Int =
        withAuth(
            { token ->
                val req = Request.Builder().url(SITE_BASE_URL + path)
                    .header("Authorization", "Bearer $token")
                    .method(method, if (method == "DELETE" && body == null) null else (body ?: "").toRequestBody(json))
                    .build()
                http.newCall(req).execute()
            },
            { r ->
                if (!r.isSuccessful) platform.logWarning(TAG, "$method $path -> ${r.code}", null)
                r.code
            },
        ) ?: 401

    /** Returns the array plus the next offset from X-Next-Offset (null when no more pages). */
    private suspend fun getJsonArray(path: String): Pair<JSONArray, Int?>? =
        withAuth(
            { token ->
                http.newCall(
                    Request.Builder().url(SITE_BASE_URL + path)
                        .header("Authorization", "Bearer $token").get().build(),
                ).execute()
            },
            { r ->
                if (!r.isSuccessful) {
                    platform.logWarning(TAG, "GET $path -> ${r.code}", null)
                    null
                } else {
                    JSONArray(r.body?.string().orEmpty()) to r.header("X-Next-Offset")?.toIntOrNull()
                }
            },
        )

    // ---- Helpers ----

    private suspend fun resolveContentId(tmdbId: Int, type: String): String =
        runCatching { TmdbService.tmdbToImdb(tmdbId, type) }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "tmdb:$tmdbId"

    private fun loadMap(key: String): Map<String, String> {
        val o = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val out = LinkedHashMap<String, String>()
        o.keys().forEach { k -> out[k] = o.optString(k) }
        return out
    }

    private fun saveMap(key: String, map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(key, o.toString()).apply()
    }

    /** The website stores TMDB-relative backdrop paths ("/abc.jpg"); the app keeps full URLs. */
    private fun toBackdropPath(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val m = Regex("^https://image\\.tmdb\\.org/t/p/[^/]+(/.+)$").find(url)
        return m?.groupValues?.get(1) ?: url
    }

    private fun backdropUrl(raw: String): String? = when {
        raw.isBlank() || raw == "null" -> null
        raw.startsWith("http") -> raw
        else -> "https://image.tmdb.org/t/p/w780" + (if (raw.startsWith("/")) raw else "/$raw")
    }

    /** Mirrors toMs in continue-watching-service: number (seconds or ms), ISO string, else 0. */
    private fun toMs(v: Any?): Long = when (v) {
        is Number -> v.toLong().let { if (it in 1..99_999_999_999L) it * 1000 else it }
        is String -> v.toLongOrNull()
            ?: runCatching { java.time.Instant.parse(v).toEpochMilli() }.getOrNull()
            ?: 0L
        else -> 0L
    }

    private companion object {
        const val PUSH_INTERVAL_MS = 60_000L
        const val PERIODIC_SYNC_MS = 10 * 60_000L
        const val HISTORY_PAGE_LIMIT = 100
        const val HISTORY_MAX_PAGES = 50
        const val FULL_HISTORY_INTERVAL_MS = 24 * 60 * 60_000L
        const val CLEAR_NOW_MS = 2 * 60_000L
        const val CLEAR_MAX_ROUNDS = 40
        const val CLEAR_PARALLEL = 5
        const val UPLOAD_LIMIT = 200
        val ANIME_ID_PREFIXES = setOf("kitsu", "anilist", "anime")
        val SERIES_TYPES = setOf("series", "tv", "show", "tvshow", "anime")
        const val K_CLEAR_HISTORY_AT = "clear_history_at"
        const val K_LOCAL_UPLOADED = "local_data_uploaded"
        const val K_SIGNED_OUT_AT = "signed_out_at"
        const val K_FULL_HISTORY_AT = "full_history_at"
        const val K_TICKED_HISTORY = "ticked_history_docs"
        const val K_LAST_SYNC = "last_sync_at"
        const val K_QUEUE = "pending_writes"
        const val K_SYNCED_HISTORY = "synced_history_docs"
        const val K_SYNCED_WATCHLIST = "synced_watchlist_docs"
        const val K_HISTORY_OWNERS = "history_doc_owners"
        const val K_WATCHLIST_OWNERS = "watchlist_doc_owners"
    }
}
