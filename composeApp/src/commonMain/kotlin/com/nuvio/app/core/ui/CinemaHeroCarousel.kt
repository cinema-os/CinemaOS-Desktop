package com.nuvio.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.details.components.RatingsRow
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.tmdb.originalTmdbImageUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CinemaHeroCarousel(
    items: List<MetaPreview>,
    onPlay: ((MetaPreview) -> Unit)?,
    onDetails: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    autoAdvancePaused: Boolean = false,
    showImdbRating: Boolean = true,
    showMdbListRatings: Boolean = false,
    backgroundOverlay: @Composable BoxScope.(PagerState, Dp) -> Unit = { _, _ -> },
    controlsOverlay: @Composable BoxScope.() -> Unit = {},
) {
    if (items.isEmpty()) return

    val pager = rememberPagerState { items.size }
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val screenActive = LocalScreenActive.current
    val scope = rememberCoroutineScope()
    val background = MaterialTheme.colorScheme.background
    val detailsLabel = stringResource(Res.string.home_view_details)

    fun goTo(page: Int) {
        val target = (page + items.size) % items.size
        scope.launch { pager.animateScrollToPage(target) }
    }

    LaunchedEffect(screenActive, hovered, autoAdvancePaused, pager.settledPage, items.size) {
        if (screenActive && !hovered && !autoAdvancePaused && items.size > 1) {
            delay(8_000)
            snapshotFlow { !pager.isScrollInProgress }.first { it }
            pager.animateScrollToPage((pager.settledPage + 1) % items.size)
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= 800.dp
        val heroHeight = height ?: when {
            maxWidth >= 1024.dp -> 550.dp
            wide -> 500.dp
            else -> 450.dp
        }
        val inset = if (wide) 64.dp else 44.dp

        Box(Modifier.fillMaxWidth().height(heroHeight).background(background).hoverable(hoverSource)) {
            HorizontalPager(
                state = pager,
                key = { items[it].stableKey() },
                modifier = Modifier.fillMaxSize(),
            ) { index ->
                val item = items[index]
                Box(Modifier.fillMaxSize()) {
                    NuvioAsyncImage(
                        model = originalTmdbImageUrl(item.banner ?: item.landscapePoster ?: item.poster),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (index == pager.settledPage) backgroundOverlay(pager, heroHeight)
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.85f),
                                0.48f to Color.Black.copy(alpha = 0.40f),
                                1f to Color.Transparent,
                            ),
                        ),
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.40f),
                                0.40f to Color.Transparent,
                                0.74f to background.copy(alpha = 0.35f),
                                1f to background,
                            ),
                        ),
                    )

                    Column(
                        modifier = Modifier.align(Alignment.BottomStart)
                            .padding(start = inset, end = inset, bottom = 62.dp)
                            .widthIn(max = 640.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                painter = painterResource(Res.drawable.app_icon_original_transparent),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                alpha = 0.70f,
                            )
                            Text(
                                text = "CINEMAOS",
                                color = Color.White.copy(alpha = 0.70f),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        val logo = item.logo?.takeIf { it.isNotBlank() }
                        var logoFailed by remember(logo) { mutableStateOf(false) }
                        if (logo != null && !logoFailed) {
                            NuvioAsyncImage(
                                model = logo,
                                contentDescription = item.name,
                                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(if (wide) 96.dp else 64.dp),
                                onError = { logoFailed = true },
                                alignment = Alignment.CenterStart,
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            Text(
                                text = item.name,
                                color = Color.White,
                                style = if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val ratings = if (showMdbListRatings) item.externalRatings else emptyList()
                        val meta = buildList {
                            (item.releaseInfo ?: item.rawReleaseDate)?.takeIf { it.isNotBlank() }
                                ?.let { add(it.take(4)) }
                            if (showImdbRating && ratings.isEmpty()) {
                                (item.imdbRating ?: item.tmdbRating)?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                            addAll(item.genres.filter { it.isNotBlank() }.take(2))
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                meta.joinToString(" · "),
                                color = Color.White.copy(alpha = 0.80f),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (ratings.isNotEmpty()) RatingsRow(ratings = ratings, maxItems = 3)
                        item.description?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it,
                                color = Color.White.copy(alpha = 0.88f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { onPlay?.invoke(item) }, enabled = onPlay != null) {
                                Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp).padding(end = 2.dp))
                                Text(stringResource(Res.string.action_play))
                            }
                            OutlinedButton(
                                onClick = { onDetails(item) },
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.10f),
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Outlined.Info, null, Modifier.size(20.dp).padding(end = 2.dp))
                                Text(detailsLabel)
                            }
                        }
                    }
                }
            }
            controlsOverlay()

            if (items.size > 1) {
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items.forEachIndexed { index, item ->
                        val active = index == pager.settledPage
                        Box(
                            modifier = Modifier.size(22.dp).semantics {
                                contentDescription = item.name
                                selected = active
                            }.clickable { goTo(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(if (active) 9.dp else 6.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = if (active) 1f else 0.45f)),
                            )
                        }
                    }
                }
                if (hovered) {
                    IconButton(
                        onClick = { goTo(pager.settledPage - 1) },
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp)
                            .background(Color.Black.copy(alpha = 0.42f), CircleShape),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(Res.string.action_previous), tint = Color.White)
                    }
                    IconButton(
                        onClick = { goTo(pager.settledPage + 1) },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)
                            .background(Color.Black.copy(alpha = 0.42f), CircleShape),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(Res.string.action_next), tint = Color.White)
                    }
                }
            }
        }
    }
}
