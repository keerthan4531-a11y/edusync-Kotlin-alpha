package com.edusync.core.designsystem.UIengine

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.FragmentTransaction
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.Motion
import java.text.NumberFormat
import kotlin.math.abs

/**
 * Pure Kotlin + XML Views Motion Toolkit for EduSync.
 *
 * All animations operate strictly on GPU RenderThread properties (`translationX/Y`, `scaleX/Y`,
 * `alpha`, `rotation`, `rotationY`) with zero external animation dependencies, keeping APK size
 * minimal and maintaining silky 60fps across Android 10–16 via [AdaptiveUiEngine].
 */
object UiMotionKit {

    private val decelerate = DecelerateInterpolator(1.8f)
    private val badgeOvershoot = OvershootInterpolator(1.6f)

    /**
     * 1. Apple/Linear-style Staggered Card Cascade Entrance.
     * Auto-discovers the primary vertical content container inside a Fragment's root view and
     * glides its visible cards into place smoothly. Respects [AdaptiveUiEngine] performance tiers.
     */
    fun animateStaggeredEntrance(root: View) {
        if (root.getTag(R.id.tag_stagger_animated) == true) return
        root.setTag(R.id.tag_stagger_animated, true)

        val caps = AdaptiveUiEngine.capabilities(root.context)
        val container = findPrimaryVerticalContainer(root) ?: return
        val density = root.resources.displayMetrics.density

        val maxCards = when (caps.tier) {
            PerformanceTier.ULTRA -> 7
            PerformanceTier.BALANCED -> 5
            PerformanceTier.LITE -> 4
            PerformanceTier.ULTRA_LITE -> 3
        }
        val staggerStepMs = when (caps.tier) {
            PerformanceTier.ULTRA -> 38L
            PerformanceTier.BALANCED -> 24L
            PerformanceTier.LITE -> 0L
            PerformanceTier.ULTRA_LITE -> 0L
        }
        val durationMs = if (caps.tier == PerformanceTier.ULTRA_LITE) {
            120L
        } else {
            (when (caps.tier) {
                PerformanceTier.ULTRA -> 280L
                PerformanceTier.BALANCED -> 220L
                PerformanceTier.LITE -> 150L
                PerformanceTier.ULTRA_LITE -> 120L
            } * caps.animationDurationScale).toLong().coerceAtLeast(100L)
        }

        val offsetPx = when (caps.tier) {
            PerformanceTier.ULTRA -> 18f * density
            PerformanceTier.BALANCED -> 12f * density
            PerformanceTier.LITE -> 7f * density
            PerformanceTier.ULTRA_LITE -> 5f * density
        }

        var animatedCount = 0
        for (i in 0 until container.childCount) {
            if (animatedCount >= maxCards) break
            val child = container.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE) continue

            child.animate().cancel()
            child.alpha = 0f
            child.translationY = offsetPx
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(animatedCount * staggerStepMs)
                .setDuration(durationMs)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
            animatedCount++
        }
    }

    private fun findPrimaryVerticalContainer(root: View): ViewGroup? {
        if (root is ScrollView || root is NestedScrollView) {
            val vg = root as ViewGroup
            return vg.getChildAt(0) as? ViewGroup
        }
        if (root is ViewGroup) {
            if (root.childCount == 1) {
                val only = root.getChildAt(0)
                if (only is ScrollView || only is NestedScrollView) {
                    return only.getChildAt(0) as? ViewGroup
                }
                if (only is ViewGroup && only.childCount > 1) {
                    return only
                }
            }
            if (root.childCount > 1) return root
        }
        return null
    }

    /**
     * 2. Animated Number Count-Up Telemetry (XP, Coins, Streak, ATS Score %).
     * Smoothly rolls from the previous displayed value (cached via tag) to [targetValue].
     */
    fun animateNumberCountUp(
        textView: TextView,
        targetValue: Int,
        prefix: String = "",
        suffix: String = "",
        useGrouping: Boolean = true
    ) {
        val prevValue = (textView.getTag(R.id.tag_last_count_value) as? Int)
        val nf = if (useGrouping) NumberFormat.getInstance() else null
        fun format(v: Int): String = "$prefix${nf?.format(v) ?: v.toString()}$suffix"

        (textView.getTag(R.id.tag_countup_animator) as? ValueAnimator)?.cancel()

        val caps = AdaptiveUiEngine.capabilities(textView.context)
        if (prevValue == targetValue) {
            textView.text = format(targetValue)
            return
        }

        val startVal = prevValue ?: (targetValue * 0.55f).toInt().coerceAtLeast(0)
        textView.setTag(R.id.tag_last_count_value, targetValue)

        val baseDuration = when (caps.tier) {
            PerformanceTier.ULTRA -> 520L
            PerformanceTier.BALANCED -> 380L
            PerformanceTier.LITE -> 240L
            PerformanceTier.ULTRA_LITE -> 160L
        }
        val duration = (baseDuration * caps.animationDurationScale).toLong().coerceAtLeast(140L)

        val anim = ValueAnimator.ofInt(startVal, targetValue).apply {
            this.duration = duration
            interpolator = decelerate
            addUpdateListener { va ->
                textView.text = format(va.animatedValue as Int)
            }
        }
        textView.setTag(R.id.tag_countup_animator, anim)
        UiLifecycleGuard.bindAnimatorToView(textView, anim)
        anim.start()
    }

    /**
     * 3. Duolingo-style Micro Badge / Card Celebration Pop.
     */
    fun animateBadgePop(view: View) {
        val caps = AdaptiveUiEngine.capabilities(view.context)
        val durationUp = (130L * caps.animationDurationScale).toLong().coerceAtLeast(80L)
        val durationSettle = (240L * caps.animationDurationScale).toLong().coerceAtLeast(130L)
        view.animate().cancel()
        view.animate()
            .scaleX(1.06f)
            .scaleY(1.06f)
            .setDuration(durationUp)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(durationSettle)
                    .setInterpolator(badgeOvershoot)
                    .start()
            }
            .start()
    }

    /**
     * 4a. Authentic 3D Card Flip (`rotationY`) with GPU perspective camera distance.
     */
    fun flipCard3D(card: View, onMidpointSwap: () -> Unit) {
        val density = card.resources.displayMetrics.density
        card.cameraDistance = 9000f * density
        val caps = AdaptiveUiEngine.capabilities(card.context)
        val halfMs = (when (caps.tier) {
            PerformanceTier.ULTRA -> 170L
            PerformanceTier.BALANCED -> 145L
            PerformanceTier.LITE -> 120L
            PerformanceTier.ULTRA_LITE -> 110L
        } * caps.animationDurationScale).toLong().coerceAtLeast(85L)

        card.animate().cancel()
        card.animate()
            .rotationY(90f)
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(halfMs)
            .setInterpolator(android.view.animation.AccelerateInterpolator(1.3f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    card.animate().setListener(null)
                    onMidpointSwap()
                    card.rotationY = -90f
                    card.animate()
                        .rotationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(halfMs + 30L)
                        .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                        .start()
                }
            })
            .start()
    }

    /**
     * 4b. Tinder/Duolingo Swipe Left / Right Gesture on a Flashcard.
     * Short taps cleanly fire `view.performClick()` (preserving tap-to-3D-flip), while dragging past
     * 26% of card width glides the card out, invokes [onSwipeLeft] or [onSwipeRight], and pops the
     * next card smoothly back to center.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachSwipeCardGesture(
        card: View,
        onSwipeLeft: () -> Unit,
        onSwipeRight: () -> Unit
    ) {
        val touchSlop = ViewConfiguration.get(card.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var dragging = false

        card.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 0.9f) {
                        dragging = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        v.translationX = dx
                        val widthF = v.width.coerceAtLeast(1).toFloat()
                        v.rotation = (dx / widthF) * 9.5f
                        v.alpha = (1f - (abs(dx) / (widthF * 1.45f))).coerceIn(0.65f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (!dragging) {
                        if (ev.actionMasked == MotionEvent.ACTION_UP) {
                            v.performClick()
                        }
                        return@setOnTouchListener true
                    }
                    dragging = false
                    val dx = v.translationX
                    val threshold = v.width * 0.26f
                    if (abs(dx) >= threshold && ev.actionMasked == MotionEvent.ACTION_UP) {
                        val toRight = dx > 0f
                        Haptics.nav(v, dragging = false)
                        val exitX = if (toRight) v.width * 1.15f else -v.width * 1.15f
                        v.animate()
                            .translationX(exitX)
                            .rotation(if (toRight) 14f else -14f)
                            .alpha(0f)
                            .setDuration(170L)
                            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                            .withEndAction {
                                if (toRight) onSwipeRight() else onSwipeLeft()
                                v.translationX = 0f
                                v.rotation = 0f
                                v.scaleX = 0.93f
                                v.scaleY = 0.93f
                                v.alpha = 0f
                                v.animate()
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .alpha(1f)
                                    .setDuration(220L)
                                    .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                                    .start()
                            }
                            .start()
                    } else {
                        v.animate()
                            .translationX(0f)
                            .rotation(0f)
                            .alpha(1f)
                            .setDuration(220L)
                            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                            .start()
                    }
                    true
                }
                else -> false
            }
        }
    }

    /**
     * 6. Fluid Pure-XML Page Transitions for Fragment navigation.
     */
    fun applyFluidTransition(transaction: FragmentTransaction): FragmentTransaction =
        transaction.setCustomAnimations(
            R.anim.edusync_page_enter,
            R.anim.edusync_page_exit,
            R.anim.edusync_page_pop_enter,
            R.anim.edusync_page_pop_exit
        )
}
