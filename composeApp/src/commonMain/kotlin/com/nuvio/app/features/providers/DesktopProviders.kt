package com.nuvio.app.features.providers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.RegisterControllerVerticalScroll
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.cubesPointer
import com.nuvio.app.core.ui.desktopCatalogShelfPosterBaseWidthDp
import com.nuvio.app.core.ui.landscapePosterWidth
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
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
        providers = ProvidersRepository.allProviders()
    }
    val query = search.trim()
    val filtered = remember(providers, query) {
        providers.filter { it.name.contains(query, ignoreCase = true) }.sortedBy { it.name.lowercase() }
    }

    val gridState = rememberLazyGridState()
    val searchFocus = remember { FocusRequester() }
    val cubesState = com.nuvio.app.core.ui.rememberCubesState()
    val branded = remember(providers) { providers.filter { hasProviderBrand(it.id) } }
    val cardStyle = rememberPosterCardStyleUiState()
    val baseWidth = desktopCatalogShelfPosterBaseWidthDp(cardStyle.widthDp)
    val tileWidth = if (cardStyle.catalogLandscapeModeEnabled) landscapePosterWidth(baseWidth) else baseWidth.dp
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
    Box(modifier.fillMaxSize().cubesPointer(cubesState)) {
        com.nuvio.app.core.ui.CubesBackground(cubesState)
        LazyVerticalGrid(
            modifier = RegisterControllerVerticalScroll(lazyGridState = gridState),
            state = gridState,
            columns = GridCells.Adaptive(tileWidth),
            contentPadding = PaddingValues(start = providerInset, end = providerInset, top = topInset + 70.dp, bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column {
                        Text("Every service.", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, color = Color.White)
                        Text("One place.", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.4f))
                    }
                    Text(
                        "Browse what’s popular on ${providers.size} streaming services.",
                        color = Color.White.copy(alpha = 0.55f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Find a service") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                TextButton(
                                    onClick = { search = "" },
                                    modifier = Modifier.controllerFocusable(
                                        id = "provider_directory_clear",
                                        shape = CircleShape,
                                        onSelect = { search = "" },
                                    ),
                                ) {
                                    Text(stringResource(Res.string.action_clear))
                                }
                            }
                        },
                        shape = CircleShape,
                        singleLine = true,
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().focusRequester(searchFocus)
                            .controllerFocusable(
                                id = "provider_directory_search",
                                shape = CircleShape,
                                isTextInput = true,
                                onSelect = { searchFocus.requestFocus() },
                            ),
                    )
                }
            }
            if (query.isEmpty() && branded.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Featured services") }
                items(branded, key = { "featured:${it.id}" }) { provider ->
                    ProviderLogoTile(provider, onClick = { onProviderClick(provider) }, focusIdPrefix = "featured_provider")
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle(if (query.isEmpty()) "All services" else "Search results")
            }
            val rest = if (query.isEmpty()) filtered.filterNot { hasProviderBrand(it.id) } else filtered
            items(rest, key = { "all:${it.id}" }) { provider ->
                ProviderLogoTile(provider, onClick = { onProviderClick(provider) }, focusIdPrefix = "directory_provider")
            }
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("No services match “$query”", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        NuvioBackButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = topInset + 14.dp)
                .controllerFocusable(id = "provider_directory_back", shape = CircleShape, onSelect = onBack),
        )
    }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(top = 20.dp, bottom = 2.dp),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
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
