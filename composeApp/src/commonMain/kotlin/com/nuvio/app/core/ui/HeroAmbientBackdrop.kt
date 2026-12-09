package com.nuvio.app.core.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.home.MetaPreview

/**
 * The website's page background: the active hero title's backdrop, heavily blurred and
 * saturated, fixed behind the whole page so every row sits on that title's colours.
 */
@Composable
fun HeroAmbientBackdrop(item: MetaPreview?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Color(0xFF050505))) {
        Crossfade(
            targetState = item?.let { it.banner ?: it.poster }?.takeIf { it.isNotBlank() },
            animationSpec = tween(1000),
            label = "heroAmbient",
        ) { url ->
            if (url != null) {
                NuvioAsyncImage(
                    model = url,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = 1.2f; scaleY = 1.2f; alpha = 0.6f }
                        .blur(80.dp),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        // Keeps text readable over bright backdrops.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
    }
}
