package com.nuvio.app.features.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.NuvioAsyncImage as AsyncImage
import kotlinx.coroutines.delay

internal enum class LoadingLook(val label: String) {
    Title("Title fill"), Cover("Cover"), Poster("Poster card"), Classic("Classic"), Original("Original");

    companion object {
        fun read(value: String?) = entries.firstOrNull { it.name == value } ?: Title
    }
}

// Based on Cinemaos-V3 components/embed/{LoadingScreen,TouchLoadingScreen}.
@Composable
internal fun CinemaLoading(
    look: LoadingLook, artwork: String?, poster: String?, logo: String?, title: String?,
    detail: String?, status: String?, providers: List<String>, progress: Float?,
    modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
) {
    var elapsed by remember(title) { mutableIntStateOf(0) }
    LaunchedEffect(title) {
        while (elapsed < 60) { delay(400); elapsed++ }
    }
    val fill by animateFloatAsState(
        targetValue = progress?.coerceIn(0f, 1f) ?: (.1f + .83f * elapsed / (elapsed + 10f)),
        animationSpec = tween(440), label = "source progress",
    )
    val ink = Color(0xff06060c)
    val accent = MaterialTheme.colorScheme.primary
    var failed by remember(logo) { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize().background(ink)) {
        val wide = maxWidth >= 680.dp && maxHeight >= 340.dp
        val compact = maxHeight < 380.dp
        val cover = look == LoadingLook.Cover
        val classic = look == LoadingLook.Classic
        val left = cover || (classic && wide)
        val artHeight = if (look == LoadingLook.Title) minOf(maxHeight * .19f, 112.dp) else minOf(maxHeight * .25f, 148.dp)
        val cardHeight = minOf(maxHeight * .42f, 300.dp)
        val side = if (wide) 52.dp else 20.dp
        AsyncImage(model = artwork ?: poster, contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(ink.copy(alpha = if (cover) .12f else .68f), ink.copy(alpha = if (cover) .36f else .82f), ink)
        )))
        Column(
            Modifier.align(when { cover -> Alignment.BottomStart; left -> Alignment.CenterStart; else -> Alignment.Center })
                .padding(horizontal = side, vertical = if (compact) 12.dp else 36.dp)
                .fillMaxWidth(if (classic && wide) .51f else 1f),
            horizontalAlignment = if (left) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 14.dp),
        ) {
            if (look == LoadingLook.Poster && !compact) {
                AsyncImage(model = poster ?: artwork, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.height(cardHeight).width(cardHeight * .67f).clip(RoundedCornerShape(16.dp)))
            }
            Box(Modifier.widthIn(max = if (look == LoadingLook.Title) 340.dp else 480.dp), contentAlignment = if (left) Alignment.CenterStart else Alignment.Center) {
                val layers = if (look == LoadingLook.Title) listOf(.22f, 1f) else listOf(1f)
                for (opacity in layers) {
                    val mask = Modifier.drawWithContent {
                        if (look == LoadingLook.Title && opacity == 1f) {
                            clipRect(right = size.width * fill) { this@drawWithContent.drawContent() }
                        } else drawContent()
                    }.then(Modifier.graphicsLayer { alpha = opacity })
                    if (!logo.isNullOrBlank() && !failed && look != LoadingLook.Poster) {
                        AsyncImage(model = logo, contentDescription = title, contentScale = ContentScale.Fit,
                            alignment = if (left) Alignment.CenterStart else Alignment.Center,
                            modifier = mask.fillMaxWidth().height(artHeight), onError = { failed = true })
                    } else {
                        Text(title.orEmpty(), modifier = mask, color = Color.White, fontWeight = FontWeight.Black,
                            fontSize = if (wide) 42.sp else 28.sp, lineHeight = if (wide) 46.sp else 32.sp,
                            textAlign = if (left) TextAlign.Start else TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!detail.isNullOrBlank()) Text(detail, color = Color.White.copy(alpha = .78f), fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.widthIn(max = 320.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(24) { i ->
                    Box(Modifier.weight(1f).height(4.dp).background(
                        if (i < fill * 24) accent else Color.White.copy(alpha = .2f), RoundedCornerShape(2.dp)))
                }
            }
            if (!status.isNullOrBlank()) Text(status, color = Color.White, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!compact && !classic && providers.isNotEmpty()) Text(providers.take(3).joinToString("   ·   "),
                color = Color.White.copy(alpha = .64f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (classic && wide && providers.isNotEmpty()) {
            Column(Modifier.align(Alignment.CenterEnd).padding(end = side).fillMaxWidth(.36f)
                .background(Color.White.copy(alpha = .09f), RoundedCornerShape(20.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Sources", color = Color.White, fontWeight = FontWeight.Bold)
                providers.take(if (compact) 4 else 7).forEach {
                    Text(it, color = Color.White.copy(alpha = .8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (onBack != null) Text("‹  Back", color = Color.White, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(24.dp))
                .background(ink.copy(alpha = .55f)).clickable { onBack() }.padding(horizontal = 18.dp, vertical = 12.dp))
    }
}
