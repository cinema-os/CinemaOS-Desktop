package com.nuvio.app.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Isometric field of rounded-off cubes that ripples under the pointer. Compose port of the
 * CinemaOS website calendar background (three.js, isometric variant), drawn with a Canvas.
 */
private const val SimHz = 120
private const val SimStep = 1f / SimHz
private const val BrushRadius = 1.1f
private const val PushPerCell = 0.16f
private const val FrameMillis = 33L
private val Sqrt2 = sqrt(2f)
private val Sqrt6 = sqrt(6f)

private val CubeTop = Color(0xFF0B0B0B)
private val CubeLeft = Color(0xFF161616)
private val CubeRight = Color(0xFF1F1F1F)
private val CubeGlow = Color(0xFFA3A3A3)

internal class CubesState(
    private val amplitude: Float = 0.55f,
    private val glowStrength: Float = 0.45f,
    private val speed: Float = 7f,
    private val damping: Float = 0.08f,
    private val idleDelay: Float = 1.5f,
) {
    var frame by mutableLongStateOf(0L)
    var size = 0
        private set
    var height = FloatArray(0)
    var glow = FloatArray(0)
    private var velocity = FloatArray(0)
    private var lastHeight = FloatArray(0)
    var awake = true

    // Pointer in screen px relative to the canvas, or null when outside.
    var pointer: Offset? = null
    var cellPx = 1f
    var canvasW = 0f
    var canvasH = 0f

    private var target: Offset? = null
    private var brushAt: Offset? = null
    private var idleTime = 0f
    private var quietTime = 0f
    private var idleTimer = 0f
    private var autoMode = false
    private var lastEnergy = 0f
    private var accumulator = 0f

    private val c2 = min((speed / SimHz) * (speed / SimHz), 0.5f)
    private val flowDrag = -ln(damping.coerceIn(1e-4f, 1f))
    private val settleDrag = -ln(0.02f)
    private val flowPull = 0.8f
    private val settlePull = 3.5f

    fun ensureSize(w: Float, h: Float, cell: Float) {
        canvasW = w; canvasH = h; cellPx = cell
        val needed = ceil(((w + h * 2f) / cell) * 1.1f).toInt() + 4
        if (needed > size) {
            size = needed
            height = FloatArray(size * size)
            velocity = FloatArray(size * size)
            lastHeight = FloatArray(size * size)
            glow = FloatArray(size * size)
        }
        awake = true
    }

    /** Ground-plane grid coordinates under a screen point (inverse isometric projection). */
    private fun toGrid(p: Offset): Offset {
        val scale = cellPx / Sqrt2
        val sx = p.x - canvasW / 2f
        val syUp = canvasH / 2f - p.y
        val a = sx * Sqrt2 / scale
        val b = -syUp * Sqrt6 / scale
        val half = (size - 1) / 2f
        return Offset((a + b) / 2f + half, (b - a) / 2f + half)
    }

    fun onPointer(p: Offset?) {
        if (p == null || size == 0 || p.x < 0f || p.y < 0f || p.x > canvasW || p.y > canvasH) {
            target = null; brushAt = null; return
        }
        target = toGrid(p)
        idleTime = 0f; quietTime = 0f; autoMode = false
    }

    private fun brush(gx: Float, gz: Float, strength: Float, radius: Float = BrushRadius) {
        val reach = ceil(radius * 3).toInt()
        val inv = 1f / (2f * radius * radius)
        val ci = gx.roundToInt()
        val cj = gz.roundToInt()
        for (i in max(1, ci - reach)..min(size - 2, ci + reach)) {
            for (j in max(1, cj - reach)..min(size - 2, cj + reach)) {
                val dx = i - gx
                val dz = j - gz
                velocity[i * size + j] -= strength * exp(-(dx * dx + dz * dz) * inv)
            }
        }
        awake = true
    }

    private fun applyPointer() {
        val t = target ?: return
        val b = brushAt
        if (b == null) { brushAt = t; return }
        val dx = t.x - b.x
        val dz = t.y - b.y
        val distance = hypot(dx, dz)
        if (distance < 0.01f) return
        val samples = ceil(distance / 0.35f).toInt()
        val push = (min(distance, 3f) * PushPerCell) / samples
        for (s in 1..samples) brush(b.x + dx * s / samples, b.y + dz * s / samples, push)
        brushAt = t
    }

    private fun step() {
        val ramp = if (autoMode) 0f else ((idleTime - 0.15f) / 0.8f).coerceIn(0f, 1f)
        val s = ramp * ramp * (3f - 2f * ramp)
        val keep = exp(-(flowDrag + (settleDrag - flowDrag) * s) / SimHz)
        val relax = exp(-(flowPull + (settlePull - flowPull) * s) / SimHz)
        height.copyInto(lastHeight)
        val n = size
        for (i in 1 until n - 1) {
            for (j in 1 until n - 1) {
                val k = i * n + j
                val edges = height[k - 1] + height[k + 1] + height[k - n] + height[k + n]
                val corners = height[k - n - 1] + height[k - n + 1] + height[k + n - 1] + height[k + n + 1]
                val laplacian = (4f * edges + corners - 20f * height[k]) / 6f
                velocity[k] = (velocity[k] + c2 * laplacian) * keep
            }
        }
        for (k in height.indices) height[k] = (height[k] + velocity[k]) * relax
        for (i in 1 until n - 1) {
            for (j in 1 until n - 1) {
                val k = i * n + j
                val energy = (abs(height[k]) * 4f + abs(height[k - 1]) + abs(height[k + 1]) +
                    abs(height[k - n]) + abs(height[k + n])) / 8f
                glow[k] += (energy - glow[k]) * (if (energy > glow[k]) 0.08f else 0.015f)
            }
        }
    }

    /** Advances the simulation; returns true when something changed and a redraw is needed. */
    fun update(delta: Float): Boolean {
        if (size == 0) return false
        idleTime += delta
        quietTime = if (!autoMode && idleTime > 0.15f && lastEnergy < 0.004f) quietTime + delta else 0f
        if (!autoMode && quietTime > idleDelay) autoMode = true
        if (autoMode) {
            idleTimer += delta
            if (idleTimer > 1.8f) {
                idleTimer = 0f
                val spread = size * 0.15f
                brush(
                    size / 2f + (Random.nextFloat() - 0.5f) * spread * 2f,
                    size / 2f + (Random.nextFloat() - 0.5f) * spread * 2f,
                    0.28f, 1.8f,
                )
            }
        } else {
            idleTimer = 1.8f
        }
        applyPointer()
        if (!awake) { lastEnergy = 0f; return false }
        accumulator = min(accumulator + delta, SimStep * 8f)
        while (accumulator >= SimStep) { step(); accumulator -= SimStep }
        var wave = 0f
        var light = 0f
        for (k in height.indices) {
            wave = max(wave, max(abs(height[k]), abs(velocity[k]) * 20f))
            light = max(light, glow[k])
        }
        lastEnergy = wave
        if (max(wave, light) < 1e-4f) awake = false
        return true
    }

    fun glowStrength() = glowStrength
    fun amplitude() = amplitude
}

private fun cubeHeight(x: Float): Float {
    val t = ((x + 0.6f) / 1.2f).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return x * 1.5f + (tanh(x) - x * 1.5f) * smooth
}

/** Observes pointer movement (without consuming it) on the whole subtree, so content above the cubes still ripples them. */
internal fun Modifier.cubesPointer(state: CubesState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull()
            state.onPointer(change?.position)
        }
    }
}

@Composable
internal fun rememberCubesState(): CubesState = remember { CubesState() }

/** Draws the cubes plus the fade to the background. Place behind page content. */
@Composable
internal fun CubesBackground(state: CubesState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val background = MaterialTheme.colorScheme.background
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val visible = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val cellPx = with(density) { 110.dp.toPx() }

    // Frame-rate capped loop; stops entirely while the window/screen is not resumed.
    LaunchedEffect(state, visible) {
        if (!visible) return@LaunchedEffect
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last == 0L) last = now
                val elapsedMs = (now - last) / 1_000_000L
                if (elapsedMs >= FrameMillis) {
                    val dt = (elapsedMs / 1000f).coerceAtMost(0.1f)
                    last = now
                    if (state.update(dt)) state.frame = state.frame + 1
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val path = remember { Path() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            state.frame // read to redraw on every simulation tick
            val w = this.size.width
            val h = this.size.height
            if (state.canvasW != w || state.canvasH != h || state.cellPx != cellPx || state.size == 0) {
                state.ensureSize(w, h, cellPx)
            }
            drawRect(CubeTop)
            val n = state.size
            val half = (n - 1) / 2f
            val scale = cellPx / Sqrt2
            val k1 = scale / Sqrt2
            val k2 = scale / Sqrt6
            val cx = w / 2f
            val cy = h / 2f
            val amp = state.amplitude()
            val gl = state.glowStrength()
            val g = (1f - 0.025f) / 2f
            val depth = 3f
            fun px(x: Float, z: Float) = cx + (x - z) * k1
            fun py(x: Float, y: Float, z: Float) = cy - (-x + 2f * y - z) * k2
            // Far to near: increasing i + j.
            for (sum in 0..(2 * n - 2)) {
                for (i in max(0, sum - n + 1)..min(n - 1, sum)) {
                    val j = sum - i
                    val xc = i - half
                    val zc = j - half
                    val k = i * n + j
                    val vh = cubeHeight(state.height[k])
                    val y = vh * amp
                    // Cull cells whose top is far outside the canvas.
                    val ty = py(xc, y, zc)
                    val tx = px(xc, zc)
                    if (tx < -cellPx || tx > w + cellPx || ty < -cellPx || ty > h + cellPx * 4f) continue
                    val glowAmt = (state.glow[k] * gl).coerceIn(0f, 1f)
                    var top = CubeTop
                    if (vh < 0f) top = lerp(top, CubeLeft, (-vh).coerceIn(0f, 1f) * 0.6f)
                    top = lerp(top, CubeGlow, glowAmt * 0.2f)
                    val left = lerp(CubeLeft, CubeGlow, glowAmt * 0.35f)
                    val right = lerp(CubeRight, CubeGlow, glowAmt * 0.35f)
                    val yb = y - depth
                    // +x face
                    path.reset()
                    path.moveTo(px(xc + g, zc - g), py(xc + g, y, zc - g))
                    path.lineTo(px(xc + g, zc + g), py(xc + g, y, zc + g))
                    path.lineTo(px(xc + g, zc + g), py(xc + g, yb, zc + g))
                    path.lineTo(px(xc + g, zc - g), py(xc + g, yb, zc - g))
                    path.close()
                    drawPath(path, left)
                    // +z face
                    path.reset()
                    path.moveTo(px(xc - g, zc + g), py(xc - g, y, zc + g))
                    path.lineTo(px(xc + g, zc + g), py(xc + g, y, zc + g))
                    path.lineTo(px(xc + g, zc + g), py(xc + g, yb, zc + g))
                    path.lineTo(px(xc - g, zc + g), py(xc - g, yb, zc + g))
                    path.close()
                    drawPath(path, right)
                    // top face
                    path.reset()
                    path.moveTo(px(xc - g, zc - g), py(xc - g, y, zc - g))
                    path.lineTo(px(xc + g, zc - g), py(xc + g, y, zc - g))
                    path.lineTo(px(xc + g, zc + g), py(xc + g, y, zc + g))
                    path.lineTo(px(xc - g, zc + g), py(xc - g, y, zc + g))
                    path.close()
                    drawPath(path, top)
                }
            }
            // Radial fade toward the background (ellipse 80% x 60% at 50% 35%) and bottom third.
            drawRect(
                brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    0.6f to background.copy(alpha = 0.55f),
                    1f to background,
                    center = Offset(w * 0.5f, h * 0.35f),
                    radius = max(w * 0.8f, h * 0.6f) * 1.2f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to background,
                    startY = h * 2f / 3f,
                    endY = h,
                ),
                topLeft = Offset(0f, h * 2f / 3f),
                size = androidx.compose.ui.geometry.Size(w, h / 3f),
            )
        }
    }
}
