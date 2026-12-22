package com.edusync.core.designsystem.glass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.annotation.RequiresApi
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Flagship iOS 26 `_UILiquidLensView` Droplet Physics Engine:
 * - Swells physically taller than the floating tab capsule when lifted or dragged.
 * - Real-time drag velocity squash-and-stretch (surface tension) + smooth edge rubber-banding.
 * - API 33+ Liquid Glass: Live RenderNode 1.14x optical magnification + 18dp AGSL lens refraction
 *   + chromatic edge dispersion + specular crystal rim.
 * - Cross-theme & API < 33 fallback: Sculpted translucent luminous/ceramic jelly droplet so
 *   the liquid bubble glide & bounce feel flawless on every Android device & all 3 visual themes.
 */
class NavLens @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val barClip = Path()
    private val barClipInLens = Path()
    private val barClipMatrix = android.graphics.Matrix()
    private val lensClip = Path()
    private val fallbackRect = RectF()
    private val fallbackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }

    private var node: RenderNode? = null
    private var rim: Drawable? = null
    private var bar: GlassView? = null
    private var animator: ValueAnimator? = null
    private var effectW = 0
    private var effectH = 0
    private var magnify = 1f
    private var cx = 0f
    private var cy = 0f
    private var smoothedVelocityX = 0f
    private var lastDragX = Float.NaN
    private var dragging = false
    private var cachedDropletStyle: ThemeManager.UiStyle? = null
    private var cachedDropletW = 0
    private var cachedDropletH = 0

    /**
     * Continuously tracks finger dragging across the floating tab bar with:
     * - Smooth rubber-banding if dragged past the bar's left/right bounds
     * - Velocity-proportional horizontal stretch & vertical squash (droplet surface tension)
     */
    fun follow(barView: GlassView, tab: View, rawXInBar: Float) {
        if (barView.width <= 0 || tab.width <= 0) return
        bar = barView
        cy = barView.height / 2f

        val w = fit(tab, barView)
        val h = layoutParams.height
        val speedNorm = (abs(smoothedVelocityX) / 22f).coerceIn(0f, 1f)
        val dragStretchX = 1f + (DRAG_STRETCH * speedNorm)
        val dragSquashY = 1f - (DRAG_STRETCH * 0.24f * speedNorm)
        val targetScaleX = if (!dragging) 1.0f else dragStretchX

        // Clamp strictly inside the navigation capsule (accounting for velocity stretch width)
        // so the hover pill never crosses outside the nav box or overlaps the AI orb.
        val insetPx = BAR_INSET_DP * density
        val maxHalfW = ((barView.width - 2f * insetPx) / 2f).coerceAtLeast(0f)
        val halfLensW = min((w * targetScaleX) / 2f, maxHalfW)
        val minCenter = insetPx + halfLensW
        val maxCenter = (barView.width - insetPx - halfLensW).coerceAtLeast(minCenter)
        val clampedX = rawXInBar.coerceIn(minCenter, maxCenter)

        if (!lastDragX.isNaN()) {
            val instantVx = (clampedX - lastDragX) / density
            smoothedVelocityX = smoothedVelocityX * 0.62f + instantVx * 0.38f
        } else {
            smoothedVelocityX = 0f
        }
        lastDragX = clampedX
        cx = clampedX

        if (!dragging) {
            dragging = true
            stop()
            clipTo(barView)
            if (visibility != VISIBLE) {
                scaleX = (tab.width - 4f * density).coerceAtLeast(1f) / w
                scaleY = (tab.height.toFloat() / h).coerceIn(0.6f, 1f)
            }
            magnify = MAGNIFY
            alpha = 1f
            visibility = VISIBLE
            animate().scaleX(1f).scaleY(1f).setDuration(GROW_MS.toLong())
                .setInterpolator(Motion.EMPHASIZED_DECELERATE).start()
        } else {
            animate().cancel()
            scaleX = dragStretchX
            scaleY = dragSquashY
            magnify = lerp(MAGNIFY, MAGNIFY + 0.04f, speedNorm)
        }

        barView.translationX = 0f

        place(barView, w, h)
        invalidate()
    }

    /**
     * Plays the full iOS 26 liquid droplet leap -> stretch -> glide -> settle spring animation
     * from [fromX] to the destination tab [to].
     */
    fun play(
        barView: GlassView,
        fromX: Float,
        to: View,
        grown: Boolean,
        onSettled: () -> Unit
    ) {
        Haptics.nav(barView, dragging = false)
        if (barView.width <= 0 || to.width <= 0) {
            onSettled()
            return
        }
        stop()
        dragging = false
        lastDragX = Float.NaN
        smoothedVelocityX = 0f
        bar = barView
        val toX = centreInBar(to, barView)
        jiggle(barView, if (toX >= fromX) 1 else -1)
        cy = barView.height / 2f
        val w = fit(to, barView)
        val h = layoutParams.height
        val restX = ((to.width - 4f * density) / w).coerceIn(0.6f, 1f)
        val restY = (to.height.toFloat() / h).coerceIn(0.6f, 1f)
        clipTo(barView)

        val glide = Motion.Spring(0f, 1f, 0f, GLIDE_STIFFNESS, GLIDE_DAMPING, 0.003f)
        val glideMs = max(160L, glide.durationMs)
        var peakSpeed = 1e-3f
        for (i in 1 until 40) {
            peakSpeed = max(peakSpeed, speed(glide, i / 40f))
        }
        val reach = min(1.15f, abs(toX - fromX) / max(1f, to.width.toFloat()))
        val settleAt = GLIDE_DELAY_MS + (glideMs * 0.72f).roundToInt()
        val total = settleAt + SETTLE_MS.toLong()

        visibility = VISIBLE
        var settled = false
        animator = ValueAnimator.ofFloat(0f, total.toFloat()).apply {
            duration = total
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val ms = a.animatedValue as Float
                val grow = if (grown) 1f else Motion.EMPHASIZED_DECELERATE.getInterpolation(clamp(ms / GROW_MS))
                val travel = clamp((ms - GLIDE_DELAY_MS) / glideMs)
                val settle = Motion.STANDARD.getInterpolation(clamp((ms - settleAt) / SETTLE_MS))
                val presence = grow * (1f - settle)
                val spd = if (travel <= 0f || travel >= 1f) 0f else min(1f, speed(glide, travel) / peakSpeed) * reach
                magnify = lerp(1f, MAGNIFY, presence)
                if (settle > 0.15f && !settled) {
                    settled = true
                    onSettled()
                }
                val rawCx = fromX + (toX - fromX) * glide.getInterpolation(travel)
                val nextScaleX = lerp(restX, 1f, presence) * (1f + STRETCH * spd)
                val nextScaleY = lerp(restY, 1f, presence) * (1f - (STRETCH * 0.24f) * spd)
                val insetPx = BAR_INSET_DP * density
                val maxHalfW = ((barView.width - 2f * insetPx) / 2f).coerceAtLeast(0f)
                val halfLensW = min((w * nextScaleX) / 2f, maxHalfW)
                val minCenter = insetPx + halfLensW
                val maxCenter = (barView.width - insetPx - halfLensW).coerceAtLeast(minCenter)
                cx = rawCx.coerceIn(minCenter, maxCenter)
                scaleX = nextScaleX
                scaleY = nextScaleY
                alpha = clamp(presence * 1.75f)
                place(barView, w, h)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    visibility = GONE
                    animator = null
                    if (!settled) onSettled()
                }
            })
            start()
        }
    }

    private fun clipTo(barView: GlassView) {
        val corner = barView.corner()
        barClip.reset()
        barClip.addRoundRect(0f, 0f, barView.width.toFloat(), barView.height.toFloat(), corner, corner, Path.Direction.CW)
    }

    fun dismiss() {
        stop()
        dragging = false
        lastDragX = Float.NaN
        smoothedVelocityX = 0f
        visibility = GONE
    }

    private fun stop() {
        animate().cancel()
        animator?.let {
            it.removeAllListeners()
            it.cancel()
        }
        animator = null
    }

    private fun fit(tab: View, barView: GlassView): Int {
        val insetPx = (BAR_INSET_DP * density * 2f).roundToInt()
        val maxW = (barView.width - insetPx).coerceAtLeast(tab.width)
        val maxH = (barView.height - insetPx).coerceAtLeast((44f * density).roundToInt())
        val w = (tab.width + GROW_W_DP * density).roundToInt()
            .coerceIn((48f * density).roundToInt(), maxW)
        val h = (tab.height + GROW_H_DP * density).roundToInt()
            .coerceIn((44f * density).roundToInt(), maxH)
        val lp = layoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            layoutParams = lp
        }
        return w
    }

    private val barLoc = IntArray(2)
    private val parentLoc = IntArray(2)

    private fun place(barView: View, w: Int, h: Int) {
        val parentView = parent as? View
        if (parentView != null) {
            barView.getLocationInWindow(barLoc)
            parentView.getLocationInWindow(parentLoc)
            val barLeftInParent = (barLoc[0] - parentLoc[0]).toFloat()
            val barTopInParent = (barLoc[1] - parentLoc[1]).toFloat()
            translationX = barLeftInParent + cx * barView.scaleX - left - w / 2f
            translationY = barTopInParent + cy * barView.scaleY - top - h / 2f
        } else {
            val px = barView.pivotX
            val py = barView.pivotY
            translationX = barView.left + barView.translationX + px + (cx - px) * barView.scaleX - left - w / 2f
            translationY = barView.top + barView.translationY + py + (cy - py) * barView.scaleY - top - h / 2f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = min(w, h) / 2f
        lensClip.reset()
        lensClip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, Path.Direction.CW)
        fallbackRect.set(1f * density, 1f * density, w - 1f * density, h - 1f * density)
        rim = GlassView.rim(r, density).apply { setBounds(0, 0, w, h) }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val barView = bar ?: return
        if (width <= 0 || height <= 0) return

        val useLiveAgslLens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            canvas.isHardwareAccelerated &&
            ThemeManager.isLiquidGlass(context) &&
            AdaptiveUiEngine.capabilities(context).enableAgslRefraction

        val saveCount = canvas.save()
        clipCanvasToBar(canvas, barView)
        if (useLiveAgslLens) {
            drawLens(canvas, barView)
        } else {
            drawSculptedDroplet(canvas)
        }
        canvas.restoreToCount(saveCount)
    }

    /**
     * Hard-clips the droplet canvas to the navigation capsule's rounded-rect path mapped into
     * this view's local coordinate space, guaranteeing zero bleed outside the nav box on every
     * Android version and theme.
     */
    private fun clipCanvasToBar(canvas: Canvas, barView: GlassView) {
        if (barView.width <= 0 || barView.height <= 0 || scaleX == 0f || scaleY == 0f) return
        val halfW = width / 2f
        val halfH = height / 2f
        barClipMatrix.reset()
        barClipMatrix.postTranslate(-cx, -cy)
        barClipMatrix.postScale(barView.scaleX / scaleX, barView.scaleY / scaleY)
        barClipMatrix.postTranslate(halfW, halfH)
        barClip.transform(barClipMatrix, barClipInLens)
        canvas.clipPath(barClipInLens)
    }

    /**
     * Sculpted luminous jelly droplet for Ceramic Light Neumorphism, Obsidian Dark Neumorphism,
     * and Android API < 33 devices so fluid liquid motion is guaranteed everywhere.
     */
    private fun drawSculptedDroplet(canvas: Canvas) {
        val r = fallbackRect.height() / 2f
        val style = ThemeManager.getUiStyle(context)
        if (style != cachedDropletStyle || width != cachedDropletW || height != cachedDropletH) {
            cachedDropletStyle = style
            cachedDropletW = width
            cachedDropletH = height
            when (style) {
                ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> {
                    fallbackFillPaint.shader = LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(),
                        0xB8FFFFFF.toInt(), 0x88DCE3EE.toInt(),
                        Shader.TileMode.CLAMP
                    )
                    fallbackRimPaint.color = 0xE6FFFFFF.toInt()
                }
                ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> {
                    fallbackFillPaint.shader = LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(),
                        0x5CE056FD, 0x422F7BFF,
                        Shader.TileMode.CLAMP
                    )
                    fallbackRimPaint.color = 0xAAE056FD.toInt()
                }
                ThemeManager.UiStyle.NEUMORPHISM_DARK -> {
                    fallbackFillPaint.shader = LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(),
                        0x44FFFFFF, 0x18FFFFFF,
                        Shader.TileMode.CLAMP
                    )
                    fallbackRimPaint.color = 0x52FFFFFF
                }
                ThemeManager.UiStyle.LIQUID_GLASS,
                ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> {
                    fallbackFillPaint.shader = LinearGradient(
                        0f, 0f, 0f, height.toFloat(),
                        0x38FFFFFF, 0x16FFFFFF,
                        Shader.TileMode.CLAMP
                    )
                    fallbackRimPaint.color = 0x66FFFFFF
                }
            }
        }
        canvas.drawRoundRect(fallbackRect, r, r, fallbackFillPaint)
        canvas.drawRoundRect(fallbackRect, r, r, fallbackRimPaint)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawLens(canvas: Canvas, barView: GlassView) {
        val w = width
        val h = height
        val hwNode = node ?: RenderNode("EduSync nav lens").also { node = it }
        hwNode.setPosition(0, 0, w, h)
        if (w != effectW || h != effectH) {
            effectW = w
            effectH = h
            val lens = RuntimeShader(GlassView.REFRACTION_AGSL).apply {
                setFloatUniform("size", w.toFloat(), h.toFloat())
                setFloatUniform("radius", min(w, h) / 2f)
                setFloatUniform("refractionHeight", REFRACTION_DP * density)
                setFloatUniform("refractionAmount", -REFRACTION_DP * density)
                setFloatUniform("depthEffect", 1.05f)
                setFloatUniform("chromaticAberration", 1.1f)
            }
            hwNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"))
        }
        val recording = hwNode.beginRecording()
        recording.translate(w / 2f, h / 2f)
        recording.scale(magnify * barView.scaleX / scaleX, magnify * barView.scaleY / scaleY)
        recording.translate(-cx, -cy)
        recording.clipPath(barClip)
        barView.draw(recording)
        hwNode.endRecording()

        canvas.save()
        canvas.clipPath(lensClip)
        canvas.drawRenderNode(hwNode)
        val isDark = ThemeManager.isDarkMode(context)
        canvas.drawColor(if (isDark) TINT else 0x16FFFFFF)
        canvas.restore()
        rim?.draw(canvas)
    }

    companion object {
        private const val GLIDE_DELAY_MS = 14L
        private const val GROW_MS = 85f
        private const val SETTLE_MS = 145f
        private const val GLIDE_STIFFNESS = 920f
        private const val GLIDE_DAMPING = 0.78f
        private const val MAGNIFY = 1.14f
        private const val BAR_INSET_DP = 4f
        private const val GROW_W_DP = 4f
        private const val GROW_H_DP = 0f
        private const val STRETCH = 0.22f
        private const val DRAG_STRETCH = 0.16f
        private const val REFRACTION_DP = 18f
        private const val TINT = 0x14FFFFFF

        fun centreInBar(tab: View, bar: View): Float {
            var x = tab.width / 2f
            var view: View = tab
            while (view !== bar && view.parent is View) {
                val parent = view.parent as View
                x += view.left - parent.scrollX
                view = parent
            }
            return x
        }

        fun jiggle(bar: GlassView, @Suppress("UNUSED_PARAMETER") dir: Int) {
            bar.animate().cancel()
            bar.pivotX = bar.width / 2f
            bar.pivotY = bar.height / 2f
            bar.animate()
                .translationX(0f)
                .scaleX(1.012f)
                .scaleY(0.988f)
                .setDuration(105L)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .withEndAction {
                    bar.animate()
                        .translationX(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(250L)
                        .setInterpolator(Motion.STANDARD)
                        .start()
                }
                .start()
        }

        private fun speed(spring: Motion.Spring, u: Float): Float {
            val du = 0.01f
            return abs(spring.getInterpolation(min(1f, u + du)) - spring.getInterpolation(max(0f, u - du)))
        }

        private fun clamp(v: Float): Float = max(0f, min(1f, v))
        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    }
}
