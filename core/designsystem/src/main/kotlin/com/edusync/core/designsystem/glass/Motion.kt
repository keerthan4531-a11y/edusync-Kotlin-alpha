package com.edusync.core.designsystem.glass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

object Motion {
    val EMPHASIZED_DECELERATE: Interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val STANDARD: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    private const val FROST_MS = 320L
    private const val FROST_BLUR_DP = 14f

    fun frostIn(view: View) {
        val caps = AdaptiveUiEngine.capabilities(view.context)
        val scaledDuration = (FROST_MS * caps.animationDurationScale).toLong().coerceAtLeast(110L)
        view.animate().cancel()
        view.alpha = 0f
        view.animate()
            .alpha(1f)
            .setDuration(scaledDuration)
            .setInterpolator(EMPHASIZED_DECELERATE)
            .withLayer()
            .start()
        if (!caps.enableFrostTransitionBlur || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val density = view.resources.displayMetrics.density
        val startBlur = FROST_BLUR_DP * density
        ValueAnimator.ofFloat(startBlur, 0f).apply {
            duration = scaledDuration
            interpolator = EMPHASIZED_DECELERATE
            addUpdateListener { anim ->
                val r = anim.animatedValue as Float
                view.setRenderEffect(
                    if (r < 0.5f) null
                    else RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                )
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    view.setRenderEffect(null)
                }
            })
            start()
        }
    }

    class Spring(
        private val from: Float,
        private val to: Float,
        velocity: Float,
        stiffness: Float,
        dampingRatio: Float,
        threshold: Float
    ) : Interpolator {

        val durationMs: Long
        private val omega0 = sqrt(stiffness)
        private val zeta = dampingRatio
        private val x0 = from - to
        private val v0 = velocity
        private val omegaD = if (zeta < 1f) omega0 * sqrt(1f - zeta * zeta) else 0f

        init {
            val tSettle = if (zeta > 0f && omega0 > 0f) {
                (-ln(threshold.toDouble()) / (zeta * omega0)).toFloat()
            } else {
                0.3f
            }
            durationMs = (tSettle * 1000f).toLong().coerceIn(120L, 650L)
        }

        override fun getInterpolation(input: Float): Float {
            if (input <= 0f) return 0f
            if (input >= 1f) return 1f
            val t = input * (durationMs / 1000f)
            val value = if (zeta < 1f && omegaD > 0f) {
                val c2 = (v0 + zeta * omega0 * x0) / omegaD
                to + exp(-zeta * omega0 * t) * (x0 * cos(omegaD * t) + c2 * sin(omegaD * t))
            } else {
                to + exp(-omega0 * t) * (x0 + (v0 + omega0 * x0) * t)
            }
            val span = to - from
            return if (span == 0f) 1f else (value - from) / span
        }
    }
}
