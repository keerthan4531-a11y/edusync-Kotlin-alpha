package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SurfaceDrawable
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 1:1 port of MeeTube's GlassChipTrack:
 * Asymmetric jelly spring segmented chip track with 45° AGSL specular rim and tactile haptics.
 */
class GlassChipTrack @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    fun interface OnChipPicked {
        fun onPicked(index: Int)
    }

    private val dp = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillRect = RectF()
    private val rim = GlassView.rim(22f * dp, dp)
    private val neu2ActivePill = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.PILL,
        999f * dp,
        dp
    )

    private val leftHolder = FloatValueHolder(0f)
    private val rightHolder = FloatValueHolder(0f)
    private val liftHolder = FloatValueHolder(0f)

    private val leftSpring = SpringAnimation(leftHolder).apply {
        addUpdateListener { _, _, _ -> invalidate() }
    }
    private val rightSpring = SpringAnimation(rightHolder).apply {
        addUpdateListener { _, _, _ -> invalidate() }
    }
    private val liftSpring = SpringAnimation(liftHolder).apply {
        spring = SpringForce().setDampingRatio(0.5f).setStiffness(450f)
        addUpdateListener { _, _, _ -> invalidate() }
    }

    private var selectedIndex = 0
    private var listener: OnChipPicked? = null
    private var placed = false
    private var downX = 0f

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_ALWAYS
        setBackgroundResource(R.drawable.bg_glass_pill)
        val pad = (4f * dp).toInt()
        setPadding(pad, pad, pad, pad)
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        setWillNotDraw(false)
    }

    fun setChips(labels: List<String>, initialIndex: Int = 0, onPicked: OnChipPicked) {
        listener = onPicked
        selectedIndex = initialIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
        row.removeAllViews()
        placed = false

        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        if (isNeu2) {
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.RECESSED,
                999f * dp,
                dp
            )
            setTag(R.id.tag_neu2_dark_applied, "locked")
        }
        val activeInk = if (isNeu2) {
            Neumorph2Tokens.CYAN_BRIGHT
        } else {
            ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface)
        }
        val idleInk = if (isNeu2) {
            Neumorph2Tokens.TEXT_SECONDARY
        } else {
            ContextCompat.getColor(context, R.color.mobile_color_on_surface)
        }

        labels.forEachIndexed { idx, label ->
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                val hPad = (14f * dp).toInt()
                setPadding(hPad, 0, hPad, 0)
                setTextColor(if (idx == selectedIndex) activeInk else idleInk)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (34f * dp).toInt()
                )
                setOnClickListener {
                    select(idx, notify = true)
                }
            }
            row.addView(tv)
        }
        requestLayout()
    }

    fun select(index: Int, notify: Boolean = false) {
        if (index !in 0 until row.childCount) return
        val prev = selectedIndex
        selectedIndex = index
        Haptics.nav(this, dragging = false)
        updateInk()

        val target = row.getChildAt(index)
        val toLeft = target.left.toFloat() + paddingLeft
        val toRight = target.right.toFloat() + paddingLeft

        if (!placed || target.width == 0) {
            leftHolder.value = toLeft
            rightHolder.value = toRight
            placed = true
            invalidate()
        } else {
            val movingRight = index >= prev
            // Asymmetric jelly springs: leading edge snaps faster than trailing edge
            leftSpring.spring = SpringForce(toLeft)
                .setStiffness(if (movingRight) 380f else 900f)
                .setDampingRatio(if (movingRight) 0.68f else 0.55f)
            rightSpring.spring = SpringForce(toRight)
                .setStiffness(if (movingRight) 900f else 380f)
                .setDampingRatio(if (movingRight) 0.55f else 0.68f)
            leftSpring.start()
            rightSpring.start()

            liftHolder.value = 1f
            liftSpring.animateToFinalPosition(0f)
        }

        val scrollTarget = (target.left + target.width / 2) - width / 2
        smoothScrollTo(max(0, scrollTarget), 0)
        if (notify) listener?.onPicked(index)
    }

    private fun updateInk() {
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        val activeInk = if (isNeu2) {
            Neumorph2Tokens.CYAN_BRIGHT
        } else {
            ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface)
        }
        val idleInk = if (isNeu2) {
            Neumorph2Tokens.TEXT_SECONDARY
        } else {
            ContextCompat.getColor(context, R.color.mobile_color_on_surface)
        }
        for (i in 0 until row.childCount) {
            (row.getChildAt(i) as? TextView)?.setTextColor(if (i == selectedIndex) activeInk else idleInk)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        rim.setBounds(0, 0, width, height)
        if (!placed && selectedIndex in 0 until row.childCount) {
            val target = row.getChildAt(selectedIndex)
            if (target.width > 0) {
                leftHolder.value = target.left.toFloat() + paddingLeft
                rightHolder.value = target.right.toFloat() + paddingLeft
                placed = true
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) downX = ev.x
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && abs(ev.x - downX) > slop) {
            liftSpring.animateToFinalPosition(1f)
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            liftSpring.animateToFinalPosition(0f)
        }
        return super.onTouchEvent(ev)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (placed && rightHolder.value > leftHolder.value) {
            val swell = liftHolder.value * 2.5f * dp
            val l = leftHolder.value - swell + scrollX
            val r = rightHolder.value + swell + scrollX
            val t = paddingTop.toFloat() - swell * 0.5f
            val b = (height - paddingBottom).toFloat() + swell * 0.5f
            pillRect.set(l, t, r, b)
            val radius = (b - t) / 2f
            if (ThemeManager.isNeumorphism2Dark(context)) {
                neu2ActivePill.setBounds(
                    pillRect.left.toInt(),
                    pillRect.top.toInt(),
                    pillRect.right.toInt(),
                    pillRect.bottom.toInt()
                )
                neu2ActivePill.draw(canvas)
            } else {
                pillPaint.shader = null
                pillPaint.color = ContextCompat.getColor(context, R.color.mobile_color_inverse_surface)
                canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
            }
        }
        super.dispatchDraw(canvas)
        if (ThemeManager.isLiquidGlass(context)) {
            rim.draw(canvas)
        }
    }
}
