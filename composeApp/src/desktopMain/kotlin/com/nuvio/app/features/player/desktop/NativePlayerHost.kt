package com.nuvio.app.features.player.desktop

import java.awt.BasicStroke
import java.awt.Canvas
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import javax.swing.SwingUtilities
import javax.swing.Timer
import java.awt.Color
import java.awt.Cursor
import java.awt.Graphics
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.awt.image.BufferedImage

internal class NativePlayerHost : Canvas() {
    var onPeerReady: (() -> Unit)? = null
    var onDisplayableChanged: ((Boolean) -> Unit)? = null
    var onFirstPaint: (() -> Unit)? = null
    var onFirstFullSizePaint: (() -> Unit)? = null
    var onCursorActivity: (() -> Unit)? = null
    private var firstPaintNotified = false
    private var firstFullSizePaintNotified = false
    private var controlsVisible = true
    private var cursorVisible = true

    /**
     * Dimmed backdrop painted until the native video and controls cover this canvas, so the
     * handover from the source-search screen never flashes black.
     */
    @Volatile
    var placeholder: BufferedImage? = null
        set(value) {
            field = value
            repaint()
        }

    private var placeholderSpinner = false
    private var placeholderSpinnerStartedAt = 0L
    private val placeholderSpinnerTimer = Timer(16) { repaint() }

    fun setPlaceholderSpinner(visible: Boolean) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater { setPlaceholderSpinner(visible) }
            return
        }
        if (placeholderSpinner == visible) return
        placeholderSpinner = visible
        if (visible) {
            placeholderSpinnerStartedAt = System.nanoTime()
            if (isDisplayable) placeholderSpinnerTimer.start()
        } else {
            placeholderSpinnerTimer.stop()
        }
        repaint()
    }

    // The same two-second expanding arc as NuvioLoadingIndicator, while AWT owns the canvas.
    private fun paintPlaceholderSpinner(graphics: Graphics2D) {
        val elapsed = (System.nanoTime() - placeholderSpinnerStartedAt) / 1_000_000
        val frame = 60f * (elapsed % 2_000) / 2_000f
        fun eased(value: Float): Float {
            val t = value.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        val start = 99f * eased((frame - 10f) / 50f)
        val end = 1f + 99f * eased(frame / 50f)
        val scale = 54f * 0.75f / 350f
        val radius = 150f * scale
        val arc = Arc2D.Float(width / 2f - radius, height / 2f - radius, 2 * radius, 2 * radius,
            90f - frame / 60f * 363f - start * 3.6f, -(end - start) * 3.6f, Arc2D.OPEN)
        val copy = graphics.create() as Graphics2D
        try {
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            copy.color = Color.WHITE
            copy.stroke = BasicStroke(50f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            copy.draw(arc)
        } finally {
            copy.dispose()
        }
    }

    private companion object {
        val hiddenCursor: Cursor by lazy {
            val image = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
            Toolkit.getDefaultToolkit().createCustomCursor(image, Point(0, 0), "nuvio-hidden-cursor")
        }
    }

    init {
        background = Color.BLACK
        ignoreRepaint = false
        addMouseMotionListener(object : MouseMotionAdapter() {
            override fun mouseMoved(event: MouseEvent) {
                noteCursorActivity()
            }

            override fun mouseDragged(event: MouseEvent) {
                noteCursorActivity()
            }
        })
        // On Linux/XWayland a heavyweight Canvas embedded in a Compose SwingPanel is not
        // guaranteed an expose-driven paint() when it is first laid out, so the paint()-based
        // first-full-size-paint signal (which unlocks the native attach) can never fire and
        // playback silently never starts. componentResized fires reliably on layout, so use it
        // to drive the same signal. Linux-only to keep macOS/Windows behaviour byte-identical.
        if (DesktopHostOs.current == DesktopHostOs.LINUX) {
            addComponentListener(object : ComponentAdapter() {
                override fun componentResized(event: ComponentEvent) {
                    repaint()
                    notifyFirstPaints()
                }

                override fun componentShown(event: ComponentEvent) {
                    repaint()
                    notifyFirstPaints()
                }
            })
        }
    }

    private fun notifyFirstPaints() {
        if (!firstPaintNotified) {
            firstPaintNotified = true
            onFirstPaint?.invoke()
        }
        if (!firstFullSizePaintNotified && width > 1 && height > 1) {
            firstFullSizePaintNotified = true
            onFirstFullSizePaint?.invoke()
        }
    }

    fun setControlsVisible(visible: Boolean) {
        controlsVisible = visible
        setCursorVisible(visible)
    }

    fun noteCursorActivity() {
        onCursorActivity?.invoke()
    }

    fun resetCursorVisibility() {
        controlsVisible = true
        setCursorVisible(true)
    }

    private fun setCursorVisible(visible: Boolean) {
        if (cursorVisible == visible) return
        cursorVisible = visible
        cursor = if (visible) Cursor.getDefaultCursor() else hiddenCursor
    }

    override fun update(graphics: Graphics) {
        paint(graphics)
    }

    override fun paint(graphics: Graphics) {
        graphics.color = Color.BLACK
        graphics.fillRect(0, 0, width, height)
        placeholder?.let { image ->
            if (width > 1 && height > 1 && image.width > 0 && image.height > 0) {
                val scale = maxOf(width.toDouble() / image.width, height.toDouble() / image.height)
                val w = (image.width * scale).toInt()
                val h = (image.height * scale).toInt()
                (graphics as? java.awt.Graphics2D)?.setRenderingHint(
                    java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR,
                )
                graphics.drawImage(image, (width - w) / 2, (height - h) / 2, w, h, null)
                graphics.color = Color(0, 0, 0, 150)
                graphics.fillRect(0, 0, width, height)
            }
        }
        if (placeholderSpinner && graphics is Graphics2D) paintPlaceholderSpinner(graphics)
        notifyFirstPaints()
    }

    override fun addNotify() {
        super.addNotify()
        if (placeholderSpinner) placeholderSpinnerTimer.start()
        onDisplayableChanged?.invoke(true)
        repaint()
        onPeerReady?.invoke()
    }

    override fun removeNotify() {
        placeholderSpinnerTimer.stop()
        onDisplayableChanged?.invoke(false)
        firstPaintNotified = false
        firstFullSizePaintNotified = false
        onPeerReady = null
        onFirstPaint = null
        onFirstFullSizePaint = null
        resetCursorVisibility()
        super.removeNotify()
    }
}
