package com.nuvio.app.features.providers

import com.nuvio.app.controller.controllerFocusable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.core.ui.nuvioFocusBorder
import com.nuvio.app.isDesktop
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.providers_row_title
import org.jetbrains.compose.resources.stringResource

/** Home row of rounded streaming-service logo tiles (mirrors the CinemaOS website providers strip). */
@Composable
fun HomeProvidersRow(
    sectionPadding: Dp,
    onProviderClick: (StreamingProvider) -> Unit,
    modifier: Modifier = Modifier,
    onViewAll: (() -> Unit)? = null,
) {
    var providers by remember { mutableStateOf(ProvidersRepository.cachedProvidersWithLogos()) }
    LaunchedEffect(Unit) {
        providers = runCatching { ProvidersRepository.providersWithLogos() }.getOrDefault(providers)
    }
    NuvioShelfSection(
        title = stringResource(Res.string.providers_row_title),
        entries = providers,
        modifier = modifier.fillMaxWidth(),
        headerHorizontalPadding = sectionPadding,
        rowContentPadding = PaddingValues(horizontal = sectionPadding),
        itemSpacing = 14.dp,
        onViewAllClick = onViewAll,
        key = { provider -> provider.id },
    ) { provider ->
        ProviderLogoTile(provider = provider, onClick = { onProviderClick(provider) })
    }
}

@Composable
internal fun ProviderLogoTile(
    provider: StreamingProvider,
    onClick: () -> Unit,
    size: Dp = 72.dp,
    gridTile: Boolean = false,
) {
    if (isDesktop) {
        val shape = RoundedCornerShape(12.dp)
        if (!gridTile) {
            ProviderBrandArt(
                provider = provider,
                tmdbLogoUrl = provider.logoUrl,
                modifier = Modifier.width(200.dp).height(112.dp).clip(shape)
                    .nuvioFocusBorder(shape)
                    .controllerFocusable(id = "home_provider_${provider.id}", shape = shape, onSelect = onClick)
                    .clickable(onClick = onClick),
            )
            return
        }
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val focused by interaction.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (hovered || focused) 1.06f else 1f)
        ProviderBrandArt(
            provider = provider,
            tmdbLogoUrl = provider.logoUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(200f / 112).graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.clip(shape).then(
                if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier,
            ).controllerFocusable(id = "featured_provider_${provider.id}", shape = shape, onSelect = onClick)
                .hoverable(interaction).clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        )
        return
    }
    Column(
        modifier = Modifier
            .width(size + 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProviderLogo(provider = provider, size = size)
        Text(
            text = provider.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun ProviderLogo(
    provider: StreamingProvider,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val logo = provider.logoUrl
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = provider.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = provider.name.take(6).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}
