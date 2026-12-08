package com.nuvio.app.features.tmdb

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.isDesktop
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException

internal suspend fun fetchTmdbText(
    endpoint: String,
    apiKey: String,
    query: Map<String, String> = emptyMap(),
): String {
    val directUrl = buildTmdbUrl(endpoint, apiKey, query)
    val proxyUrl = if (isDesktop) cinemaOsTmdbUrl(endpoint, query) else null
    if (!isDesktop) return httpGetText(directUrl)
    if (apiKey.isNotBlank()) {
        try {
            return httpGetText(directUrl)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Try TMDB's alternate API hostname before falling back to CinemaOS.
        }
        try {
            return httpGetText(directUrl.replaceFirst("https://api.themoviedb.org/", "https://api.tmdb.org/"))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (proxyUrl == null) throw error
        }
    }
    return httpGetText(proxyUrl ?: directUrl)
}

private fun cinemaOsTmdbUrl(endpoint: String, query: Map<String, String>): String? {
    val parts = endpoint.split('/')
    val type = parts.firstOrNull()
    val suffix = if (type == "tv" || parts.lastOrNull() == "tv") "Tv" else "Movie"
    val id = parts.getOrNull(1)?.takeIf { it.all(Char::isDigit) }
    val params = mutableMapOf("language" to (query["language"] ?: "en-US"))
    query["page"]?.let { params["page"] = it }
    val action = when {
        endpoint == "discover/movie" || endpoint == "discover/tv" -> {
            val filters = mapOf(
                "with_genres" to "genreKeywords",
                "primary_release_year" to "year",
                "first_air_date_year" to "year",
                "sort_by" to "sortBy",
                "with_origin_country" to "country",
                "vote_average.gte" to "vote_average_gte",
                "with_original_language" to "original_language",
                "with_networks" to "network_id",
                "with_watch_providers" to "watch_provider_id",
            )
            filters.forEach { (source, target) -> query[source]?.let { params[target] = it } }
            if ("sortBy" !in params) params["sortBy"] = "popularity.desc"
            "filter$suffix"
        }
        endpoint.startsWith("search/") && parts.last() in setOf("tv", "movie") -> {
            params["query"] = query["query"].orEmpty()
            "search$suffix"
        }
        endpoint.startsWith("watch/providers/") -> "watchProviders$suffix"
        endpoint.startsWith("genre/") -> "genres" + if (parts.getOrNull(1) == "tv") "Tv" else "Movie"
        endpoint == "configuration/countries" -> "countries"
        endpoint == "configuration/languages" -> "languages"
        id != null && type in setOf("movie", "tv") -> {
            params["id"] = id
            val name = if (type == "tv") "tv" else "movie"
            when (parts.getOrNull(2)) {
                null -> name + "Data"
                "images" -> name + "Images"
                "videos" -> name + "Videos"
                "credits" -> name + "Casts"
                "external_ids" -> name + "Links"
                "recommendations" -> name + "Related"
                "similar" -> name + "Similar"
                "season" -> {
                    params["season"] = parts.getOrNull(3) ?: return null
                    "tvEpisodes"
                }
                else -> return null
            }
        }
        else -> return null
    }
    params["requestID"] = action
    return params.entries.joinToString("&", prefix = "https://cinemaos.in/api/tmdb?") { (key, value) ->
        "${key.encodeURLParameter()}=${value.encodeURLParameter()}"
    }
}
