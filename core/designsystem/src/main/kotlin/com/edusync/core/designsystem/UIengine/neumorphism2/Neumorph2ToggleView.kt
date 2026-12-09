package com.edusync.core.designsystem.UIengine.neumorphism2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.glass.Haptics
import kotlin.math.min

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Tactile Toggle Switch**.
 *
 * - Deep carved concave pill track well (zero-blur multi-step 3D depth on ALL devices).
 * - OFF: Sculpted 3D pearl-silver concave metallic thumb knob with drop shadow.
 * - ON: Luminous Blue -> Electric Violet -> Orchid Magenta (or Electric Cyan) 3D glowing orb.
 */
class Neumorph2ToggleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    fun interface OnCheckedChangeListener {
        fun onCheckedChanged(view: Neumorph2ToggleView, isChecked: Boolean)
    }

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var checked = false
    private var useCyanAccent = false
    private var thumbFraction = 0f
    private var animator: ValueAnimator? = null
    private var listener: OnCheckedChangeListener? = null

    private val trackDrawable = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.RECESSED,
        999f * density,
        density
    )

    private val knobShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_DARK
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val knobInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val knobGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.NEON_GLOW
    }
    private val knobRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
        color = 0x66FFFFFF
    }

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.Neumorph2ToggleView)
            checked = a.getBoolean(R.styleable.Neumorph2ToggleView_neu2Checked, false)
            thumbFraction = if (checked) 1f else 0f
            a.recycle()
        }
        if (caps.enableLuminousGlowBlur) {
            knobGlowPaint.maskFilter = BlurMaskFilter(5.5f * density, BlurMaskFilter.Blur.NORMAL)
        }
        trackDrawable.callback = this
        isClickable = true
        isFocusable = true
        setOnClickListener {
            setChecked(!checked, animate = true, notify = true)
            Haptics.nav(this, dragging = false)
        }
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean {
        return super.verifyDrawable(who) || who === trackDrawable
    }

    fun isChecked(): Boolean = checked

    fun setCyanAccent(enabled: Boolean) {
        if (useCyanAccent == enabled) return
        useCyanAccent = enabled
        knobGlowPaint.color = if (enabled) Neumorph2Tokens.CYAN_GLOW else Neumorph2Tokens.NEON_GLOW
        invalidate()
    }

    fun setOnCheckedChangeListener(onCheckedChange: OnCheckedChangeListener?) {
        listener = onCheckedChange
    }

    fun setChecked(value: Boolean, animate: Boolean = true, notify: Boolean = false) {
        if (checked == value && !notify) return
        checked = value
        val target = if (checked) 1f else 0f
        animator?.cancel()
        if (!animate) {
            thumbFraction = target
            invalidate()
        } else {
            val durationMs = (240L * caps.animationDurationScale).toLong().coerceAtLeast(100L)
            animator = ValueAnimator.ofFloat(thumbFraction, target).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator(2.0f)
                addUpdateListener {
                    thumbFraction = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        if (notify) {
            listener?.onCheckedChanged(this, checked)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defaultW = (64f * density).toInt()
        val defaultH = (34f * density).toInt()
        setMeasuredDimension(
            resolveSize(defaultW, widthMeasureSpec),
            resolveSize(defaultH, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        trackDrawable.setBounds(0, 0, w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        trackDrawable.draw(canvas)

        val pad = 4.0f * density
        val radius = ((min(width, height) / 2f) - pad).coerceAtLeast(6f * density)
        val minCx = pad + radius
        val maxCx = (width - pad - radius).coerceAtLeast(minCx)
        val cx = minCx + (maxCx - minCx) * thumbFraction
        val cy = height / 2f

        // Real 3D drop shadow cast by the knob inside the recessed track
        canvas.drawCircle(cx + 1.8f * density, cy + 2.0f * density, radius, knobShadowPaint)

        if (thumbFraction >= 0.45f) {
            if (caps.enableLuminousGlowBlur) {
                knobGlowPaint.alpha = (180 * thumbFraction).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, radius * 1.08f, knobGlowPaint)
            }
            knobPaint.shader = if (useCyanAccent) {
                LinearGradient(
                    cx - radius, cy - radius, cx + radius, cy + radius,
                    Neumorph2Tokens.CYAN_GRADIENT_COLORS,
                    null,
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    cx - radius, cy - radius, cx + radius, cy + radius,
                    Neumorph2Tokens.NEON_GRADIENT_COLORS,
                    Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, radius, knobPaint)
            canvas.drawCircle(cx, cy, radius - 0.5f * density, knobRimPaint)
        } else {
            knobPaint.shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                Neumorph2Tokens.PEARL_OUTER_TOP,
                Neumorph2Tokens.PEARL_OUTER_BOTTOM,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, knobPaint)

            val dishR = radius * 0.68f
            knobInnerPaint.shader = LinearGradient(
                cx - dishR, cy - dishR, cx + dishR, cy + dishR,
                Neumorph2Tokens.PEARL_INNER_TOP,
                Neumorph2Tokens.PEARL_INNER_BOTTOM,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, dishR, knobInnerPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
