package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.edusync.core.designsystem.DesignTokens.CeramicLight
import com.edusync.core.designsystem.DesignTokens.ObsidianDark
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SurfaceDrawable
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens

/**
 * Continuous Resting Liquid Capsule Indicator for the iOS 26 Floating Bottom Tab Bar.
 *
 * Unlike a static selector background that teleports between tabs, this container renders
 * an elastic jelly-spring capsule behind the active tab (with asymmetric leading/trailing
 * spring stiffness) and seamlessly yields to [NavLens] whenever the magnifying droplet lifts.
 * Works identically across iOS 26 Liquid Glass, Ceramic Light Neumorphism 2.0, and Obsidian Dark.
 */
class LiquidNavPillContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private val pillRect = RectF()
    private val unitRect = RectF(0f, 0f, 1f, 1f)
    private val shaderMatrix = Matrix()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.9f * density
    }
    private val ledGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xAA60A5FA.toInt()
        if (AdaptiveUiEngine.capabilities().enableLuminousGlowBlur) {
            maskFilter = BlurMaskFilter(5.5f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }
    private val ledCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF93C5FD.toInt()
    }
    private val neu2RimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.35f * density
    }
    private val lightInnerDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.2f * density
        color = CeramicLight.INNER_SHADOW_DARK
        if (AdaptiveUiEngine.capabilities().enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(5.0f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }
    private val lightInnerBrightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.6f * density
        color = CeramicLight.INNER_SHADOW_LIGHT
        if (AdaptiveUiEngine.capabilities().enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(4.5f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }
    private val pillClipPath = Path()
    private val innerShadowRect = RectF()
    private val ledRect = RectF()
    private var cachedStyle: ThemeManager.UiStyle? = null
    private var cachedBlurTier: com.edusync.core.designsystem.UIengine.PerformanceTier? = AdaptiveUiEngine.capabilities().tier
    private var cachedShader: LinearGradient? = null
    private var cachedNeonRimShader: LinearGradient? = null
    private val neu2RecessedPill = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.RECESSED,
        999f * density,
        density
    )

    private val leftHolder = FloatValueHolder(0f)
    private val rightHolder = FloatValueHolder(0f)
    private val alphaHolder = FloatValueHolder(1f)

    private val leftSpring = SpringAnimation(leftHolder).apply {
        addUpdateListener { _, _, _ -> invalidate() }
    }
    private val rightSpring = SpringAnimation(rightHolder).apply {
        addUpdateListener { _, _, _ -> invalidate() }
    }
    private val alphaSpring = SpringAnimation(alphaHolder).apply {
        spring = SpringForce(1f).setStiffness(520f).setDampingRatio(0.95f)
        addUpdateListener { _, _, _ -> invalidate() }
    }

    val tabRow: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
        clipToPadding = false
    }

    private var activeIndex = 0
    private var placed = false
    private var pillHiddenForLens = false

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        neu2RecessedPill.callback = this
        addView(
            tabRow,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean {
        return super.verifyDrawable(who) || who === neu2RecessedPill
    }

    override fun onDetachedFromWindow() {
        leftSpring.cancel()
        rightSpring.cancel()
        alphaSpring.cancel()
        super.onDetachedFromWindow()
    }

    fun setActiveTab(index: Int, animate: Boolean) {
        if (index !in 0 until tabRow.childCount) return
        val prev = activeIndex
        activeIndex = index
        val target = tabRow.getChildAt(index) ?: return
        if (target.width <= 0) {
            placed = false
            requestLayout()
            return
        }
        val pad = 2f * density
        val toLeft = target.left.toFloat() + pad
        val toRight = target.right.toFloat() - pad

        if (!placed || !animate) {
            leftSpring.cancel()
            rightSpring.cancel()
            leftHolder.value = toLeft
            rightHolder.value = toRight
            placed = true
            invalidate()
            return
        }

        val movingRight = index >= prev
        // Asymmetric jelly physics: leading edge leaps ahead while trailing edge follows with surface tension
        leftSpring.spring = SpringForce(toLeft)
            .setStiffness(if (movingRight) 360f else 840f)
            .setDampingRatio(if (movingRight) 0.72f else 0.62f)
        rightSpring.spring = SpringForce(toRight)
            .setStiffness(if (movingRight) 840f else 360f)
            .setDampingRatio(if (movingRight) 0.62f else 0.72f)
        leftSpring.start()
        rightSpring.start()
    }

    /**
     * Smoothly fades the resting pill out while [NavLens] is lifted/magnifying above the bar,
     * preventing double-pill artifacts, then restores it when the droplet settles.
     */
    fun setHiddenForLens(hidden: Boolean) {
        if (pillHiddenForLens == hidden) return
        pillHiddenForLens = hidden
        alphaSpring.animateToFinalPosition(if (hidden) 0f else 1f)
    }

    fun snapToTab(index: Int) {
        activeIndex = index
        val target = tabRow.getChildAt(index) ?: return
        if (target.width > 0) {
            val pad = 2f * density
            leftSpring.cancel()
            rightSpring.cancel()
            leftHolder.value = target.left.toFloat() + pad
            rightHolder.value = target.right.toFloat() - pad
            placed = true
            invalidate()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!placed && activeIndex in 0 until tabRow.childCount) {
            val target = tabRow.getChildAt(activeIndex)
            if (target != null && target.width > 0) {
                val pad = 2f * density
                leftHolder.value = target.left.toFloat() + pad
                rightHolder.value = target.right.toFloat() - pad
                placed = true
                invalidate()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val alphaFactor = alphaHolder.value.coerceIn(0f, 1f)
        if (!placed || rightHolder.value <= leftHolder.value || alphaFactor <= 0.01f) return

        val liveCaps = AdaptiveUiEngine.capabilities(context)
        if (liveCaps.tier != cachedBlurTier) {
            cachedBlurTier = liveCaps.tier
            ledGlowPaint.maskFilter = if (liveCaps.enableLuminousGlowBlur) {
                BlurMaskFilter(5.5f * density, BlurMaskFilter.Blur.NORMAL)
            } else null
            lightInnerDarkPaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(5.0f * density, BlurMaskFilter.Blur.NORMAL)
            } else null
            lightInnerBrightPaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(4.5f * density, BlurMaskFilter.Blur.NORMAL)
            } else null
        }

        val vPad = 1.5f * density
        val minX = paddingLeft.toFloat()
        val maxX = (width - paddingRight).toFloat().coerceAtLeast(minX)
        val clampedLeft = (leftHolder.value + paddingLeft).coerceIn(minX, maxX)
        val clampedRight = (rightHolder.value + paddingLeft).coerceIn(clampedLeft, maxX)
        pillRect.set(
            clampedLeft,
            paddingTop + vPad,
            clampedRight,
            height - paddingBottom - vPad
        )
        val radius = pillRect.height() / 2f

        val style = ThemeManager.getUiStyle(context)
        if (style != cachedStyle || cachedShader == null) {
            cachedStyle = style
            cachedShader = when (style) {
                ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> LinearGradient(
                    0f, 0f, 1f, 1f,
                    CeramicLight.INSET_TOP, CeramicLight.INSET_BOTTOM,
                    Shader.TileMode.CLAMP
                )
                ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> LinearGradient(
                    0f, 0f, 1f, 1f,
                    Neumorph2Tokens.INSET_TOP, Neumorph2Tokens.INSET_BOTTOM,
                    Shader.TileMode.CLAMP
                )
                ThemeManager.UiStyle.NEUMORPHISM_DARK -> LinearGradient(
                    0f, 0f, 1f, 1f,
                    ObsidianDark.INSET_TOP, ObsidianDark.INSET_BOTTOM,
                    Shader.TileMode.CLAMP
                )
                ThemeManager.UiStyle.LIQUID_GLASS,
                ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> LinearGradient(
                    0f, 0f, 0f, 1f,
                    0x2CFFFFFF, 0x12FFFFFF,
                    Shader.TileMode.CLAMP
                )
            }
            if (style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
                cachedNeonRimShader = LinearGradient(
                    0f, 0f, 1f, 1f,
                    Neumorph2Tokens.NEON_GRADIENT_COLORS,
                    Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
                    Shader.TileMode.CLAMP
                )
                neu2RimPaint.shader = cachedNeonRimShader
            }
            fillPaint.shader = cachedShader
        }
        cachedShader?.let { shader ->
            shaderMatrix.setRectToRect(unitRect, pillRect, Matrix.ScaleToFit.FILL)
            shader.setLocalMatrix(shaderMatrix)
        }
        if (style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
            cachedNeonRimShader?.let { rimShader ->
                shaderMatrix.setRectToRect(unitRect, pillRect, Matrix.ScaleToFit.FILL)
                rimShader.setLocalMatrix(shaderMatrix)
            }
        }

        when (style) {
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> {
                fillPaint.alpha = (250 * alphaFactor).toInt()
                rimPaint.color = 0xE6FFFFFF.toInt()
                rimPaint.alpha = (230 * alphaFactor).toInt()
            }
            ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> {
                fillPaint.alpha = (250 * alphaFactor).toInt()
                neu2RimPaint.alpha = (235 * alphaFactor).toInt()
            }
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> {
                fillPaint.alpha = (245 * alphaFactor).toInt()
                rimPaint.color = 0x5260A5FA
                rimPaint.alpha = (220 * alphaFactor).toInt()
            }
            ThemeManager.UiStyle.LIQUID_GLASS,
            ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> {
                fillPaint.alpha = (255 * alphaFactor).toInt()
                rimPaint.color = if (style == ThemeManager.UiStyle.LIQUID_GLASS_BLACK) 0x56FFFFFF else 0x44FFFFFF
                rimPaint.alpha = (255 * alphaFactor).toInt()
            }
        }

        if (style == ThemeManager.UiStyle.NEUMORPHISM_LIGHT) {
            if (liveCaps.enableConcaveInnerBlur) {
                // True Porsche/Braun carved-in concave ceramic nav capsule with clipped inner dual-shadow
                pillClipPath.reset()
                pillClipPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(pillClipPath)
                canvas.drawRoundRect(pillRect, radius, radius, fillPaint)

                val depth = 2.8f * density
                lightInnerDarkPaint.alpha = (210 * alphaFactor).toInt()
                innerShadowRect.set(
                    pillRect.left - depth,
                    pillRect.top - depth,
                    pillRect.right + depth * 1.5f,
                    pillRect.bottom + depth * 1.5f
                )
                canvas.drawRoundRect(innerShadowRect, radius, radius, lightInnerDarkPaint)

                lightInnerBrightPaint.alpha = (235 * alphaFactor).toInt()
                innerShadowRect.set(
                    pillRect.left - depth * 1.5f,
                    pillRect.top - depth * 1.5f,
                    pillRect.right + depth,
                    pillRect.bottom + depth
                )
                canvas.drawRoundRect(innerShadowRect, radius, radius, lightInnerBrightPaint)
                canvas.restore()
            } else {
                canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
            }

            canvas.drawRoundRect(pillRect, radius, radius, rimPaint)
        } else if (style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
            val isAnimating = leftSpring.isRunning || rightSpring.isRunning
            if (isAnimating) {
                // Zero-allocation smooth concave gradient while jelly spring is gliding at 60fps
                canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
            } else {
                // Settled resting state: full soft-blurred concave capsule (re-bound only when geometry changes)
                val l = pillRect.left.toInt()
                val t = pillRect.top.toInt()
                val r = pillRect.right.toInt()
                val b = pillRect.bottom.toInt()
                val cur = neu2RecessedPill.bounds
                if (cur.left != l || cur.top != t || cur.right != r || cur.bottom != b) {
                    neu2RecessedPill.setBounds(l, t, r, b)
                }
                neu2RecessedPill.alpha = (255 * alphaFactor).toInt().coerceIn(0, 255)
                neu2RecessedPill.draw(canvas)
            }
            canvas.drawRoundRect(pillRect, radius, radius, neu2RimPaint)
        } else {
            canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
            canvas.drawRoundRect(pillRect, radius, radius, rimPaint)
        }

        // Precision luminous LED micro-glow beneath active nav icon in Dark Neumorphism modes
        if (style == ThemeManager.UiStyle.NEUMORPHISM_DARK || style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
            val barHalfW = minOf(14f * density, pillRect.width() * 0.24f)
            val barH = 2.4f * density
            val cx = pillRect.centerX()
            val bottomY = pillRect.bottom - 3.2f * density
            ledRect.set(cx - barHalfW, bottomY - barH, cx + barHalfW, bottomY)
            if (style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
                ledGlowPaint.color = Neumorph2Tokens.CYAN_GLOW
                ledCorePaint.color = Neumorph2Tokens.CYAN_BRIGHT
            } else {
                ledGlowPaint.color = 0xAA60A5FA.toInt()
                ledCorePaint.color = 0xFF93C5FD.toInt()
            }
            ledGlowPaint.alpha = (195 * alphaFactor).toInt()
            ledCorePaint.alpha = (240 * alphaFactor).toInt()
            canvas.drawRoundRect(ledRect, barH, barH, ledGlowPaint)
            canvas.drawRoundRect(ledRect, barH, barH, ledCorePaint)
        }
    }
}
