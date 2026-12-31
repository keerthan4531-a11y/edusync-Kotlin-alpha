package com.edusync.core.designsystem.UIengine

import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.Motion
import kotlin.math.abs

/**
 * Modular Page-by-Page GPU RenderThread Animation Blueprint (100% Pure Kotlin + XML Views).
 *
 * Every animation operates strictly on GPU-composited properties (`translationX/Y`, `scaleX/Y`,
 * `alpha`, `rotation`) and auto-scales or short-circuits cleanly on 2GB RAM [PerformanceTier.ULTRA_LITE]
 * devices, with mandatory detach cleanup via [UiLifecycleGuard].
 */
object PageMotionBlueprint {

    private val decelerate = DecelerateInterpolator(1.7f)
    private val bounceOvershoot = OvershootInterpolator(2.1f)

    /**
     * Login & Splash: gentle logo float-in + card slide-up.
     */
    fun animateLoginFloatAndSlide(logoView: View, cardView: View) {
        val density = logoView.resources.displayMetrics.density
        val caps = AdaptiveUiEngine.capabilities(logoView.context)
        val dur = (when (caps.tier) {
            PerformanceTier.ULTRA_LITE -> 150L
            PerformanceTier.LITE -> 190L
            else -> 280L
        } * caps.animationDurationScale).toLong().coerceAtLeast(110L)

        logoView.animate().cancel()
        logoView.alpha = 0f
        logoView.translationY = -12f * density
        logoView.scaleX = 0.94f
        logoView.scaleY = 0.94f
        logoView.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(dur)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()

        cardView.animate().cancel()
        cardView.alpha = 0f
        cardView.translationY = 18f * density
        cardView.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(if (caps.tier == PerformanceTier.ULTRA_LITE) 0L else 60L)
            .setDuration(dur)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()
    }

    /**
     * Student Home Promo Slider: smooth GPU scale-focus on the centered card via RecyclerView scroll listener.
     */
    fun attachPromoScaleFocus(recyclerView: RecyclerView) {
        fun updateScale() {
            val rvWidth = recyclerView.width
            if (rvWidth <= 0) return
            val center = rvWidth * 0.5f
            for (i in 0 until recyclerView.childCount) {
                val child = recyclerView.getChildAt(i) ?: continue
                val childCenter = (child.left + child.right) * 0.5f
                val distNorm = (abs(center - childCenter) / (rvWidth * 0.65f)).coerceIn(0f, 1f)
                val scale = 1f - (0.055f * distNorm)
                child.scaleX = scale
                child.scaleY = scale
                child.alpha = 1f - (0.14f * distNorm)
            }
        }
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                updateScale()
            }
        })
        recyclerView.post { updateScale() }
    }

    /**
     * Stages Hub / Profile: smooth [ObjectAnimator] horizontal progress bar fill guarded by [UiLifecycleGuard].
     */
    fun animateProgressFill(progressBar: ProgressBar, targetProgress: Int) {
        val clamped = targetProgress.coerceIn(0, progressBar.max.coerceAtLeast(1))
        val caps = AdaptiveUiEngine.capabilities(progressBar.context)
        val dur = (when (caps.tier) {
            PerformanceTier.ULTRA_LITE -> 160L
            PerformanceTier.LITE -> 240L
            PerformanceTier.BALANCED -> 360L
            PerformanceTier.ULTRA -> 480L
        } * caps.animationDurationScale).toLong().coerceAtLeast(110L)

        progressBar.progress = 0
        val anim = ObjectAnimator.ofInt(progressBar, "progress", 0, clamped).apply {
            duration = dur
            interpolator = decelerate
        }
        UiLifecycleGuard.bindAnimatorToView(progressBar, anim)
        anim.start()
    }

    /**
     * Stage 2 Bug Hunter / Quiz: crisp wrong-answer micro-shake (`translationX ±8dp`) + haptic.
     */
    fun animateWrongShake(view: View) {
        val d = view.resources.displayMetrics.density
        val delta = 8f * d
        Haptics.nav(view, dragging = false)
        val anim = ObjectAnimator.ofFloat(
            view,
            View.TRANSLATION_X,
            0f, -delta, delta, -delta * 0.65f, delta * 0.65f, -delta * 0.25f, 0f
        ).apply {
            duration = 300L
            interpolator = decelerate
        }
        UiLifecycleGuard.bindAnimatorToView(view, anim)
        anim.start()
    }

    /**
     * Stage 2 / Stage 1: right-answer green pop + optional confetti burst.
     */
    fun animateRightPop(view: View, confettiAnchor: View? = null) {
        Haptics.confirm(view)
        UiMotionKit.animateBadgePop(view)
        if (confettiAnchor != null) {
            ConfettiBurstView.trigger(confettiAnchor)
        }
    }

    /**
     * Stage 3 Squad Chats: crisp chat message bubble pop-in from bottom.
     */
    fun animateChatBubblePopIn(view: View) {
        val density = view.resources.displayMetrics.density
        val caps = AdaptiveUiEngine.capabilities(view.context)
        val dur = if (caps.tier == PerformanceTier.ULTRA_LITE) 120L else 210L
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = 14f * density
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(dur)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()
    }

    /**
     * Stage 3 / Learning Path: task checkbox bounce-check feedback.
     */
    fun animateCheckboxBounce(view: View) {
        Haptics.confirm(view)
        view.animate().cancel()
        view.scaleX = 0.86f
        view.scaleY = 0.86f
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(240L)
            .setInterpolator(bounceOvershoot)
            .start()
    }

    /**
     * Stage 3 Projects: smooth status pill text color crossfade.
     */
    fun animateStatusPillColor(pill: TextView, @ColorInt fromColor: Int, @ColorInt toColor: Int) {
        val caps = AdaptiveUiEngine.capabilities(pill.context)
        if (caps.tier == PerformanceTier.ULTRA_LITE) {
            pill.setTextColor(toColor)
            return
        }
        val anim = ValueAnimator.ofObject(ArgbEvaluator(), fromColor, toColor).apply {
            duration = 220L
            addUpdateListener { va -> pill.setTextColor(va.animatedValue as Int) }
        }
        UiLifecycleGuard.bindAnimatorToView(pill, anim)
        anim.start()
    }

    /**
     * Stage 1 Speaking & Stage 4 Mock Interview: lightweight GPU breathing pulse ring on mic button.
     */
    fun startMicPulseRing(micView: View) {
        stopPulse(micView)
        val caps = AdaptiveUiEngine.capabilities(micView.context)
        val period = if (caps.tier == PerformanceTier.ULTRA_LITE) 850L else 620L
        val scalePeak = if (caps.tier == PerformanceTier.ULTRA_LITE) 1.05f else 1.09f

        val sx = ObjectAnimator.ofFloat(micView, View.SCALE_X, 1f, scalePeak, 1f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = period
        }
        val sy = ObjectAnimator.ofFloat(micView, View.SCALE_Y, 1f, scalePeak, 1f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = period
        }
        val al = ObjectAnimator.ofFloat(micView, View.ALPHA, 1f, 0.78f, 1f).apply {
            repeatCount = ObjectAnimator.INFINITE
            duration = period
        }
        val set = AnimatorSet().apply { playTogether(sx, sy, al) }
        micView.setTag(R.id.tag_pulse_animator, set)
        UiLifecycleGuard.bindAnimatorToView(micView, set)
        set.start()
    }

    /**
     * Notifications: ultra-lightweight subtle alpha pulse on unread badge dot (auto-cleans on detach).
     */
    fun attachUnreadDotPulse(dotView: View, active: Boolean) {
        stopPulse(dotView)
        if (!active) {
            dotView.alpha = 1f
            return
        }
        val caps = AdaptiveUiEngine.capabilities(dotView.context)
        val period = if (caps.tier == PerformanceTier.ULTRA_LITE) 1600L else 1200L
        val anim = ObjectAnimator.ofFloat(dotView, View.ALPHA, 1f, 0.45f, 1f).apply {
            duration = period
            repeatCount = ObjectAnimator.INFINITE
        }
        dotView.setTag(R.id.tag_pulse_animator, anim)
        UiLifecycleGuard.bindAnimatorToView(dotView, anim)
        anim.start()
    }

    fun stopPulse(view: View) {
        (view.getTag(R.id.tag_pulse_animator) as? android.animation.Animator)?.cancel()
        view.setTag(R.id.tag_pulse_animator, null)
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
    }

    /**
     * Profile: gentle horizontal cascade on skill chips.
     */
    fun animateSkillChipsCascade(container: ViewGroup) {
        val caps = AdaptiveUiEngine.capabilities(container.context)
        val density = container.resources.displayMetrics.density
        val step = if (caps.tier == PerformanceTier.ULTRA_LITE) 0L else 28L
        val dur = if (caps.tier == PerformanceTier.ULTRA_LITE) 120L else 210L
        val maxChips = container.childCount.coerceAtMost(8)
        for (i in 0 until maxChips) {
            val chip = container.getChildAt(i) ?: continue
            chip.animate().cancel()
            chip.alpha = 0f
            chip.translationX = 10f * density
            chip.animate()
                .alpha(1f)
                .translationX(0f)
                .setStartDelay(i * step)
                .setDuration(dur)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
        }
    }

    /**
     * Appearance: smooth GPU crossfade preview before recreating activity on theme switch.
     */
    fun animateThemeCrossfade(rootView: View, onEnd: () -> Unit) {
        rootView.animate().cancel()
        rootView.animate()
            .alpha(0.35f)
            .setDuration(130L)
            .withEndAction { onEnd() }
            .start()
    }

    /**
     * Stages Hub / Settings / Appearance: lightweight RenderThread tactile scale-press (`0.97f`)
     * that works smoothly even on 2GB RAM ULTRA_LITE devices with zero physics solver overhead.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachTactileScalePress(view: View) {
        if (view.getTag(R.id.tag_tactile_press_attached) == true) return
        view.setTag(R.id.tag_tactile_press_attached, true)
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140L).setInterpolator(decelerate).start()
                }
            }
            false // Preserve click & ripple listeners cleanly
        }
    }
}
