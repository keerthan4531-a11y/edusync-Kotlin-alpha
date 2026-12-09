package com.edusync.core.designsystem.UIengine.neumorphism2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.glass.Haptics

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Segmented Toggle (`Closed / Open` style)**.
 *
 * Recreates the exact tactile capsule from the Dark Neumorphism 2.0 UI kit:
 * - Outer sculpted extruded dark slate capsule with top-left light highlight, deep bottom-right
 *   shadow, and crisp 1dp bevel stroke.
 * - Carved concave inset pocket highlighting the unselected slot while the active half rises
 *   flush with vibrant Electric Cyan (`#22D3EE`) typography and smooth sliding animation.
 */
class Neumorph2SegmentedToggleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    fun interface OnSegmentChangedListener {
        fun onSegmentChanged(view: Neumorph2SegmentedToggleView, selectedIndex: Int)
    }

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var leftLabel = "Closed"
    private var rightLabel = "Open"
    private var selectedIndex = 0
    private var slideFraction = 0f
    private var animator: ValueAnimator? = null
    private var listener: OnSegmentChangedListener? = null

    private val outerCapsule = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.PILL,
        999f * density,
        density
    )
    private val recessedPocket = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.RECESSED,
        999f * density,
        density
    )

    private val activeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.CYAN_BRIGHT
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.5f, resources.displayMetrics)
    }
    private val idleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.TEXT_MUTED
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.5f, resources.displayMetrics)
    }

    private val pocketRect = RectF()

    init {
        isClickable = true
        isFocusable = true
        outerCapsule.callback = this
        recessedPocket.callback = this
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean {
        return super.verifyDrawable(who) || who === outerCapsule || who === recessedPocket
    }

    fun setLabels(left: String, right: String) {
        leftLabel = left
        rightLabel = right
        invalidate()
    }

    fun getSelectedIndex(): Int = selectedIndex

    fun setOnSegmentChangedListener(onChange: OnSegmentChangedListener?) {
        listener = onChange
    }

    fun setSelectedIndex(index: Int, animate: Boolean = true, notify: Boolean = false) {
        val clamped = index.coerceIn(0, 1)
        if (selectedIndex == clamped && !notify) return
        selectedIndex = clamped
        val target = clamped.toFloat()
        animator?.cancel()
        if (!animate) {
            slideFraction = target
            invalidate()
        } else {
            val durationMs = (240L * caps.animationDurationScale).toLong().coerceAtLeast(100L)
            animator = ValueAnimator.ofFloat(slideFraction, target).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator(2.0f)
                addUpdateListener {
                    slideFraction = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        if (notify) {
            listener?.onSegmentChanged(this, selectedIndex)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = (158f * density).toInt()
        val desiredH = (44f * density).toInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        outerCapsule.setBounds(0, 0, w, h)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val tappedIndex = if (event.x < width / 2f) 0 else 1
            val nextIndex = if (tappedIndex == selectedIndex) 1 - selectedIndex else tappedIndex
            setSelectedIndex(nextIndex, animate = true, notify = true)
            Haptics.nav(this, dragging = false)
            performClick()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // 1. Sculpted outer extruded pill housing
        outerCapsule.draw(canvas)

        // 2. Carved recessed pocket sits on the INACTIVE half (slides inversely to active selection)
        val outerInset = outerCapsule.shadowInsetPx + 4.5f * density
        val innerW = (width - outerInset * 2f).coerceAtLeast(1f)
        val halfW = innerW / 2f
        val inactiveLeft = outerInset + halfW * (1f - slideFraction)
        pocketRect.set(
            inactiveLeft,
            outerInset,
            inactiveLeft + halfW,
            height - outerInset
        )
        recessedPocket.setBounds(
            pocketRect.left.toInt(),
            pocketRect.top.toInt(),
            pocketRect.right.toInt(),
            pocketRect.bottom.toInt()
        )
        recessedPocket.draw(canvas)

        // 3. Labels: Active segment glows crisp Electric Cyan, inactive recessed segment is muted slate
        val baselineY = height / 2f - (activeTextPaint.descent() + activeTextPaint.ascent()) / 2f
        val leftCx = outerInset + halfW * 0.5f
        val rightCx = outerInset + halfW * 1.5f

        val leftIsActive = slideFraction < 0.5f
        canvas.drawText(leftLabel, leftCx, baselineY, if (leftIsActive) activeTextPaint else idleTextPaint)
        canvas.drawText(rightLabel, rightCx, baselineY, if (!leftIsActive) activeTextPaint else idleTextPaint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
