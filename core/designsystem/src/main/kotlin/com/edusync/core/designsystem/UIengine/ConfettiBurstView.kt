package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ultra-lightweight pure-Canvas celebration confetti burst overlay (0 KB external dependencies).
 *
 * Uses flat primitive arrays (zero allocations per frame in [onDraw]) and adapts particle count
 * directly to [AdaptiveUiEngine] so even Android 10/11 low-end GPUs stay locked at 60fps.
 * Automatically detaches itself from the host decor overlay after ~1.15s.
 */
class ConfettiBurstView private constructor(
    context: Context,
    private val originX: Float,
    private val originY: Float,
    private val count: Int
) : View(context) {

    private val px = FloatArray(count)
    private val py = FloatArray(count)
    private val vx = FloatArray(count)
    private val vy = FloatArray(count)
    private val rot = FloatArray(count)
    private val vRot = FloatArray(count)
    private val size = FloatArray(count)
    private val shape = IntArray(count) // 0 = ribbon rect, 1 = circle dot
    private val color = IntArray(count)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var startTimeMs = 0L
    private var lastFrameMs = 0L
    private val density = resources.displayMetrics.density
    private val gravityPx = 920f * density
    private val durationMs = 1150L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val rng = Random(SystemClock.uptimeMillis())
        for (i in 0 until count) {
            px[i] = originX
            py[i] = originY
            // Upward fan burst (-145 deg to -35 deg) with a few wider sparkles
            val angleDeg = -90.0 + rng.nextDouble(-68.0, 68.0)
            val rad = angleDeg * (PI / 180.0)
            val speed = (240f + rng.nextFloat() * 360f) * density
            vx[i] = (cos(rad) * speed).toFloat()
            vy[i] = (sin(rad) * speed).toFloat()
            rot[i] = rng.nextFloat() * 360f
            vRot[i] = (rng.nextFloat() - 0.5f) * 520f
            size[i] = (4.5f + rng.nextFloat() * 4.5f) * density
            shape[i] = if (rng.nextFloat() < 0.72f) 0 else 1
            color[i] = PALETTE[i % PALETTE.size]
        }
    }

    private var detached = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        detached = false
        startTimeMs = SystemClock.uptimeMillis()
        lastFrameMs = startTimeMs
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        detached = true
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (detached || !isAttachedToWindow) return
        val now = SystemClock.uptimeMillis()
        val elapsed = now - startTimeMs
        if (elapsed >= durationMs) {
            (parent as? ViewGroup)?.removeView(this)
            return
        }

        val dt = ((now - lastFrameMs).coerceIn(1L, 36L)) / 1000f
        lastFrameMs = now

        val progress = elapsed.toFloat() / durationMs.toFloat()
        val alphaFactor = if (progress > 0.65f) {
            (1f - (progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        } else {
            1f
        }
        val alphaInt = (alphaFactor * 255f).toInt().coerceIn(0, 255)
        val drag = 1f - (1.4f * dt).coerceAtMost(0.2f)

        for (i in 0 until count) {
            vx[i] *= drag
            vy[i] = vy[i] * drag + gravityPx * dt
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            rot[i] += vRot[i] * dt

            paint.color = color[i]
            paint.alpha = alphaInt
            val s = size[i]
            if (shape[i] == 1) {
                canvas.drawCircle(px[i], py[i], s * 0.45f, paint)
            } else {
                canvas.save()
                canvas.translate(px[i], py[i])
                canvas.rotate(rot[i])
                canvas.drawRoundRect(-s * 0.65f, -s * 0.3f, s * 0.65f, s * 0.3f, s * 0.2f, s * 0.2f, paint)
                canvas.restore()
            }
        }

        postInvalidateOnAnimation()
    }

    companion object {
        private val PALETTE = intArrayOf(
            0xFF22D3EE.toInt(), // Cyan
            0xFFA855F7.toInt(), // Violet
            0xFF34D399.toInt(), // Emerald
            0xFFFBBF24.toInt(), // Amber Gold
            0xFFF472B6.toInt(), // Pink
            0xFF60A5FA.toInt()  // Sky Blue
        )

        /**
         * Fires a burst originating from the visual center of [anchorView].
         */
        fun trigger(anchorView: View) {
            if (!anchorView.isAttachedToWindow) return
            val root = anchorView.rootView as? ViewGroup ?: return
            val caps = AdaptiveUiEngine.capabilities(anchorView.context)
            val particleCount = when (caps.tier) {
                PerformanceTier.ULTRA -> 42
                PerformanceTier.BALANCED -> 26
                PerformanceTier.LITE -> 16
                PerformanceTier.ULTRA_LITE -> 10
            }

            val anchorLoc = IntArray(2)
            val rootLoc = IntArray(2)
            anchorView.getLocationInWindow(anchorLoc)
            root.getLocationInWindow(rootLoc)

            val cx = (anchorLoc[0] - rootLoc[0]) + anchorView.width * 0.5f
            val cy = (anchorLoc[1] - rootLoc[1]) + anchorView.height * 0.45f

            val overlay = ConfettiBurstView(anchorView.context, cx, cy, particleCount)
            overlay.elevation = 96f * anchorView.resources.displayMetrics.density
            root.addView(
                overlay,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
    }
}
