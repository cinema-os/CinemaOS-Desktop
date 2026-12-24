package com.nuvio.app.features.catalog

import com.nuvio.app.features.sports.SportsBridge
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.nuvio.app.features.addons.AddonCatalog
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.home.HomeCatalogParser
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.sports.SportsAddon
import com.nuvio.app.features.sports.withoutSportsBranding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val CATALOG_PAGE_SIZE = 100
private const val DUPLICATE_CATALOG_PAGE_ADVANCE_LIMIT = 3

data class CatalogPage(
    val items: List<MetaPreview>,
    val rawItemCount: Int,
    val nextSkip: Int?,
)

data class CatalogPaginationState(
    val nextSkip: Int?,
    val consecutiveDuplicatePages: Int = 0,
)

private val inflightMutex = Mutex()
private val inflightRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private val inflightRequests = mutableMapOf<CatalogFetchKey, CompletableDeferred<String>>()

private suspend fun deduplicatedHttpGetText(
    url: String,
    forceRefresh: Boolean,
): String {
    val requestKey = CatalogFetchKey(
        url = url,
        forceRefresh = forceRefresh,
    )
    val deferred = inflightMutex.withLock {
        inflightRequests[requestKey] ?: CompletableDeferred<String>().also { created ->
            inflightRequests[requestKey] = created
            inflightRequestScope.launch {
                try {
                    created.complete(
                        fetchAddonResponseText(
                            url = url,
                            forceRefresh = forceRefresh,
                        ),
                    )
                } catch (error: Throwable) {
                    created.completeExceptionally(error)
                } finally {
                    inflightMutex.withLock {
                        if (inflightRequests[requestKey] === created) {
                            inflightRequests.remove(requestKey)
                        }
                    }
                }
            }
        }
    }

    return deferred.await()
}

private const val BRIDGE_EVENT_CACHE_MS = 45_000L
private const val BRIDGE_CHANNEL_CACHE_MS = 10 * 60_000L

private val bridgeCacheMutex = Mutex()
private val bridgeCache = mutableMapOf<String, Pair<TimeMark, List<MetaPreview>>>()

suspend fun fetchCatalogPage(
    manifestUrl: String,
    type: String,
    catalogId: String,
    genre: String? = null,
    search: String? = null,
    skip: Int? = null,
    maxItems: Int? = null,
    forceRefresh: Boolean = false,
): CatalogPage {
    val bridgeUrl = SportsAddon.BRIDGE_MANIFEST_URL
    val merged = bridgeUrl != null && genre.isNullOrBlank() &&
        manifestUrl.equals(SportsAddon.MANIFEST_URL, ignoreCase = true) &&
        SportsBridge.sourcesFor(catalogId).isNotEmpty()
    return if (merged) {
        fetchSportsCatalogPage(bridgeUrl!!, type, catalogId, search, skip ?: 0, maxItems, forceRefresh)
    } else {
        fetchAddonCatalogPage(manifestUrl, type, catalogId, genre, search, skip, maxItems, forceRefresh)
    }
}

/** The main sports add-on's page with the bridge add-on's matching items mixed in. */
private suspend fun fetchSportsCatalogPage(
    bridgeUrl: String,
    type: String,
    catalogId: String,
    search: String?,
    skip: Int,
    maxItems: Int?,
    forceRefresh: Boolean,
): CatalogPage = coroutineScope {
    val isChannels = catalogId == SportsAddon.CATALOG_NETWORKS
    val main = async {
        runCatchingCancellable {
            fetchAddonCatalogPage(SportsAddon.MANIFEST_URL, type, catalogId, null, search, skip, null, forceRefresh)
        }
    }
    // Only channels are paged; events and highlights all belong to the first page.
    val bridge = if (skip == 0 || isChannels) {
        SportsBridge.sourcesFor(catalogId).map { source ->
            async {
                runCatchingCancellable {
                    cachedBridgeItems(
                        url = buildCatalogUrl(bridgeUrl, SportsBridge.CATALOG_TYPE, source, null, search, null),
                        maxAgeMs = if (isChannels) BRIDGE_CHANNEL_CACHE_MS else BRIDGE_EVENT_CACHE_MS,
                        forceRefresh = forceRefresh,
                    )
                }
            }
        }
    } else {
        emptyList()
    }

    val mainResult = main.await()
    val bridgeResults = bridge.awaitAll()
    if (mainResult.isFailure && bridgeResults.all { it.isFailure }) {
        throw mainResult.exceptionOrNull()!!
    }

    val mainItems = mainResult.getOrNull()?.items.orEmpty()
    val all = SportsBridge.arrange(catalogId, bridgeResults.flatMap { it.getOrNull().orEmpty() })
    val bridgeItems = if (isChannels) all.drop(skip).take(SportsBridge.CHANNEL_PAGE_SIZE) else all
    val items = SportsBridge.interleave(mainItems, bridgeItems).distinctBy { it.stableKey() }
    // Small requests are row previews; full pages keep everything so paging skips nothing.
    val limit = maxItems?.takeIf { it < SportsBridge.CHANNEL_PAGE_SIZE }
    val step = maxOf(mainResult.getOrNull()?.rawItemCount ?: 0, bridgeItems.size)
    val hasUnshown = limit != null && items.size > limit
    CatalogPage(
        items = if (limit != null) items.take(limit) else items,
        rawItemCount = step,
        nextSkip = if (step > 0 || hasUnshown) skip + step else null,
    )
}

private suspend fun cachedBridgeItems(url: String, maxAgeMs: Long, forceRefresh: Boolean): List<MetaPreview> {
    val cached = bridgeCacheMutex.withLock { bridgeCache[url] }
    if (!forceRefresh && cached != null && cached.first.elapsedNow().inWholeMilliseconds < maxAgeMs) {
        return cached.second
    }
    val items = HomeCatalogParser.parseCatalogResponse(deduplicatedHttpGetText(url, forceRefresh))
        .items
        .map { it.withoutSportsBranding() }
    bridgeCacheMutex.withLock { bridgeCache[url] = TimeSource.Monotonic.markNow() to items }
    return items
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

private suspend fun fetchAddonCatalogPage(
    manifestUrl: String,
    type: String,
    catalogId: String,
    genre: String?,
    search: String?,
    skip: Int?,
    maxItems: Int?,
    forceRefresh: Boolean,
): CatalogPage {
    val url = buildCatalogUrl(
        manifestUrl = manifestUrl,
        type = type,
        catalogId = catalogId,
        genre = genre,
        search = search,
        skip = skip,
    )
    val payload = deduplicatedHttpGetText(
        url = url,
        forceRefresh = forceRefresh,
    )
    val parsed = HomeCatalogParser.parseCatalogResponse(
        payload = payload,
        maxItems = maxItems,
    )
    val nextSkip = if (parsed.rawItemCount > 0) {
        (skip ?: 0) + parsed.rawItemCount
    } else {
        null
    }
    // Live Sports items never carry the addon's own name or logo (Sports tab and its View All pages).
    val items = if (manifestUrl.equals(SportsAddon.MANIFEST_URL, ignoreCase = true)) {
        parsed.items.map { it.withoutSportsBranding() }
    } else {
        parsed.items
    }
    return CatalogPage(
        items = items,
        rawItemCount = parsed.rawItemCount,
        nextSkip = nextSkip,
    )
}

private data class CatalogFetchKey(
    val url: String,
    val forceRefresh: Boolean,
)

fun AddonCatalog.supportsPagination(): Boolean =
    extra.any { property -> property.name.equals("skip", ignoreCase = true) }

fun nextCatalogPaginationState(
    supportsPagination: Boolean,
    requestedSkip: Int,
    page: CatalogPage,
    loadedNewItems: Boolean,
    consecutiveDuplicatePages: Int,
): CatalogPaginationState {
    if (!supportsPagination || page.rawItemCount <= 0 || page.nextSkip == null) {
        return CatalogPaginationState(nextSkip = null)
    }
    if (loadedNewItems) {
        return CatalogPaginationState(nextSkip = page.nextSkip)
    }

    val duplicatePages = consecutiveDuplicatePages + 1
    val advancedSkip = if (page.nextSkip > requestedSkip) {
        page.nextSkip
    } else {
        requestedSkip + page.rawItemCount.coerceAtLeast(1)
    }
    return if (duplicatePages < DUPLICATE_CATALOG_PAGE_ADVANCE_LIMIT && advancedSkip > requestedSkip) {
        CatalogPaginationState(
            nextSkip = advancedSkip,
            consecutiveDuplicatePages = duplicatePages,
        )
    } else {
        CatalogPaginationState(
            nextSkip = null,
            consecutiveDuplicatePages = duplicatePages,
        )
    }
}

fun mergeCatalogItems(
    existing: List<MetaPreview>,
    incoming: List<MetaPreview>,
): List<MetaPreview> {
    if (incoming.isEmpty()) return existing
    val seen = existing.mapTo(mutableSetOf()) { item -> item.stableKey() }
    return buildList(existing.size + incoming.size) {
        addAll(existing)
        incoming.forEach { item ->
            val key = item.stableKey()
            if (seen.add(key)) {
                add(item)
            }
        }
    }
}

fun dedupeCatalogItems(items: List<MetaPreview>): List<MetaPreview> {
    if (items.size < 2) return items
    val seen = mutableSetOf<String>()
    return buildList(items.size) {
        items.forEach { item ->
            if (seen.add(item.stableKey())) {
                add(item)
            }
        }
    }
}

internal fun buildCatalogUrl(
    manifestUrl: String,
    type: String,
    catalogId: String,
    genre: String?,
    search: String?,
    skip: Int?,
): String {
    val extraParts = buildList {
        if (!search.isNullOrBlank()) add("search=${search.encodeCatalogExtra()}")
        if (!genre.isNullOrBlank()) add("genre=${genre.encodeCatalogExtra()}")
        if (skip != null && skip > 0) add("skip=$skip")
    }

    return buildAddonResourceUrl(
        manifestUrl = manifestUrl,
        resource = "catalog",
        type = type,
        id = catalogId,
        extraPathSegment = extraParts.joinToString(separator = "&").ifBlank { null },
    )
}

private fun String.encodeCatalogExtra(): String =
    buildString {
        encodeToByteArray().forEach { byte ->
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (
                char in 'a'..'z' ||
                char in 'A'..'Z' ||
                char in '0'..'9' ||
                char == '-' ||
                char == '_' ||
                char == '.' ||
                char == '~'
            ) {
                append(char)
            } else {
                append('%')
                append(HEX[value shr 4])
                append(HEX[value and 0x0F])
            }
        }
    }

private val HEX = "0123456789ABCDEF"
