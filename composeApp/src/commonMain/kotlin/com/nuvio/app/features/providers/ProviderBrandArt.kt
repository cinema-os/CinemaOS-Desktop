package com.nuvio.app.features.providers

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.DrawableResource
import nuvio.composeapp.generated.resources.*
import coil3.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Streaming provider tile artwork (not focusable): a 16:9 rounded tile painted with the provider's
 * own background (solid / linear / radial, see [ProviderBrand]) plus a faint white radial highlight,
 * with the bundled logo centred on top (max 78% x 52%, Fit, soft shadow). Used by the Home Providers
 * row ([ProviderLogoTile]) and the Provider page header. There is no grey container behind it.
 *
 * The logo is a bundled drawable (no network). Providers without one fall back to [tmdbLogoUrl] (the
 * square TMDB provider icon) and finally the provider name.
 */
@Composable
internal fun ProviderBrandArt(
    provider: StreamingProvider,
    tmdbLogoUrl: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp
) {
    val brand = providerBrandFor(provider.id)
    val shape = RoundedCornerShape(cornerRadius)
    val logoRes = brand.logoRes
    var tmdbFailed by remember(tmdbLogoUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind { drawBrandBackground(brand.background) },
        contentAlignment = Alignment.Center
    ) {
        when {
            logoRes != null -> {
                // Max 78% x 52% of the tile, Fit, so any logo aspect ratio stays centred.
                val box = Modifier.fillMaxWidth(0.78f).fillMaxHeight(0.52f)
                // Soft drop shadow (black 45%): a blurred, offset black copy of the same logo.
                Image(
                    painter = painterResource(logoRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.45f), BlendMode.SrcIn),
                    modifier = box
                        .offset(y = 3.dp)
                        .blur(5.dp, BlurredEdgeTreatment.Unbounded)
                )
                Image(
                    painter = painterResource(logoRes),
                    contentDescription = provider.name,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (brand.tintWhite) ColorFilter.tint(Color.White, BlendMode.SrcIn) else null,
                    modifier = box
                )
            }
            tmdbLogoUrl != null && !tmdbFailed -> AsyncImage(
                model = tmdbLogoUrl,
                contentDescription = provider.name,
                contentScale = ContentScale.Fit,
                onError = { tmdbFailed = true },
                modifier = Modifier.fillMaxWidth(0.78f).fillMaxHeight(0.7f)
            )
            else -> Text(
                text = provider.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    }
}

/** Fills the tile with [background], then the faint white highlight common to every tile. */
private fun DrawScope.drawBrandBackground(background: ProviderBackground) {
    when (background) {
        is ProviderBackground.Solid -> drawRect(background.color)
        is ProviderBackground.Linear -> {
            // CSS angles: 0deg points up, 90deg right; the gradient line passes through the centre and
            // its length is |w*sin| + |h*cos| so the corners get exactly the first/last colour.
            val angle = background.angleDeg * PI / 180.0
            val dx = sin(angle).toFloat()
            val dy = -cos(angle).toFloat()
            val length = abs(size.width * dx) + abs(size.height * dy)
            val half = Offset(dx * length / 2f, dy * length / 2f)
            drawRect(
                brush = Brush.linearGradient(
                    *background.stops.toTypedArray(),
                    start = center - half,
                    end = center + half
                )
            )
        }
        is ProviderBackground.Radial -> drawEllipse(
            center = Offset(size.width * background.cx, size.height * background.cy),
            rx = size.width * background.rxFraction,
            ry = size.height * background.ryFraction,
            stops = background.stops
        )
    }

    // radial-gradient(120% 80% at 80% -10%, rgba(255,255,255,.10), transparent 55%)
    drawEllipse(
        center = Offset(size.width * 0.8f, -size.height * 0.1f),
        rx = size.width * 1.2f,
        ry = size.height * 0.8f,
        stops = listOf(0f to Color.White.copy(alpha = 0.10f), 0.55f to Color.White.copy(alpha = 0f))
    )
}

/**
 * Elliptical radial gradient (radii [rx], [ry], colour [stops] at 0..1 along the radius). Compose only
 * has circular radial gradients, so draw a circle of radius [rx] squashed vertically by ry/rx.
 */
private fun DrawScope.drawEllipse(center: Offset, rx: Float, ry: Float, stops: List<Pair<Float, Color>>) {
    withTransform({ scale(scaleX = 1f, scaleY = ry / rx, pivot = center) }) {
        drawCircle(
            brush = Brush.radialGradient(
                *stops.toTypedArray(),
                center = center,
                radius = rx
            ),
            radius = rx,
            center = center
        )
    }
}

/** Tile background, mirroring the approved CSS: solid, linear (CSS angle) or elliptical radial. */
internal sealed interface ProviderBackground {
    data class Solid(val color: Color) : ProviderBackground

    /** linear-gradient([angleDeg]deg, stops...) with stops as (position 0..1, colour). */
    class Linear(val angleDeg: Double, val stops: List<Pair<Float, Color>>) : ProviderBackground

    /**
     * radial-gradient([rxFraction]*width [ryFraction]*height at ([cx]*width, [cy]*height), stops...).
     */
    class Radial(
        val rxFraction: Float,
        val ryFraction: Float,
        val cx: Float,
        val cy: Float,
        val stops: List<Pair<Float, Color>>
    ) : ProviderBackground
}

/**
 * Tile look for one service: [color] is the accent used for the provider page glow, [background] the
 * tile fill, [logoRes] the bundled logo (res/drawable-nodpi/provider_logo_*.png, no network) and
 * [tintWhite] draws it white (ColorFilter.tint SrcIn) when the original logo is dark or single-colour.
 */
@Immutable
internal data class ProviderBrand(
    val color: Color,
    val background: ProviderBackground,
    val logoRes: DrawableResource?,
    val tintWhite: Boolean
)

private fun solid(hex: Long) = ProviderBackground.Solid(Color(hex))

private fun linear(angleDeg: Double, vararg stops: Pair<Float, Long>) =
    ProviderBackground.Linear(angleDeg, stops.map { it.first to Color(it.second) })


private val brands: Map<Int, ProviderBrand> = mapOf(
    8 to ProviderBrand(Color(0xFFB81D24), solid(0xFF000000), Res.drawable.provider_logo_netflix, tintWhite = false),
    9 to ProviderBrand(
        Color(0xFF0A7FD1),
        linear(135.0, 0f to 0xFF1FA6F2, 0.6f to 0xFF0A7FD1, 1f to 0xFF0868B0),
        Res.drawable.provider_logo_prime, tintWhite = true
    ),
    2336 to ProviderBrand(
        Color(0xFF3E6BFF),
        linear(110.0, 0f to 0xFF08A8FF, 0.3f to 0xFF3E6BFF, 0.65f to 0xFF9A2BF0, 1f to 0xFFFF1477),
        Res.drawable.provider_logo_jiohotstar, tintWhite = true
    ),
    337 to ProviderBrand(
        Color(0xFF1F5FD6),
        // Plain top-to-bottom gradient: the radial version drew a visible ellipse edge on the tile.
        linear(180.0, 0f to 0xFF040B26, 0.45f to 0xFF0B1E5B, 1f to 0xFF1F5FD6),
        Res.drawable.provider_logo_disney, tintWhite = false
    ),
    1899 to ProviderBrand(Color(0xFF4A1A78), solid(0xFF000000), Res.drawable.provider_logo_hbo, tintWhite = true),
    350 to ProviderBrand(Color(0xFF1C1C1E), solid(0xFF000000), Res.drawable.provider_logo_appletv, tintWhite = true),
    15 to ProviderBrand(Color(0xFF1CE783), solid(0xFF0B0C0F), Res.drawable.provider_logo_hulu, tintWhite = false),
    531 to ProviderBrand(
        Color(0xFF0045C4),
        linear(135.0, 0f to 0xFF0B6BFF, 0.55f to 0xFF0045C4, 1f to 0xFF00195A),
        Res.drawable.provider_logo_paramount, tintWhite = true
    ),
    283 to ProviderBrand(
        Color(0xFFF47521),
        linear(135.0, 0f to 0xFFFF8A2B, 0.55f to 0xFFF47521, 1f to 0xFFC9520E),
        Res.drawable.provider_logo_crunchyroll, tintWhite = true
    ),
    232 to ProviderBrand(
        Color(0xFF2A0B45),
        linear(135.0, 0f to 0xFF2A0B45, 1f to 0xFF14052A),
        Res.drawable.provider_logo_zee5, tintWhite = false
    ),
    237 to ProviderBrand(Color(0xFF1A123C), solid(0xFF000000), Res.drawable.provider_logo_sonyliv, tintWhite = false),
    // No bundled logo: the tile uses TMDB's Peacock provider icon (falls back to the name).
    386 to ProviderBrand(
        Color(0xFF8A5BFF),
        linear(135.0, 0f to 0xFF000000, 0.6f to 0xFF14102B, 1f to 0xFF2B1B66),
        null, tintWhite = false
    )
)

private val fallbackBrand = ProviderBrand(Color(0xFF1C1C1E), solid(0xFF1C1C1E), null, tintWhite = false)

internal fun providerBrandFor(id: Int): ProviderBrand = brands[id] ?: fallbackBrand
internal fun hasProviderBrand(id: Int): Boolean = brands.containsKey(id)
