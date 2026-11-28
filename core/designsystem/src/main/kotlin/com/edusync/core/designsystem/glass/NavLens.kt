package com.edusync.core.designsystem.glass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.annotation.RequiresApi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 1:1 port of MeeTube's Scroll-Morphing Liquid Glass Bubble ([NavLens]):
 * Swells taller than the bar, glides with spring physics + velocity stretch,
 * magnifies (1.12x) & refracts (16dp AGSL) the bar icons under it, and settles into the tab.
 */
class NavLens @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val barClip = Path()
    private val lensClip = Path()
    private var node: RenderNode? = null
    private var rim: Drawable? = null
    private var bar: GlassView? = null
    private var animator: ValueAnimator? = null
    private var effectW = 0
    private var effectH = 0
    private var magnify = 1f
    private var cx = 0f
    private var cy = 0f
    private var dragging = false

    fun follow(barView: GlassView, tab: View, xInBar: Float) {
        bar = barView
        cy = barView.height / 2f
        cx = xInBar
        val w = fit(tab)
        val h = layoutParams.height
        if (!dragging) {
            dragging = true
            stop()
            clipTo(barView)
            if (visibility != VISIBLE) {
                scaleX = (tab.width - 4f * density) / w
                scaleY = tab.height.toFloat() / h
            }
            alpha = 1f
            visibility = VISIBLE
            animate().scaleX(1f).scaleY(1f).setDuration(GROW_MS.toLong())
                .setInterpolator(Motion.EMPHASIZED_DECELERATE).start()
        }
        place(barView, w, h)
        invalidate()
    }

    fun play(
        barView: GlassView,
        fromX: Float,
        to: View,
        grown: Boolean,
        onSettled: () -> Unit
    ) {
        Haptics.nav(barView, dragging = false)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            jiggle(barView, if (centreInBar(to, barView) > fromX) 1 else -1)
            onSettled()
            return
        }
        stop()
        dragging = false
        bar = barView
        val toX = centreInBar(to, barView)
        jiggle(barView, if (toX > fromX) 1 else -1)
        cy = barView.height / 2f
        val w = fit(to)
        val h = layoutParams.height
        val restX = (to.width - 4f * density) / w
        val restY = to.height.toFloat() / h
        clipTo(barView)

        val glide = Motion.Spring(0f, 1f, 0f, GLIDE_STIFFNESS, GLIDE_DAMPING, 0.004f)
        val glideMs = max(1L, glide.durationMs)
        var peakSpeed = 1e-3f
        for (i in 1 until 40) {
            peakSpeed = max(peakSpeed, speed(glide, i / 40f))
        }
        val reach = min(1f, abs(toX - fromX) / max(1, to.width))
        val settleAt = GLIDE_DELAY_MS + (glideMs * 0.7f).roundToInt()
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
                if (settle > 0f && !settled) {
                    settled = true
                    onSettled()
                }
                cx = fromX + (toX - fromX) * glide.getInterpolation(travel)
                scaleX = lerp(restX, 1f, presence) * (1f + STRETCH * spd)
                scaleY = lerp(restY, 1f, presence) * (1f - (STRETCH / 3f) * spd)
                alpha = clamp(presence * 1.6f)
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

    private fun stop() {
        animate().cancel()
        animator?.let {
            it.removeAllListeners()
            it.cancel()
        }
        animator = null
    }

    private fun fit(tab: View): Int {
        val w = (tab.width + GROW_W_DP * density).roundToInt()
        val h = (tab.height + GROW_H_DP * density).roundToInt()
        val lp = layoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            layoutParams = lp
        }
        return w
    }

    private fun place(barView: View, w: Int, h: Int) {
        val px = barView.pivotX
        val py = barView.pivotY
        translationX = barView.left + barView.translationX + px + (cx - px) * barView.scaleX - left - w / 2f
        translationY = barView.top + barView.translationY + py + (cy - py) * barView.scaleY - top - h / 2f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = min(w, h) / 2f
        lensClip.reset()
        lensClip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, Path.Direction.CW)
        rim = GlassView.rim(r, density).apply { setBounds(0, 0, w, h) }
    }

    override fun onDraw(canvas: Canvas) {
        val barView = bar ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !canvas.isHardwareAccelerated) return
        drawLens(canvas, barView)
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
                setFloatUniform("depthEffect", 1f)
                setFloatUniform("chromaticAberration", 1f)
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
        val isDark = com.edusync.core.designsystem.ThemeManager.isDarkMode(context)
        canvas.drawColor(if (isDark) TINT else 0x14000000)
        canvas.restore()
        rim?.draw(canvas)
    }

    companion object {
        private const val GLIDE_DELAY_MS = 16L
        private const val GROW_MS = 90f
        private const val SETTLE_MS = 140f
        private const val GLIDE_STIFFNESS = 1000f
        private const val GLIDE_DAMPING = 0.82f
        private const val MAGNIFY = 1.12f
        private const val GROW_W_DP = 12f
        private const val GROW_H_DP = 6f
        private const val STRETCH = 0.26f
        private const val REFRACTION_DP = 16f
        private const val TINT = 0x10FFFFFF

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

        fun jiggle(bar: GlassView, dir: Int) {
            bar.animate().cancel()
            bar.pivotX = bar.width / 2f
            bar.pivotY = bar.height / 2f
            bar.animate()
                .translationX(dir * 3f * bar.resources.displayMetrics.density)
                .scaleX(1.018f)
                .scaleY(0.982f)
                .setDuration(110L)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .withEndAction {
                    bar.animate()
                        .translationX(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240L)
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
