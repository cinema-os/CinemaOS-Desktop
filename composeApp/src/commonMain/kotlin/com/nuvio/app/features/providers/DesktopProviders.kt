package com.nuvio.app.features.providers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbService
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_clear
import org.jetbrains.compose.resources.stringResource

private val providerInset = 36.dp

@Composable
internal fun ProvidersDirectory(
    onBack: () -> Unit,
    onProviderClick: (StreamingProvider) -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    var providers by remember { mutableStateOf(ProvidersRepository.cachedProvidersWithLogos()) }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        providers = ProvidersRepository.providersWithLogos()
    }
    val query = search.trim()
    val filtered = remember(providers, query) {
        providers.filter { it.name.contains(query, ignoreCase = true) }.sortedBy { it.name.lowercase() }
    }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(170.dp),
            contentPadding = PaddingValues(start = providerInset, end = providerInset, top = topInset + 70.dp, bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Every service. One place.", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "Browse what’s popular on ${providers.size} streaming services.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Find a service") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                TextButton(onClick = { search = "" }) {
                                    Text(stringResource(Res.string.action_clear))
                                }
                            }
                        },
                        shape = CircleShape,
                        singleLine = true,
                    )
                }
            }
            if (query.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Popular services", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall)
                }
                items(providers.take(8), key = { "featured:${it.id}" }) { provider ->
                    ProviderLogoTile(provider, onClick = { onProviderClick(provider) }, gridTile = true)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (query.isEmpty()) "All services" else "Search results",
                    Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            items(filtered, key = { "all:${it.id}" }) { provider ->
                ProviderLogoTile(provider, onClick = { onProviderClick(provider) }, gridTile = true)
            }
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("No services match “$query”", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        NuvioBackButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = topInset + 14.dp))
    }
}

internal val StreamingProviderSaver = listSaver<StreamingProvider?, Any>(
    save = { provider -> provider?.let { listOf(it.id, it.name, it.logoPath.orEmpty()) }.orEmpty() },
    restore = { saved ->
        StreamingProvider(saved[0] as Int, saved[1] as String, (saved[2] as String).ifBlank { null })
    },
)

@Composable
internal fun rememberProviderTitleAction(action: ((MetaPreview) -> Unit)?): (MetaPreview) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(action, scope) {
        { item ->
            if (action != null) {
                scope.launch {
                    val tmdbId = item.id.takeIf { it.startsWith("tmdb:") }?.removePrefix("tmdb:")?.toIntOrNull()
                    val imdbId = tmdbId?.let { TmdbService.tmdbToImdb(it, item.type) }
                    action(if (imdbId == null) item else item.copy(id = imdbId))
                }
            }
        }
    }
}
