package com.edusync.core.designsystem

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens

/**
 * Tactile 7-Day (Mon–Sun) Streak Visualizer built for iOS 26 Liquid Glass & Neumorphism 2.0.
 * Renders recessed ceramic/obsidian wells for upcoming days and luminous gradient orbs with
 * crisp vector checkmarks for completed streak days — replacing 190+ lines of repetitive XML.
 */
class StreakPulseBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val days = arrayOf("M", "T", "W", "T", "F", "S", "S")
    private var activeCount = 5
    private var revealProgress = 1f

    private val activeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val idleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val idleRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val activeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Color.argb(115, 255, 255, 255)
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            11f,
            resources.displayMetrics
        )
        isFakeBoldText = true
    }
    private val checkPath = Path()
    private val shaderMatrix = Matrix()
    private var cachedFlameColor = 0
    private var cachedGoldColor = 0
    private var cachedFlameShader: LinearGradient? = null
    private val neu2OrbShader: LinearGradient by lazy {
        LinearGradient(
            -1f, -1f, 1f, 1f,
            Neumorph2Tokens.NEON_GRADIENT_COLORS,
            Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
            Shader.TileMode.CLAMP
        )
    }
    private var anim: ValueAnimator? = null

    fun setActiveDays(count: Int, animate: Boolean = true) {
        val clamped = count.coerceIn(0, 7)
        activeCount = clamped
        anim?.cancel()
        if (animate) {
            anim = ValueAnimator.ofFloat(0.2f, 1f).apply {
                duration = 520L
                interpolator = OvershootInterpolator(1.1f)
                addUpdateListener {
                    revealProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            revealProgress = 1f
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (60f * density).toInt()
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val isDark = ThemeManager.isDarkMode(context)
        val isLightNeu = ThemeManager.isLightNeumorphism(context)
        val isDarkNeu = ThemeManager.isDarkNeumorphism(context)
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)

        val flameColor = ContextCompat.getColor(context, R.color.streak_flame)
        val goldColor = ContextCompat.getColor(context, R.color.xp_gold)
        val onSurface = ContextCompat.getColor(context, R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)

        idleFillPaint.color = when {
            isNeu2 -> Neumorph2Tokens.INSET_TOP
            isLightNeu -> 0xFFDDE2EA.toInt()
            isDarkNeu -> 0xFF14171F.toInt()
            isDark -> Color.argb(36, 255, 255, 255)
            else -> Color.argb(24, 15, 23, 42)
        }
        idleRimPaint.color = when {
            isNeu2 -> Neumorph2Tokens.INSET_BEVEL_BOTTOM
            isLightNeu -> Color.argb(180, 255, 255, 255)
            isDarkNeu -> Color.argb(38, 255, 255, 255)
            isDark -> Color.argb(44, 255, 255, 255)
            else -> Color.argb(36, 15, 23, 42)
        }
        activeGlowPaint.color = if (isNeu2) {
            Color.argb(66, Color.red(Neumorph2Tokens.NEON_VIOLET), Color.green(Neumorph2Tokens.NEON_VIOLET), Color.blue(Neumorph2Tokens.NEON_VIOLET))
        } else {
            Color.argb(if (isDark) 42 else 30, Color.red(flameColor), Color.green(flameColor), Color.blue(flameColor))
        }

        val slotW = width / 7f
        val orbR = (15.5f * density).coerceAtMost(slotW * 0.38f)
        val cy = orbR + 6f * density
        val labelY = cy + orbR + 17f * density

        for (i in 0 until 7) {
            val cx = slotW * i + slotW / 2f
            val isActive = i < activeCount

            if (isActive) {
                val scale = (0.72f + 0.28f * revealProgress).coerceIn(0.72f, 1.06f)
                val r = orbR * scale

                // Soft ambient halo
                canvas.drawCircle(cx, cy, r + 3.5f * density, activeGlowPaint)

                // Sculpted gradient sphere (Neon Orchid-Violet-Azure in Neumorphism 2.0 Dark)
                val orbShader = if (isNeu2) {
                    neu2OrbShader
                } else {
                    if (cachedFlameShader == null || cachedFlameColor != flameColor || cachedGoldColor != goldColor) {
                        cachedFlameColor = flameColor
                        cachedGoldColor = goldColor
                        cachedFlameShader = LinearGradient(
                            -1f, -1f, 1f, 1f,
                            intArrayOf(flameColor, goldColor),
                            null,
                            Shader.TileMode.CLAMP
                        )
                    }
                    cachedFlameShader!!
                }
                shaderMatrix.setScale(r, r)
                shaderMatrix.postTranslate(cx, cy)
                orbShader.setLocalMatrix(shaderMatrix)
                activeFillPaint.shader = orbShader
                canvas.drawCircle(cx, cy, r, activeFillPaint)

                // Crisp specular top highlight arc (uses dedicated paint so idleRimPaint is never corrupted)
                canvas.drawCircle(cx, cy, r - 0.6f * density, activeRimPaint)

                // Crisp vector checkmark
                checkPath.reset()
                checkPath.moveTo(cx - r * 0.34f, cy + r * 0.02f)
                checkPath.lineTo(cx - r * 0.06f, cy + r * 0.28f)
                checkPath.lineTo(cx + r * 0.36f, cy - r * 0.24f)
                canvas.drawPath(checkPath, checkPaint)

                labelPaint.color = onSurface
                labelPaint.alpha = 240
            } else {
                canvas.drawCircle(cx, cy, orbR, idleFillPaint)
                canvas.drawCircle(cx, cy, orbR - 0.6f * density, idleRimPaint)
                labelPaint.color = secondary
                labelPaint.alpha = 180
            }

            canvas.drawText(days[i], cx, labelY, labelPaint)
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }
}
