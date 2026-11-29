package com.edusync.core.designsystem.glass

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs

/**
 * 1:1 tactile haptic vocabulary ported from MeeTube's Haptics.java.
 */
object Haptics {

    private var downX = 0f
    private var downY = 0f
    private var tapTarget: View? = null
    private val loc = IntArray(2)

    fun tap(view: View) {
        if (!view.isHapticFeedbackEnabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    fun confirm(view: View) = tap(view)

    fun nav(view: View, dragging: Boolean = false) {
        val constant = when {
            dragging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    /**
     * Global tap detector from Activity.dispatchTouchEvent:
     * gives a crisp haptic tick to any clickable view when a tap completes inside it.
     */
    fun onTouch(root: View, ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                tapTarget = findClickableAt(root, ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_MOVE -> {
                val target = tapTarget ?: return
                val slop = ViewConfiguration.get(root.context).scaledTouchSlop
                if (abs(ev.rawX - downX) > slop || abs(ev.rawY - downY) > slop) {
                    tapTarget = null
                } else if (!isInside(target, ev.rawX, ev.rawY)) {
                    tapTarget = null
                }
            }
            MotionEvent.ACTION_UP -> {
                val target = tapTarget
                tapTarget = null
                if (target != null && target.isShown && isInside(target, ev.rawX, ev.rawY)) {
                    tap(target)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                tapTarget = null
            }
        }
    }

    private fun isInside(view: View, rawX: Float, rawY: Float): Boolean {
        view.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + view.width &&
            rawY >= loc[1] && rawY <= loc[1] + view.height
    }

    private fun findClickableAt(view: View, rawX: Float, rawY: Float): View? {
        if (!view.isShown || !isInside(view, rawX, rawY)) return null
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                val hit = findClickableAt(view.getChildAt(i), rawX, rawY)
                if (hit != null) return hit
            }
        }
        return if (view.isClickable && view.isEnabled) view else null
    }
}
