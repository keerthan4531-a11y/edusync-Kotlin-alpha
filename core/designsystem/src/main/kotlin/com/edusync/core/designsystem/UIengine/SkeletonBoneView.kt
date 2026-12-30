package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.edusync.core.designsystem.ThemeManager

/**
 * Lightweight single-bone shimmer view used inside geometry-accurate XML wireframe skeletons.
 *
 * Uses a synchronized global phase so all bones inside a card sweep together in one cohesive
 * wave — zero offscreen bitmaps, zero `saveLayer`, zero blur — tuned for smooth 60fps on
 * 2-3 GB RAM Android 10-11 devices. Automatically pauses when hidden or detached.
 */
class SkeletonBoneView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val matrix = Matrix()
    private val rect = RectF()
    private var shader: LinearGradient? = null
    private var lastDarkMode = true
    private var lastShaderWidth = 0
    private var animating = false

    /** Corner radius in dp; values >= 999f draw a capsule / circle. */
    var cornerRadiusDp: Float = 6f
        set(value) {
            field = value
            invalidate()
        }

    /** If true, renders as a full pill/circle (`min(w, h) / 2f`). */
    var isCircular: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        val tagStr = tag as? String
        if (tagStr != null) {
            when {
                tagStr == "circle" || tagStr == "pill" -> isCircular = true
                tagStr.startsWith("r:") -> {
                    cornerRadiusDp = tagStr.removePrefix("r:").toFloatOrNull() ?: 6f
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!animating || !isShown || !isAttachedToWindow) {
                animating = false
                return
            }
            invalidate()
            val delayMs = when (AdaptiveUiEngine.capabilities(context).tier) {
                PerformanceTier.ULTRA -> 16L
                PerformanceTier.BALANCED -> 24L
                PerformanceTier.LITE -> 40L
                PerformanceTier.ULTRA_LITE -> 56L
            }
            postDelayed(this, delayMs)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        rebuildShaderIfNeeded()
    }

    private fun rebuildShaderIfNeeded() {
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(320)
        val isDark = ThemeManager.isDarkMode(context)
        if (shader != null && lastDarkMode == isDark && lastShaderWidth == screenW) return
        lastDarkMode = isDark
        lastShaderWidth = screenW

        val baseColor = if (isDark) Color.argb(34, 255, 255, 255) else Color.argb(24, 15, 23, 42)
        val peakColor = if (isDark) Color.argb(88, 255, 255, 255) else Color.argb(68, 255, 255, 255)
        val bandW = screenW * 0.6f
        shader = LinearGradient(
            0f, 0f, bandW, 0f,
            intArrayOf(baseColor, peakColor, baseColor),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        rebuildShaderIfNeeded()

        val loc = sharedLoc
        getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(320).toFloat()
        val elapsed = SystemClock.uptimeMillis() % 1350L
        val frac = elapsed / 1350f
        val globalWaveX = -screenW * 0.6f + (screenW * 2.2f) * frac
        // Offset by view window X so all bones across a card shimmer in one synchronized sweep
        matrix.setTranslate(globalWaveX - loc[0], 0f)
        shader?.setLocalMatrix(matrix)

        val r = if (isCircular || cornerRadiusDp >= 999f) {
            (minOf(w, h) / 2f)
        } else {
            cornerRadiusDp * density
        }
        canvas.drawRoundRect(rect, r, r, paint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnim()
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnim()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnim()
    }

    private fun syncAnim() {
        if (isAttachedToWindow && isShown) {
            startAnim()
        } else {
            stopAnim()
        }
    }

    private fun startAnim() {
        if (animating) return
        animating = true
        removeCallbacks(tick)
        post(tick)
    }

    private fun stopAnim() {
        animating = false
        removeCallbacks(tick)
    }

    companion object {
        // UI-thread only scratch array to avoid per-frame allocations
        private val sharedLoc = IntArray(2)
    }
}
