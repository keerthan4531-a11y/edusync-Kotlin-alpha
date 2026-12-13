package com.edusync.core.designsystem.glass

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine

/**
 * iOS 26 Tactile Spring Press Physics Helper.
 *
 * Attaches non-intrusive physics-based scale-down (`0.968f`) on touch down and snappy
 * damped spring rebound on release/cancel to interactive cards, pills, and CTA buttons.
 * Preserves existing click listeners and scroll interception cleanly.
 */
object TactileSpringHelper {

    private const val PRESSED_SCALE_CARD = 0.974f
    private const val PRESSED_SCALE_PILL = 0.952f
    private const val STIFFNESS_DOWN = 950f
    private const val STIFFNESS_UP = 580f
    private const val DAMPING_UP = 0.64f

    fun applyToTree(root: View) {
        if (AdaptiveUiEngine.getActiveTier(root.context) == com.edusync.core.designsystem.UIengine.PerformanceTier.ULTRA_LITE) {
            return
        }
        applyRecursive(root)
    }

    private fun applyRecursive(view: View) {
        if (shouldAttach(view)) {
            attach(view)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i))
            }
        }
    }

    private fun shouldAttach(view: View): Boolean {
        if (view.getTag(R.id.tag_tactile_spring_applied) == true ||
            view.getTag(R.id.tag_tactile_press_attached) == true
        ) {
            return false
        }
        if (!view.isClickable) return false
        if (view is EditText || view is GlassChipTrack || view is NavLens) return false
        // Skip tiny utility views or full-screen containers
        return view.background != null || view.foreground != null
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: View, pressScaleOverride: Float? = null) {
        if (view.getTag(R.id.tag_tactile_spring_applied) == true ||
            view.getTag(R.id.tag_tactile_press_attached) == true
        ) {
            return
        }
        view.setTag(R.id.tag_tactile_spring_applied, true)

        val useSprings = AdaptiveUiEngine.capabilities(view.context).enableTactileSprings
        if (!useSprings) {
            // Ultra-lightweight press feedback for LITE/Android 10-11 devices (zero physics allocation)
            view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val target = pressScaleOverride ?: 0.975f
                        v.animate().scaleX(target).scaleY(target).setDuration(70L).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
                    }
                }
                false
            }
            return
        }

        val springX = SpringAnimation(view, DynamicAnimation.SCALE_X, 1f)
        val springY = SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f)

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val density = v.resources.displayMetrics.density
                    val target = pressScaleOverride ?: if (v.height > 0 && v.height <= 56 * density) {
                        PRESSED_SCALE_PILL
                    } else {
                        PRESSED_SCALE_CARD
                    }
                    animateScale(springX, springY, target, STIFFNESS_DOWN, 0.92f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animateScale(springX, springY, 1f, STIFFNESS_UP, DAMPING_UP)
                }
            }
            // Return false so standard OnClickListener, ripple, and parent scroll views still work
            false
        }
    }

    private fun animateScale(
        springX: SpringAnimation,
        springY: SpringAnimation,
        target: Float,
        stiffness: Float,
        dampingRatio: Float
    ) {
        springX.spring = SpringForce(target)
            .setStiffness(stiffness)
            .setDampingRatio(dampingRatio)
        springY.spring = SpringForce(target)
            .setStiffness(stiffness)
            .setDampingRatio(dampingRatio)
        springX.start()
        springY.start()
    }
}
