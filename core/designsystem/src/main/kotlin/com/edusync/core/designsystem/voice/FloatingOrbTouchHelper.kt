package com.edusync.core.designsystem.voice

import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Attaches GPU-only (translationX/translationY) gestures to a floating orb overlay:
 * - Tap: start/stop recording (or toggle action)
 * - Drag: reposition orb smoothly within parent bounds
 * - Long-press: open the main app / expand assistant
 */
object FloatingOrbTouchHelper {

    fun attach(
        orb: View,
        onTap: () -> Unit,
        onLongPress: () -> Unit,
        onTouchSpecular: ((x: Float, y: Float, strength: Float) -> Unit)? = null
    ) {
        val touchSlop = ViewConfiguration.get(orb.context).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        val handler = Handler(Looper.getMainLooper())

        var downRawX = 0f
        var downRawY = 0f
        var startTransX = 0f
        var startTransY = 0f
        var isDragging = false
        var longPressFired = false

        val longPressRunnable = Runnable {
            if (!isDragging) {
                longPressFired = true
                orb.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongPress()
            }
        }

        orb.setOnTouchListener { v, event ->
            val nx = if (v.width > 0) (event.x / v.width).coerceIn(0f, 1f) else 0.5f
            val ny = if (v.height > 0) (event.y / v.height).coerceIn(0f, 1f) else 0.5f
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startTransX = v.translationX
                    startTransY = v.translationY
                    isDragging = false
                    longPressFired = false
                    onTouchSpecular?.invoke(nx, ny, 1f)
                    handler.postDelayed(longPressRunnable, longPressTimeout)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    onTouchSpecular?.invoke(nx, ny, 1f)
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (isDragging) {
                        val parent = v.parent as? View
                        var nextX = startTransX + dx
                        var nextY = startTransY + dy
                        if (parent != null && parent.width > 0 && parent.height > 0) {
                            val minX = -(v.left.toFloat())
                            val maxX = (parent.width - v.right).toFloat()
                            val minY = -(v.top.toFloat())
                            val maxY = (parent.height - v.bottom).toFloat()
                            nextX = nextX.coerceIn(minX.coerceAtMost(maxX), maxX.coerceAtLeast(minX))
                            nextY = nextY.coerceIn(minY.coerceAtMost(maxY), maxY.coerceAtLeast(minY))
                        }
                        v.translationX = nextX
                        v.translationY = nextY
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    onTouchSpecular?.invoke(nx, ny, 0f)
                    if (!isDragging && !longPressFired) {
                        v.performClick()
                        onTap()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    onTouchSpecular?.invoke(nx, ny, 0f)
                    true
                }

                else -> false
            }
        }
    }
}
