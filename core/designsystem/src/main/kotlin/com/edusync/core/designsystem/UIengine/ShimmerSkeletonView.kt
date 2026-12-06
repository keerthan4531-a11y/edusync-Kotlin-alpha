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
 * Sleek zero-dependency Shimmer Skeleton placeholder View.
 *
 * Uses a single diagonal [LinearGradient] shader translated via [Matrix] — zero blur passes,
 * zero offscreen bitmaps, zero per-frame allocations — making it effortless at 60fps on Android 10/11.
 * Automatically adapts to Liquid Glass, Obsidian Dark Neu, and Ceramic Light Neu themes, and
 * pauses animation immediately when not [VISIBLE] or detached.
 */
class ShimmerSkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shimmerMatrix = Matrix()
    private var shimmerGradient: LinearGradient? = null
    private var lastWidth = 0
    private var lastDarkMode = true

    private val barRects = Array(4) { RectF() }
    private val barWidthFractions = floatArrayOf(0.46f, 0.96f, 0.84f, 0.62f)
    private val barHeightsDp = floatArrayOf(14f, 11f, 11f, 11f)
    private val barGapDp = 10f
    private val cornerRadiusPx = 7f * density

    private var startMs = SystemClock.uptimeMillis()
    private var animating = false

    private val frameTick = object : Runnable {
        override fun run() {
            if (!animating || visibility != VISIBLE || !isAttachedToWindow) {
                animating = false
                return
            }
            invalidate()
            val caps = AdaptiveUiEngine.capabilities(context)
            val delayMs = when (caps.tier) {
                PerformanceTier.ULTRA -> 16L
                PerformanceTier.BALANCED -> 24L
                PerformanceTier.LITE -> 40L
                PerformanceTier.ULTRA_LITE -> 50L
            }
            postDelayed(this, delayMs)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (paddingTop + paddingBottom + (84f * density)).toInt()
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometryAndShader(w)
    }

    private fun rebuildGeometryAndShader(w: Int) {
        if (w <= 0) return
        val isDark = ThemeManager.isDarkMode(context)
        lastWidth = w
        lastDarkMode = isDark

        val availW = (w - paddingLeft - paddingRight).coerceAtLeast(1).toFloat()
        var top = paddingTop.toFloat() + 4f * density
        val gap = barGapDp * density
        for (i in barRects.indices) {
            val bh = barHeightsDp[i] * density
            barRects[i].set(
                paddingLeft.toFloat(),
                top,
                paddingLeft + availW * barWidthFractions[i],
                top + bh
            )
            top += bh + gap
        }

        val baseColor = if (isDark) Color.argb(38, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        val highlightColor = if (isDark) Color.argb(95, 255, 255, 255) else Color.argb(72, 255, 255, 255)
        val bandW = (w * 0.55f).coerceAtLeast(120f * density)

        shimmerGradient = LinearGradient(
            0f, 0f, bandW, bandW * 0.25f,
            intArrayOf(baseColor, highlightColor, baseColor),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        barPaint.shader = shimmerGradient
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        if (w <= 0) return
        val isDark = ThemeManager.isDarkMode(context)
        if (shimmerGradient == null || w != lastWidth || isDark != lastDarkMode) {
            rebuildGeometryAndShader(w)
        }

        val elapsed = (SystemClock.uptimeMillis() - startMs) % 1350L
        val frac = elapsed / 1350f
        val span = w * 1.8f
        val dx = -w * 0.55f + span * frac
        shimmerMatrix.setTranslate(dx, 0f)
        shimmerGradient?.setLocalMatrix(shimmerMatrix)

        for (i in barRects.indices) {
            canvas.drawRoundRect(barRects[i], cornerRadiusPx, cornerRadiusPx, barPaint)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimationState()
    }

    override fun onDetachedFromWindow() {
        stopShimmer()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimationState()
    }

    private fun syncAnimationState() {
        if (isAttachedToWindow && visibility == VISIBLE) {
            startShimmer()
        } else {
            stopShimmer()
        }
    }

    private fun startShimmer() {
        if (animating) return
        animating = true
        startMs = SystemClock.uptimeMillis()
        removeCallbacks(frameTick)
        post(frameTick)
    }

    private fun stopShimmer() {
        animating = false
        removeCallbacks(frameTick)
    }
}
