package com.edusync.feature.stage2.boss

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.PerformanceTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Kotlin + Canvas RPG Boss Monster Arena.
 *
 * Zero external 3D/Lottie dependencies and zero BlurMaskFilter allocations so it stays
 * locked at 60fps even on 2GB RAM Android 10-11 devices.
 *
 * Supports 4 procedural boss archetypes (GOLEM, DRAGON, SHADOW, SLIME) and reactive states:
 * - IDLE: breathing float, glowing blinking eyes, hovering shadow, orbiting energy shards
 * - HIT: recoil knockback, white/crimson flash, sweeping slash arc, sparks & floating damage popup
 * - COUNTER_ATTACK: aggressive lunge + amber/crimson shock ring
 * - DEFEATED: shatter dissolve burst + victorious golden aura
 */
class BossMonsterArenaView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Archetype { GOLEM, DRAGON, SHADOW, SLIME }
    enum class State { IDLE, HIT, COUNTER_ATTACK, DEFEATED }

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var size: Float,
        var alpha: Float,
        var color: Int,
        var life: Float,
        var maxLife: Float
    )

    private data class FloatingPopup(
        var text: String,
        var subText: String?,
        var x: Float,
        var y: Float,
        var vy: Float,
        var color: Int,
        var life: Float,
        var maxLife: Float,
        var scale: Float
    )

    private var archetype: Archetype = Archetype.GOLEM
    private var bossName: String = "Syntax Golem"
    private var hpFraction: Float = 1f
    private var state: State = State.IDLE
    private var stateStartMs: Long = 0L
    private var lastFrameMs: Long = 0L
    private var elapsedSec: Float = 0f
    private var isRunning: Boolean = false
    private var flashStrength: Float = 0f
    private var slashProgress: Float = 1f
    private var shockProgress: Float = 1f
    private var dissolveAlpha: Float = 1f
    private var shakeX: Float = 0f
    private var shakeY: Float = 0f
    private var defeatedTriggered: Boolean = false

    private val particles = ArrayList<Particle>(32)
    private val popups = ArrayList<FloatingPopup>(4)
    private val density = resources.displayMetrics.density

    // Reusable drawing primitives (no allocations in onDraw)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val rectF = RectF()
    private var cachedHeight = 0
    private var bgShader: LinearGradient? = null

    private val isLowRam by lazy {
        AdaptiveUiEngine.capabilities(context).tier == PerformanceTier.LITE
    }

    // Archetype palettes
    private var bodyDark = Color.parseColor("#1E293B")
    private var bodyLight = Color.parseColor("#475569")
    private var glowColor = Color.parseColor("#F59E0B")
    private var eyeColor = Color.parseColor("#FEF08A")

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isRunning || !isAttachedToWindow || visibility != VISIBLE) return
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastFrameMs).coerceIn(1L, 48L)) / 1000f
            lastFrameMs = now
            stepSimulation(dt, now)
            invalidate()
            postOnAnimation(this)
        }
    }

    fun setBoss(name: String, hpFraction: Float, defeated: Boolean) {
        this.bossName = name
        this.hpFraction = hpFraction.coerceIn(0f, 1f)
        val hash = abs(name.trim().lowercase().hashCode())
        archetype = when (hash % 4) {
            0 -> Archetype.GOLEM
            1 -> Archetype.DRAGON
            2 -> Archetype.SHADOW
            else -> Archetype.SLIME
        }
        applyPalette(archetype)
        if (defeated) {
            if (!defeatedTriggered) {
                state = State.DEFEATED
                dissolveAlpha = 0.22f
                defeatedTriggered = true
            }
        } else {
            defeatedTriggered = false
            dissolveAlpha = 1f
            if (state == State.DEFEATED) {
                state = State.IDLE
            }
        }
        invalidate()
    }

    fun updateHpFraction(fraction: Float, defeated: Boolean) {
        this.hpFraction = fraction.coerceIn(0f, 1f)
        if (defeated && !defeatedTriggered) {
            playDefeated()
        } else if (!defeated && defeatedTriggered) {
            defeatedTriggered = false
            dissolveAlpha = 1f
            state = State.IDLE
        }
        invalidate()
    }

    fun playHit(damageLabel: String, isCrit: Boolean = false, combo: Int = 1) {
        val now = SystemClock.uptimeMillis()
        state = State.HIT
        stateStartMs = now
        flashStrength = 1f
        slashProgress = 0f

        val cx = width * 0.5f
        val cy = height * 0.48f
        val sparkColor = if (isCrit) Color.parseColor("#FDE047") else Color.parseColor("#FB7185")
        spawnBurst(cx, cy, sparkColor, count = if (isLowRam) 10 else if (isCrit) 22 else 15, speedScale = if (isCrit) 1.35f else 1f)

        val sub = when {
            combo >= 3 -> "COMBO x$combo!"
            isCrit -> "CRITICAL!"
            else -> null
        }
        popups.add(
            FloatingPopup(
                text = damageLabel,
                subText = sub,
                x = cx + (Random.nextFloat() - 0.5f) * 32f * density,
                y = cy - 28f * density,
                vy = -46f * density,
                color = if (isCrit) Color.parseColor("#FDE047") else Color.parseColor("#F87171"),
                life = 0f,
                maxLife = if (isCrit) 1.15f else 0.95f,
                scale = if (isCrit) 1.24f else 1.0f
            )
        )
        ensureAnimating()
    }

    fun playCounterAttack(label: String = "BLOCKED!") {
        val now = SystemClock.uptimeMillis()
        state = State.COUNTER_ATTACK
        stateStartMs = now
        shockProgress = 0f

        val cx = width * 0.5f
        val cy = height * 0.52f
        spawnBurst(cx, cy, Color.parseColor("#F59E0B"), count = if (isLowRam) 8 else 14, speedScale = 0.9f)
        popups.add(
            FloatingPopup(
                text = label,
                subText = null,
                x = cx,
                y = cy - 34f * density,
                vy = -34f * density,
                color = Color.parseColor("#FBBF24"),
                life = 0f,
                maxLife = 0.9f,
                scale = 1.0f
            )
        )
        ensureAnimating()
    }

    fun playDefeated() {
        val now = SystemClock.uptimeMillis()
        state = State.DEFEATED
        stateStartMs = now
        defeatedTriggered = true
        flashStrength = 1f
        slashProgress = 0f

        val cx = width * 0.5f
        val cy = height * 0.48f
        spawnBurst(cx, cy, glowColor, count = if (isLowRam) 14 else 28, speedScale = 1.5f)
        spawnBurst(cx, cy, Color.parseColor("#22C55E"), count = if (isLowRam) 10 else 18, speedScale = 1.15f)
        popups.add(
            FloatingPopup(
                text = "DEFEATED!",
                subText = "VICTORY",
                x = cx,
                y = cy - 16f * density,
                vy = -26f * density,
                color = Color.parseColor("#4ADE80"),
                life = 0f,
                maxLife = 1.6f,
                scale = 1.3f
            )
        )
        ensureAnimating()
    }

    private fun applyPalette(type: Archetype) {
        when (type) {
            Archetype.GOLEM -> {
                bodyDark = Color.parseColor("#334155")
                bodyLight = Color.parseColor("#64748B")
                glowColor = Color.parseColor("#38BDF8")
                eyeColor = Color.parseColor("#7DD3FC")
            }
            Archetype.DRAGON -> {
                bodyDark = Color.parseColor("#7F1D1D")
                bodyLight = Color.parseColor("#DC2626")
                glowColor = Color.parseColor("#F59E0B")
                eyeColor = Color.parseColor("#FEF08A")
            }
            Archetype.SHADOW -> {
                bodyDark = Color.parseColor("#312E81")
                bodyLight = Color.parseColor("#6366F1")
                glowColor = Color.parseColor("#A855F7")
                eyeColor = Color.parseColor("#E879F9")
            }
            Archetype.SLIME -> {
                bodyDark = Color.parseColor("#065F46")
                bodyLight = Color.parseColor("#10B981")
                glowColor = Color.parseColor("#34D399")
                eyeColor = Color.parseColor("#ECFDF5")
            }
        }
    }

    private fun spawnBurst(cx: Float, cy: Float, color: Int, count: Int, speedScale: Float) {
        if (width <= 0 || height <= 0) return
        repeat(count) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val speed = (55f + Random.nextFloat() * 145f) * density * speedScale
            particles.add(
                Particle(
                    x = cx + (Random.nextFloat() - 0.5f) * 18f * density,
                    y = cy + (Random.nextFloat() - 0.5f) * 18f * density,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 30f * density,
                    size = (2.5f + Random.nextFloat() * 4.2f) * density,
                    alpha = 1f,
                    color = color,
                    life = 0f,
                    maxLife = 0.45f + Random.nextFloat() * 0.4f
                )
            )
        }
    }

    private fun stepSimulation(dt: Float, now: Long) {
        elapsedSec += dt
        val stateAge = (now - stateStartMs) / 1000f

        flashStrength = (flashStrength - dt * 3.8f).coerceAtLeast(0f)
        if (slashProgress < 1f) slashProgress = (slashProgress + dt * 3.4f).coerceAtMost(1f)
        if (shockProgress < 1f) shockProgress = (shockProgress + dt * 2.4f).coerceAtMost(1f)

        when (state) {
            State.HIT -> {
                val decay = (1f - stateAge / 0.42f).coerceAtLeast(0f)
                shakeX = sin(stateAge * 68f) * 9f * density * decay
                shakeY = cos(stateAge * 52f) * 3f * density * decay
                if (stateAge >= 0.42f) {
                    state = if (defeatedTriggered) State.DEFEATED else State.IDLE
                    shakeX = 0f
                    shakeY = 0f
                }
            }
            State.COUNTER_ATTACK -> {
                val pulse = sin((stateAge / 0.48f).coerceIn(0f, 1f) * PI.toFloat())
                shakeX = 0f
                shakeY = pulse * 10f * density
                if (stateAge >= 0.48f) {
                    state = State.IDLE
                    shakeY = 0f
                }
            }
            State.DEFEATED -> {
                shakeX = 0f
                shakeY = 0f
                dissolveAlpha = (dissolveAlpha - dt * 1.4f).coerceAtLeast(0.22f)
            }
            State.IDLE -> {
                shakeX = 0f
                shakeY = 0f
            }
        }

        // Update particles
        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.life += dt
            if (p.life >= p.maxLife) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vy += 180f * density * dt
                p.alpha = (1f - p.life / p.maxLife).coerceIn(0f, 1f)
            }
            i--
        }

        // Update floating damage popups
        var j = popups.size - 1
        while (j >= 0) {
            val pop = popups[j]
            pop.life += dt
            if (pop.life >= pop.maxLife) {
                popups.removeAt(j)
            } else {
                pop.y += pop.vy * dt
                pop.vy *= 0.94f
            }
            j--
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Subtle arena backdrop gradient
        if (cachedHeight != height || bgShader == null) {
            cachedHeight = height
            bgShader = LinearGradient(
                0f, 0f, 0f, h,
                Color.parseColor("#200F172A"),
                Color.parseColor("#55020617"),
                Shader.TileMode.CLAMP
            )
        }
        rectF.set(0f, 0f, w, h)
        bodyPaint.shader = bgShader
        canvas.drawRoundRect(rectF, 14f * density, 14f * density, bodyPaint)
        bodyPaint.shader = null

        val cx = w * 0.5f
        val baseY = h * 0.80f
        val bob = if (defeatedTriggered) 0f else sin(elapsedSec * 3.1f) * 5.5f * density
        val bossScale = if (state == State.COUNTER_ATTACK) 1.07f else if (state == State.HIT) 0.94f else 1f
        val monsterY = h * 0.49f + bob + shakeY
        val monsterX = cx + shakeX

        // Ambient radial floor glow
        val auraColor = if (defeatedTriggered) Color.parseColor("#22C55E") else glowColor
        shadowPaint.color = ColorUtils.setAlphaComponent(auraColor, if (isLowRam) 38 else 54)
        rectF.set(cx - 58f * density, baseY - 12f * density, cx + 58f * density, baseY + 12f * density)
        canvas.drawOval(rectF, shadowPaint)

        // Orbiting rune ring behind monster
        val ringAlpha = if (defeatedTriggered) 65 else 95
        strokePaint.color = ColorUtils.setAlphaComponent(auraColor, ringAlpha)
        strokePaint.strokeWidth = 1.6f * density
        val orbitR = 46f * density
        rectF.set(cx - orbitR, h * 0.50f - orbitR * 0.36f, cx + orbitR, h * 0.50f + orbitR * 0.36f)
        canvas.drawOval(rectF, strokePaint)

        if (!isLowRam && !defeatedTriggered) {
            accentPaint.color = ColorUtils.setAlphaComponent(auraColor, 180)
            for (k in 0..2) {
                val a = elapsedSec * 1.6f + k * (2f * PI.toFloat() / 3f)
                val sx = cx + cos(a) * orbitR
                val sy = h * 0.50f + sin(a) * orbitR * 0.36f
                canvas.drawCircle(sx, sy, 3.2f * density, accentPaint)
            }
        }

        // Counter-attack shockwave ring
        if (shockProgress < 1f) {
            val sr = (18f + shockProgress * 78f) * density
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#F59E0B"), ((1f - shockProgress) * 210).toInt())
            strokePaint.strokeWidth = (4f * (1f - shockProgress) + 1f) * density
            canvas.drawCircle(cx, h * 0.50f, sr, strokePaint)
        }

        // Draw procedural boss monster
        canvas.save()
        canvas.translate(monsterX, monsterY)
        canvas.scale(bossScale, bossScale)
        if (state == State.HIT) {
            canvas.rotate(-7f * (1f - slashProgress * 0.5f))
        }
        val bodyAlpha = (dissolveAlpha * 255f).toInt().coerceIn(0, 255)
        val fillDark = blendHit(bodyDark, flashStrength)
        val fillLight = blendHit(bodyLight, flashStrength)
        drawMonster(canvas, fillDark, fillLight, bodyAlpha)
        canvas.restore()

        // Sweeping sword slash arc on HIT
        if (slashProgress < 1f) {
            val alpha = ((1f - slashProgress) * 240).toInt().coerceIn(0, 255)
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FFFFFF"), alpha)
            strokePaint.strokeWidth = (6f * (1f - slashProgress) + 1.5f) * density
            strokePaint.strokeCap = Paint.Cap.ROUND
            val r = 46f * density
            rectF.set(cx - r, h * 0.46f - r, cx + r, h * 0.46f + r)
            val sweep = 115f * slashProgress
            canvas.drawArc(rectF, -145f + sweep * 0.35f, sweep, false, strokePaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }

        // Particles
        for (p in particles) {
            accentPaint.color = ColorUtils.setAlphaComponent(p.color, (p.alpha * 255).toInt())
            canvas.drawCircle(p.x, p.y, p.size, accentPaint)
        }

        // Low-HP enraged badge or Defeated pill inside arena top-left
        val statusLabel = when {
            defeatedTriggered -> "DEFEATED"
            hpFraction <= 0.35f -> "ENRAGED"
            else -> archetype.name
        }
        val statusColor = when {
            defeatedTriggered -> Color.parseColor("#4ADE80")
            hpFraction <= 0.35f -> Color.parseColor("#F87171")
            else -> glowColor
        }
        textPaint.textSize = 9.5f * density
        textPaint.color = ColorUtils.setAlphaComponent(statusColor, 220)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(statusLabel, 12f * density, 18f * density, textPaint)
        textPaint.textAlign = Paint.Align.CENTER

        // Floating damage popups
        for (pop in popups) {
            val a = (1f - pop.life / pop.maxLife).coerceIn(0f, 1f)
            val alphaInt = (a * 255).toInt()
            textPaint.textSize = 18f * density * pop.scale
            textPaint.color = ColorUtils.setAlphaComponent(Color.BLACK, (alphaInt * 0.7f).toInt())
            canvas.drawText(pop.text, pop.x + 1.5f * density, pop.y + 1.5f * density, textPaint)
            textPaint.color = ColorUtils.setAlphaComponent(pop.color, alphaInt)
            canvas.drawText(pop.text, pop.x, pop.y, textPaint)

            if (!pop.subText.isNullOrEmpty()) {
                subTextPaint.textSize = 10f * density
                subTextPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FEF08A"), alphaInt)
                canvas.drawText(pop.subText!!, pop.x, pop.y - 17f * density, subTextPaint)
            }
        }
    }

    private fun drawMonster(canvas: Canvas, fillDark: Int, fillLight: Int, alpha: Int) {
        val u = density
        val blink = !defeatedTriggered && ((elapsedSec % 3.8f) > 3.68f)
        val eyeH = if (blink) 1.5f * u else if (hpFraction <= 0.35f) 4.2f * u else 5f * u

        bodyPaint.color = ColorUtils.setAlphaComponent(fillDark, alpha)
        accentPaint.color = ColorUtils.setAlphaComponent(fillLight, alpha)
        strokePaint.color = ColorUtils.setAlphaComponent(glowColor, (alpha * 0.85f).toInt())
        strokePaint.strokeWidth = 2f * u
        eyePaint.color = ColorUtils.setAlphaComponent(
            if (defeatedTriggered) Color.parseColor("#94A3B8") else eyeColor,
            alpha
        )

        when (archetype) {
            Archetype.GOLEM -> {
                // Heavy shoulder plates
                rectF.set(-40f * u, -16f * u, -16f * u, 16f * u)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, bodyPaint)
                rectF.set(16f * u, -16f * u, 40f * u, 16f * u)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, bodyPaint)
                // Core torso
                rectF.set(-28f * u, -30f * u, 28f * u, 30f * u)
                canvas.drawRoundRect(rectF, 12f * u, 12f * u, accentPaint)
                canvas.drawRoundRect(rectF, 12f * u, 12f * u, strokePaint)
                // Glowing chest core
                accentPaint.color = ColorUtils.setAlphaComponent(glowColor, (alpha * 0.9f).toInt())
                canvas.drawCircle(0f, 10f * u, 8f * u, accentPaint)
                // Eyes
                canvas.drawRoundRect(RectF(-15f * u, -14f * u, -5f * u, -14f * u + eyeH), 3f * u, 3f * u, eyePaint)
                canvas.drawRoundRect(RectF(5f * u, -14f * u, 15f * u, -14f * u + eyeH), 3f * u, 3f * u, eyePaint)
            }
            Archetype.DRAGON -> {
                // Wings
                path.reset()
                path.moveTo(-14f * u, -6f * u)
                path.lineTo(-48f * u, -26f * u)
                path.lineTo(-40f * u, 6f * u)
                path.close()
                canvas.drawPath(path, bodyPaint)
                path.reset()
                path.moveTo(14f * u, -6f * u)
                path.lineTo(48f * u, -26f * u)
                path.lineTo(40f * u, 6f * u)
                path.close()
                canvas.drawPath(path, bodyPaint)
                // Horns
                path.reset()
                path.moveTo(-16f * u, -24f * u)
                path.lineTo(-26f * u, -42f * u)
                path.lineTo(-6f * u, -28f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(16f * u, -24f * u)
                path.lineTo(26f * u, -42f * u)
                path.lineTo(6f * u, -28f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                // Head/body
                rectF.set(-25f * u, -28f * u, 25f * u, 26f * u)
                canvas.drawRoundRect(rectF, 18f * u, 18f * u, accentPaint)
                canvas.drawRoundRect(rectF, 18f * u, 18f * u, strokePaint)
                // Fierce eyes
                canvas.drawOval(RectF(-15f * u, -12f * u, -4f * u, -12f * u + eyeH), eyePaint)
                canvas.drawOval(RectF(4f * u, -12f * u, 15f * u, -12f * u + eyeH), eyePaint)
            }
            Archetype.SHADOW -> {
                // Cloaked wraith silhouette
                path.reset()
                path.moveTo(0f, -38f * u)
                path.quadTo(32f * u, -20f * u, 30f * u, 28f * u)
                path.lineTo(14f * u, 20f * u)
                path.lineTo(0f * u, 32f * u)
                path.lineTo(-14f * u, 20f * u)
                path.lineTo(-30f * u, 28f * u)
                path.quadTo(-32f * u, -20f * u, 0f, -38f * u)
                path.close()
                canvas.drawPath(path, bodyPaint)
                canvas.drawPath(path, strokePaint)
                // Inner hood glow
                canvas.drawCircle(0f, -8f * u, 16f * u, accentPaint)
                // Narrow spectral eyes
                canvas.drawOval(RectF(-13f * u, -12f * u, -4f * u, -12f * u + eyeH), eyePaint)
                canvas.drawOval(RectF(4f * u, -12f * u, 13f * u, -12f * u + eyeH), eyePaint)
            }
            Archetype.SLIME -> {
                // Bouncy gelatinous blob
                val squash = if (defeatedTriggered) 0.5f else 1f + sin(elapsedSec * 4.4f) * 0.05f
                canvas.scale(1f / squash, squash)
                path.reset()
                path.moveTo(-34f * u, 22f * u)
                path.cubicTo(-36f * u, -18f * u, -14f * u, -34f * u, 0f, -34f * u)
                path.cubicTo(14f * u, -34f * u, 36f * u, -18f * u, 34f * u, 22f * u)
                path.quadTo(0f, 32f * u, -34f * u, 22f * u)
                path.close()
                canvas.drawPath(path, accentPaint)
                canvas.drawPath(path, strokePaint)
                // Specular highlight bubble
                eyePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 0.35f).toInt())
                canvas.drawOval(RectF(-18f * u, -22f * u, -4f * u, -12f * u), eyePaint)
                // Eyes
                eyePaint.color = ColorUtils.setAlphaComponent(eyeColor, alpha)
                canvas.drawCircle(-11f * u, 0f, eyeH * 0.85f, eyePaint)
                canvas.drawCircle(11f * u, 0f, eyeH * 0.85f, eyePaint)
            }
        }
    }

    private fun blendHit(baseColor: Int, strength: Float): Int {
        if (strength <= 0.01f) return baseColor
        return ColorUtils.blendARGB(baseColor, Color.parseColor("#FFFFFF"), strength * 0.72f)
    }

    private fun ensureAnimating() {
        if (!isAttachedToWindow || visibility != VISIBLE) return
        if (!isRunning) {
            isRunning = true
            lastFrameMs = SystemClock.uptimeMillis()
            postOnAnimation(tickRunnable)
        }
    }

    private fun stopAnimating() {
        isRunning = false
        removeCallbacks(tickRunnable)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            ensureAnimating()
        } else {
            stopAnimating()
        }
    }
}
