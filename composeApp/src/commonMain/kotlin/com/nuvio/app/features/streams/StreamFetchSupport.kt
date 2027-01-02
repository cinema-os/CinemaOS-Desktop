package com.nuvio.app.features.streams

import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.plugins.PluginRepositoryItem
import com.nuvio.app.features.sports.isSportsVideoId
import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginScraper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.streams_plugin_repository_fallback
import org.jetbrains.compose.resources.getString

internal data class InstalledStreamAddonTarget(
    val addonName: String,
    val addonId: String,
    val manifest: AddonManifest,
    /** The installed addon's URL, which places built-in Usenet among the addons. */
    val manifestUrl: String = "",
)

internal fun ManagedAddon.streamAddonInstanceId(manifestId: String): String =
    "addon:$manifestId:$manifestUrl"

internal data class PluginProviderGroup(
    val addonId: String,
    val addonName: String,
    val scrapers: List<PluginScraper>,
)

/** A built-in native provider queried for one search; its streams are reported as a plugin-style completion. */
internal data class NativeProviderTarget(
    val addonId: String,
    val addonName: String,
    val provider: NativeCinemaProvider,
)

internal fun NativeCinemaProvider.toTarget(): NativeProviderTarget =
    NativeProviderTarget(addonId = "native:$id", addonName = name, provider = this)

/** Anime ids (kitsu / anilist / mal ...) belong to the anime plugins, not the native movie / series sources. */
internal fun isAnimeVideoId(videoId: String): Boolean =
    Regex("^(kitsu|anilist|mal|myanimelist|anidb|anime)[:/]", RegexOption.IGNORE_CASE).containsMatchIn(videoId.trim())

/**
 * Anime scrapers (MegaPlay, Anikoto ...) never run for sports ids. For TMDB / IMDb ids the search
 * session checks whether the title is anime before running them (see [isAnimeScraper]).
 */
internal fun List<PluginScraper>.forContent(videoId: String): List<PluginScraper> = this

internal fun PluginScraper.isAnimeScraper(): Boolean = com.nuvio.app.features.player.isAnimeProviderName(name)

internal fun supportsNativeSources(type: String, videoId: String): Boolean =
    !isAnimeVideoId(videoId) && !isSportsVideoId(videoId) && when (type.lowercase()) {
        "movie", "series", "tv", "show" -> true
        else -> false
    }

internal sealed interface StreamLoadCompletion {
    data class Addon(val group: AddonStreamGroup) : StreamLoadCompletion
    data class PluginScraper(
        val addonId: String,
        val streams: List<StreamItem>,
        val error: String?,
    ) : StreamLoadCompletion
}

internal fun List<PluginScraper>.toPluginProviderGroups(
    repositories: List<PluginRepositoryItem>,
    groupByRepository: Boolean,
): List<PluginProviderGroup> {
    if (!groupByRepository) {
        return map { scraper ->
            PluginProviderGroup(
                addonId = "plugin:${scraper.id}",
                addonName = scraper.name,
                scrapers = listOf(scraper),
            )
        }
    }

    val repoNameByUrl = repositories.associate { it.manifestUrl to it.name }
    return groupBy { it.repositoryUrl }
        .map { (repositoryUrl, scrapers) ->
            PluginProviderGroup(
                addonId = "plugin-repo:${repositoryUrl.lowercase()}",
                addonName = repoNameByUrl[repositoryUrl].orEmpty().ifBlank { repositoryUrl.fallbackRepositoryLabel() },
                scrapers = scrapers.sortedBy { it.name.lowercase() },
            )
        }
        .sortedBy { it.addonName.lowercase() }
}

internal fun List<AddonStreamGroup>.toEmptyStateReason(anyLoading: Boolean): StreamsEmptyStateReason? {
    if (anyLoading || any { it.streams.isNotEmpty() }) {
        return null
    }

    return if (isNotEmpty() && all { !it.error.isNullOrBlank() }) {
        StreamsEmptyStateReason.StreamFetchFailed
    } else {
        StreamsEmptyStateReason.NoStreamsFound
    }
}

internal suspend fun <T> runCatchingUnlessCancelled(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

internal fun PluginRuntimeResult.toStreamItem(
    scraper: PluginScraper,
    addonName: String = scraper.name,
    addonId: String = "plugin:${scraper.id}",
    includeScraperNameInSubtitle: Boolean = false,
): StreamItem = toStreamItem(
    sourceLabel = scraper.name,
    addonName = addonName,
    addonId = addonId,
    includeScraperNameInSubtitle = includeScraperNameInSubtitle,
    addonLogo = scraper.logo?.trim()?.takeIf { it.isNotEmpty() },
)

internal fun PluginRuntimeResult.toNativeStreamItem(
    addonName: String,
    addonId: String,
): StreamItem = toStreamItem(
    sourceLabel = addonName,
    addonName = addonName,
    addonId = addonId,
    includeScraperNameInSubtitle = false,
)

private fun PluginRuntimeResult.toStreamItem(
    sourceLabel: String,
    addonName: String,
    addonId: String,
    includeScraperNameInSubtitle: Boolean,
    addonLogo: String? = null,
): StreamItem {
    val subtitleParts = listOfNotNull(
        sourceLabel.takeIf { includeScraperNameInSubtitle && it.isNotBlank() },
        quality?.takeIf { it.isNotBlank() },
        size?.takeIf { it.isNotBlank() },
        language?.takeIf { it.isNotBlank() },
    )
    val requestHeaders = headers
        .orEmpty()
        .mapNotNull { (key, value) ->
            val headerName = key.trim()
            val headerValue = value.trim()
            if (headerName.isBlank() || headerValue.isBlank() || headerName.equals("Range", ignoreCase = true)) {
                null
            } else {
                headerName to headerValue
            }
        }
        .toMap()

    // Same provider = same binge group, so Continue Watching and the next episode prefer the provider used last time.
    val providerBingeGroup = addonName.trim().takeIf { it.isNotEmpty() }?.let { "provider:" + it.lowercase() }
    return StreamItem(
        name = name ?: title,
        description = listOfNotNull(
            subtitleParts.joinToString(" • ").ifBlank { null },
            // The release name (title) carries HDR, codec and audio tags; it was dropped whenever name was set.
            title.trim().takeIf { it.isNotBlank() && !it.equals(name?.trim(), ignoreCase = true) },
        ).joinToString("\n").ifBlank { null },
        url = url,
        infoHash = infoHash,
        sourceName = sourceLabel,
        addonLogo = addonLogo,
        addonName = addonName,
        addonId = addonId,
        streamType = normalizeStreamType(type),
        behaviorHints = if (requestHeaders.isEmpty()) {
            StreamBehaviorHints(bingeGroup = providerBingeGroup, clearKeys = clearKeys)
        } else {
            StreamBehaviorHints(
                bingeGroup = providerBingeGroup,
                notWebReady = true,
                proxyHeaders = StreamProxyHeaders(request = requestHeaders),
                clearKeys = clearKeys,
            )
        },
        externalSubtitles = subtitles?.map {
            StreamSubtitle(
                url = it.url,
                language = it.language,
                name = it.name,
                headers = it.headers
            )
        } ?: emptyList()
    )
}

internal fun List<StreamItem>.sortedForGroupedDisplay(): List<StreamItem> =
    sortedWith(
        compareBy<StreamItem>(
            { it.sourceName.orEmpty().lowercase() },
            { it.streamLabel.lowercase() },
            { it.streamSubtitle.orEmpty().lowercase() },
        ),
    )

private fun String.fallbackRepositoryLabel(): String {
    val withoutQuery = substringBefore("?")
    val withoutManifest = withoutQuery.removeSuffix("/manifest.json")
    val host = withoutManifest.substringAfter("://", withoutManifest).substringBefore('/')
    return host.ifBlank {
        withoutManifest.substringAfterLast('/').ifBlank {
            runBlocking { getString(Res.string.streams_plugin_repository_fallback) }
        }
    }
}
