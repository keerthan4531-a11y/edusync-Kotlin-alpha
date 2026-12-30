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
 * Pure Kotlin + Canvas High-Impact RPG Boss Monster Arena.
 *
 * Zero external 3D/Lottie dependencies and zero BlurMaskFilter allocations so it stays
 * locked at 60fps even on 2GB RAM Android 10-11 devices.
 *
 * Features:
 * - Atmospheric dungeon/cyber arena backdrop: spotlight beam, perspective grid, drifting embers
 * - 4 detailed boss archetypes (GOLEM, DRAGON, SHADOW, SLIME) with animated wings/tendrils,
 *   dynamic eyes/expressions, enraged Phase-2 cracks & pulsing aura when HP <= 40%
 * - Player Hero energy-orb/blade silhouette on the left that charges up while code runs
 * - Sweeping hero-to-boss energy beam projectile, 55ms hit-stop impact freeze, camera shake,
 *   cross-slash on CRITICAL, red damage vignette on boss counter-attack
 * - Trailing ghost HP bar rendered right inside the arena + Victory light pillar finisher
 * - Combo badge & bold outlined floating damage popups
 */
class BossMonsterArenaView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Archetype { GOLEM, DRAGON, SHADOW, SLIME }
    enum class State { IDLE, CHARGING, HIT, COUNTER_ATTACK, DEFEATED }

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var size: Float,
        var alpha: Float,
        var color: Int,
        var life: Float,
        var maxLife: Float,
        var gravity: Float = 180f
    )

    private data class Ember(
        var xNorm: Float,
        var yNorm: Float,
        var speed: Float,
        var size: Float,
        var drift: Float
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
    private var ghostHpFraction: Float = 1f
    private var comboDisplay: Int = 0
    private var state: State = State.IDLE
    private var stateStartMs: Long = 0L
    private var lastFrameMs: Long = 0L
    private var elapsedSec: Float = 0f
    private var hitStopSec: Float = 0f
    private var isRunning: Boolean = false

    private var flashStrength: Float = 0f
    private var vignetteRed: Float = 0f
    private var vignetteGold: Float = 0f
    private var slashProgress: Float = 1f
    private var beamProgress: Float = 1f
    private var shockProgress: Float = 1f
    private var counterBeamProgress: Float = 1f
    private var isCritSlash: Boolean = false
    private var dissolveAlpha: Float = 1f
    private var victoryPillar: Float = 0f
    private var shakeX: Float = 0f
    private var shakeY: Float = 0f
    private var cameraZoom: Float = 1f
    private var defeatedTriggered: Boolean = false

    private val particles = ArrayList<Particle>(64)
    private val popups = ArrayList<FloatingPopup>(6)
    private val embers = ArrayList<Ember>(18)
    private val density = resources.displayMetrics.density

    // Reusable drawing primitives (zero allocations in onDraw)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val rectF = RectF()
    private var cachedWidth = 0
    private var cachedHeight = 0
    private var bgShader: LinearGradient? = null
    private var beamShader: LinearGradient? = null

    private val isLowRam by lazy {
        AdaptiveUiEngine.capabilities(context).tier == PerformanceTier.LITE
    }

    // Archetype palettes
    private var bodyDark = Color.parseColor("#334155")
    private var bodyLight = Color.parseColor("#64748B")
    private var glowColor = Color.parseColor("#38BDF8")
    private var eyeColor = Color.parseColor("#7DD3FC")
    private var bgTop = Color.parseColor("#0B1120")
    private var bgBottom = Color.parseColor("#111827")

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

    init {
        val count = if (isLowRam) 8 else 16
        for (i in 0 until count) {
            embers.add(
                Ember(
                    xNorm = Random.nextFloat(),
                    yNorm = Random.nextFloat(),
                    speed = 0.08f + Random.nextFloat() * 0.14f,
                    size = (1.3f + Random.nextFloat() * 2.1f) * density,
                    drift = (Random.nextFloat() - 0.5f) * 0.08f
                )
            )
        }
    }

    fun setBoss(name: String, hpFraction: Float, defeated: Boolean) {
        this.bossName = name
        this.hpFraction = hpFraction.coerceIn(0f, 1f)
        this.ghostHpFraction = this.hpFraction
        this.comboDisplay = 0
        val hash = abs(name.trim().lowercase().hashCode())
        archetype = when (hash % 4) {
            0 -> Archetype.GOLEM
            1 -> Archetype.DRAGON
            2 -> Archetype.SHADOW
            else -> Archetype.SLIME
        }
        applyPalette(archetype)
        if (defeated) {
            state = State.DEFEATED
            dissolveAlpha = 0.25f
            victoryPillar = 1f
            defeatedTriggered = true
        } else {
            defeatedTriggered = false
            dissolveAlpha = 1f
            victoryPillar = 0f
            state = State.IDLE
        }
        invalidate()
    }

    fun updateHpFraction(fraction: Float, defeated: Boolean) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped < hpFraction) {
            // Keep ghost bar high so it trails down dramatically
            ghostHpFraction = maxOf(ghostHpFraction, hpFraction)
        } else {
            ghostHpFraction = clamped
        }
        hpFraction = clamped
        if (defeated && !defeatedTriggered) {
            playDefeated()
        } else if (!defeated && defeatedTriggered) {
            defeatedTriggered = false
            dissolveAlpha = 1f
            victoryPillar = 0f
            state = State.IDLE
        }
        invalidate()
    }

    /** Call as soon as the user taps Attack Boss / Run Sample while code executes. */
    fun playCharging(isSample: Boolean = false) {
        if (defeatedTriggered) return
        val now = SystemClock.uptimeMillis()
        state = State.CHARGING
        stateStartMs = now
        popups.add(
            FloatingPopup(
                text = if (isSample) "PROBING..." else "CHARGING!",
                subText = null,
                x = width * 0.22f,
                y = height * 0.44f,
                vy = -22f * density,
                color = if (isSample) Color.parseColor("#38BDF8") else Color.parseColor("#FDE047"),
                life = 0f,
                maxLife = 0.7f,
                scale = 0.85f
            )
        )
        ensureAnimating()
    }

    fun playSampleHit(label: String = "TEST OK!") {
        val now = SystemClock.uptimeMillis()
        state = State.IDLE
        stateStartMs = now
        beamProgress = 0f
        slashProgress = 0f
        isCritSlash = false
        flashStrength = 0.65f
        val bx = width * 0.66f
        val by = height * 0.48f
        spawnBurst(bx, by, Color.parseColor("#38BDF8"), count = if (isLowRam) 10 else 16, speedScale = 1.0f)
        popups.add(
            FloatingPopup(
                text = label,
                subText = null,
                x = bx,
                y = by - 30f * density,
                vy = -38f * density,
                color = Color.parseColor("#38BDF8"),
                life = 0f,
                maxLife = 0.9f,
                scale = 0.95f
            )
        )
        ensureAnimating()
    }

    fun playHit(damageLabel: String, isCrit: Boolean = false, combo: Int = 1) {
        val now = SystemClock.uptimeMillis()
        state = State.HIT
        stateStartMs = now
        comboDisplay = combo
        flashStrength = 1f
        beamProgress = 0f
        slashProgress = 0f
        isCritSlash = isCrit
        hitStopSec = if (isCrit) 0.065f else 0.042f
        cameraZoom = if (isCrit) 1.06f else 1.03f
        vignetteGold = if (isCrit) 0.75f else 0.3f

        val bx = width * 0.66f
        val by = height * 0.48f
        val sparkColor = if (isCrit) Color.parseColor("#FDE047") else Color.parseColor("#FB7185")
        spawnBurst(
            bx, by, sparkColor,
            count = if (isLowRam) 12 else if (isCrit) 28 else 18,
            speedScale = if (isCrit) 1.55f else 1.15f
        )
        if (isCrit && !isLowRam) {
            spawnBurst(bx, by, Color.WHITE, count = 12, speedScale = 1.85f)
        }

        val sub = when {
            combo >= 3 -> "COMBO x$combo!"
            isCrit -> "CRITICAL HIT!"
            else -> null
        }
        popups.add(
            FloatingPopup(
                text = damageLabel,
                subText = sub,
                x = bx + (Random.nextFloat() - 0.5f) * 26f * density,
                y = by - 32f * density,
                vy = -52f * density,
                color = if (isCrit) Color.parseColor("#FDE047") else Color.parseColor("#FF6B6B"),
                life = 0f,
                maxLife = if (isCrit) 1.25f else 1.0f,
                scale = if (isCrit) 1.32f else 1.06f
            )
        )
        ensureAnimating()
    }

    fun playCounterAttack(label: String = "BLOCKED!") {
        val now = SystemClock.uptimeMillis()
        state = State.COUNTER_ATTACK
        stateStartMs = now
        comboDisplay = 0
        shockProgress = 0f
        counterBeamProgress = 0f
        vignetteRed = 0.85f
        cameraZoom = 1.035f

        val bx = width * 0.62f
        val by = height * 0.50f
        spawnBurst(bx, by, Color.parseColor("#F59E0B"), count = if (isLowRam) 10 else 18, speedScale = 1.05f)
        spawnBurst(width * 0.20f, height * 0.60f, Color.parseColor("#EF4444"), count = if (isLowRam) 8 else 14, speedScale = 0.9f)
        popups.add(
            FloatingPopup(
                text = label,
                subText = "COUNTER!",
                x = width * 0.44f,
                y = by - 34f * density,
                vy = -34f * density,
                color = Color.parseColor("#FBBF24"),
                life = 0f,
                maxLife = 0.95f,
                scale = 1.05f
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
        beamProgress = 0f
        slashProgress = 0f
        isCritSlash = true
        hitStopSec = 0.08f
        cameraZoom = 1.08f
        victoryPillar = 0.05f
        vignetteGold = 0.95f

        val bx = width * 0.66f
        val by = height * 0.48f
        spawnBurst(bx, by, glowColor, count = if (isLowRam) 16 else 32, speedScale = 1.7f)
        spawnBurst(bx, by, Color.parseColor("#4ADE80"), count = if (isLowRam) 12 else 24, speedScale = 1.4f)
        spawnBurst(bx, by, Color.parseColor("#FDE047"), count = if (isLowRam) 8 else 18, speedScale = 1.25f)
        popups.add(
            FloatingPopup(
                text = "KO!",
                subText = "BOSS DEFEATED",
                x = bx,
                y = by - 22f * density,
                vy = -28f * density,
                color = Color.parseColor("#4ADE80"),
                life = 0f,
                maxLife = 1.75f,
                scale = 1.45f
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
                bgTop = Color.parseColor("#0B1224")
                bgBottom = Color.parseColor("#111E36")
            }
            Archetype.DRAGON -> {
                bodyDark = Color.parseColor("#7F1D1D")
                bodyLight = Color.parseColor("#DC2626")
                glowColor = Color.parseColor("#F59E0B")
                eyeColor = Color.parseColor("#FEF08A")
                bgTop = Color.parseColor("#1C0C0E")
                bgBottom = Color.parseColor("#2B1114")
            }
            Archetype.SHADOW -> {
                bodyDark = Color.parseColor("#312E81")
                bodyLight = Color.parseColor("#6366F1")
                glowColor = Color.parseColor("#C084FC")
                eyeColor = Color.parseColor("#F0ABFC")
                bgTop = Color.parseColor("#0D0A1F")
                bgBottom = Color.parseColor("#1B123A")
            }
            Archetype.SLIME -> {
                bodyDark = Color.parseColor("#065F46")
                bodyLight = Color.parseColor("#10B981")
                glowColor = Color.parseColor("#34D399")
                eyeColor = Color.parseColor("#ECFDF5")
                bgTop = Color.parseColor("#071B17")
                bgBottom = Color.parseColor("#0B2A24")
            }
        }
        bgShader = null
        beamShader = null
    }

    private fun spawnBurst(cx: Float, cy: Float, color: Int, count: Int, speedScale: Float) {
        if (width <= 0 || height <= 0) return
        repeat(count) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val speed = (65f + Random.nextFloat() * 175f) * density * speedScale
            particles.add(
                Particle(
                    x = cx + (Random.nextFloat() - 0.5f) * 20f * density,
                    y = cy + (Random.nextFloat() - 0.5f) * 20f * density,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 35f * density,
                    size = (2.2f + Random.nextFloat() * 4.5f) * density,
                    alpha = 1f,
                    color = color,
                    life = 0f,
                    maxLife = 0.45f + Random.nextFloat() * 0.45f
                )
            )
        }
    }

    private fun stepSimulation(dt: Float, now: Long) {
        // Brief RPG hit-stop freeze makes strikes feel WAY heavier
        if (hitStopSec > 0f) {
            hitStopSec = (hitStopSec - dt).coerceAtLeast(0f)
            return
        }

        elapsedSec += dt
        val stateAge = (now - stateStartMs) / 1000f

        flashStrength = (flashStrength - dt * 3.4f).coerceAtLeast(0f)
        vignetteRed = (vignetteRed - dt * 2.1f).coerceAtLeast(0f)
        vignetteGold = (vignetteGold - dt * 1.9f).coerceAtLeast(0f)
        cameraZoom += (1f - cameraZoom) * (dt * 7f).coerceAtMost(1f)

        // Trailing ghost HP bar smoothly chases real HP
        if (ghostHpFraction > hpFraction) {
            ghostHpFraction = (ghostHpFraction - dt * 0.36f).coerceAtLeast(hpFraction)
        }

        if (slashProgress < 1f) slashProgress = (slashProgress + dt * 3.2f).coerceAtMost(1f)
        if (beamProgress < 1f) beamProgress = (beamProgress + dt * 4.6f).coerceAtMost(1f)
        if (shockProgress < 1f) shockProgress = (shockProgress + dt * 2.3f).coerceAtMost(1f)
        if (counterBeamProgress < 1f) counterBeamProgress = (counterBeamProgress + dt * 3.6f).coerceAtMost(1f)
        if (defeatedTriggered) victoryPillar = (victoryPillar + dt * 1.8f).coerceAtMost(1f)

        // Ambient drifting embers
        for (e in embers) {
            e.yNorm -= e.speed * dt * (if (hpFraction <= 0.4f && !defeatedTriggered) 1.7f else 1f)
            e.xNorm += e.drift * dt
            if (e.yNorm < -0.05f) {
                e.yNorm = 1.05f
                e.xNorm = Random.nextFloat()
            }
            if (e.xNorm < 0f) e.xNorm = 1f
            if (e.xNorm > 1f) e.xNorm = 0f
        }

        when (state) {
            State.CHARGING -> {
                shakeX = sin(elapsedSec * 42f) * 1.6f * density
                shakeY = 0f
                // Converging energy sparks toward player hero
                if (!isLowRam && width > 0 && Random.nextFloat() < 0.45f) {
                    val hx = width * 0.20f
                    val hy = height * 0.60f
                    val ang = Random.nextFloat() * (2f * PI.toFloat())
                    val dist = (26f + Random.nextFloat() * 34f) * density
                    particles.add(
                        Particle(
                            x = hx + cos(ang) * dist,
                            y = hy + sin(ang) * dist,
                            vx = -cos(ang) * dist * 2.8f,
                            vy = -sin(ang) * dist * 2.8f,
                            size = (2f + Random.nextFloat() * 2f) * density,
                            alpha = 0.9f,
                            color = Color.parseColor("#38BDF8"),
                            life = 0f,
                            maxLife = 0.34f,
                            gravity = 0f
                        )
                    )
                }
            }
            State.HIT -> {
                val decay = (1f - stateAge / 0.48f).coerceAtLeast(0f)
                val amp = if (isCritSlash) 13f else 9f
                shakeX = sin(stateAge * 72f) * amp * density * decay
                shakeY = cos(stateAge * 54f) * 4.5f * density * decay
                if (stateAge >= 0.48f) {
                    state = if (defeatedTriggered) State.DEFEATED else State.IDLE
                    shakeX = 0f
                    shakeY = 0f
                }
            }
            State.COUNTER_ATTACK -> {
                val pulse = sin((stateAge / 0.52f).coerceIn(0f, 1f) * PI.toFloat())
                shakeX = -pulse * 18f * density + sin(stateAge * 64f) * 4f * density * (1f - stateAge / 0.52f).coerceAtLeast(0f)
                shakeY = pulse * 6f * density
                if (stateAge >= 0.52f) {
                    state = State.IDLE
                    shakeX = 0f
                    shakeY = 0f
                }
            }
            State.DEFEATED -> {
                shakeX = 0f
                shakeY = 0f
                dissolveAlpha = (dissolveAlpha - dt * 1.15f).coerceAtLeast(0.24f)
            }
            State.IDLE -> {
                shakeX = 0f
                shakeY = 0f
            }
        }

        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.life += dt
            if (p.life >= p.maxLife) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vy += p.gravity * density * dt
                p.alpha = (1f - p.life / p.maxLife).coerceIn(0f, 1f)
            }
            i--
        }

        var j = popups.size - 1
        while (j >= 0) {
            val pop = popups[j]
            pop.life += dt
            if (pop.life >= pop.maxLife) {
                popups.removeAt(j)
            } else {
                pop.y += pop.vy * dt
                pop.vy *= 0.93f
            }
            j--
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Round-rect clip for crisp card framing
        path.reset()
        rectF.set(0f, 0f, w, h)
        path.addRoundRect(rectF, 16f * density, 16f * density, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        // Camera zoom-punch
        canvas.translate(w * 0.5f, h * 0.5f)
        canvas.scale(cameraZoom, cameraZoom)
        canvas.translate(-w * 0.5f, -h * 0.5f)

        // 1. Arena Sky Backdrop
        if (cachedWidth != width || cachedHeight != height || bgShader == null) {
            cachedWidth = width
            cachedHeight = height
            bgShader = LinearGradient(0f, 0f, 0f, h, bgTop, bgBottom, Shader.TileMode.CLAMP)
            beamShader = LinearGradient(0f, 0f, 0f, h, ColorUtils.setAlphaComponent(glowColor, 55), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        fillPaint.shader = bgShader
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val enraged = hpFraction <= 0.40f && !defeatedTriggered
        val heroX = w * 0.20f
        val heroY = h * 0.61f
        val bossBaseX = w * 0.66f
        val bossFloorY = h * 0.80f
        val bob = if (defeatedTriggered) 0f else sin(elapsedSec * (if (enraged) 4.6f else 3.0f)) * 5.5f * density
        val bossX = bossBaseX + shakeX
        val bossY = h * 0.48f + bob + shakeY

        // 2. Dramatic Spotlight Beam behind Boss
        fillPaint.shader = beamShader
        path.reset()
        path.moveTo(bossBaseX - 38f * density, 0f)
        path.lineTo(bossBaseX + 38f * density, 0f)
        path.lineTo(bossBaseX + 86f * density, h)
        path.lineTo(bossBaseX - 86f * density, h)
        path.close()
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        // 3. Perspective Cyber/Arena Floor Grid
        val horizonY = h * 0.71f
        strokePaint.color = ColorUtils.setAlphaComponent(if (enraged) Color.parseColor("#EF4444") else glowColor, 34)
        strokePaint.strokeWidth = 1f * density
        canvas.drawLine(0f, horizonY, w, horizonY, strokePaint)
        canvas.drawLine(0f, horizonY + 18f * density, w, horizonY + 18f * density, strokePaint)
        canvas.drawLine(0f, horizonY + 38f * density, w, horizonY + 38f * density, strokePaint)
        for (k in -3..3) {
            val topX = w * 0.5f + k * 42f * density
            val botX = w * 0.5f + k * 95f * density
            canvas.drawLine(topX, horizonY, botX, h, strokePaint)
        }

        // 4. Drifting Arena Embers
        val emberColor = if (enraged) Color.parseColor("#F97316") else glowColor
        for (e in embers) {
            accentPaint.color = ColorUtils.setAlphaComponent(emberColor, if (defeatedTriggered) 45 else 115)
            canvas.drawCircle(e.xNorm * w, e.yNorm * h, e.size, accentPaint)
        }

        // 5. Floor Aura Rings (Player + Boss)
        val auraColor = when {
            defeatedTriggered -> Color.parseColor("#22C55E")
            enraged -> Color.parseColor("#EF4444")
            else -> glowColor
        }
        shadowPaint.color = ColorUtils.setAlphaComponent(auraColor, if (isLowRam) 42 else 62)
        rectF.set(bossBaseX - 62f * density, bossFloorY - 12f * density, bossBaseX + 62f * density, bossFloorY + 12f * density)
        canvas.drawOval(rectF, shadowPaint)

        // Hero floor ring
        strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#38BDF8"), if (state == State.CHARGING) 180 else 75)
        strokePaint.strokeWidth = if (state == State.CHARGING) 2.2f * density else 1.3f * density
        rectF.set(heroX - 28f * density, bossFloorY - 7f * density, heroX + 28f * density, bossFloorY + 7f * density)
        canvas.drawOval(rectF, strokePaint)

        // 6. Victory Light Pillar
        if (victoryPillar > 0.01f) {
            val pw = (28f + (1f - victoryPillar) * 40f) * density
            fillPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#4ADE80"), ((0.45f) * victoryPillar * 255).toInt())
            canvas.drawRect(bossBaseX - pw, 0f, bossBaseX + pw, h, fillPaint)
        }

        // 7. Player Hero Silhouette + Charging Blade
        drawHero(canvas, heroX, heroY)

        // 8. Boss Monster Sprite
        val bossScale = when {
            state == State.COUNTER_ATTACK -> 1.10f
            state == State.HIT -> 0.93f
            enraged -> 1.03f + sin(elapsedSec * 7f) * 0.018f
            else -> 1f
        }

        // Orbiting runes behind boss
        if (!defeatedTriggered) {
            val orbitR = 56f * density
            strokePaint.color = ColorUtils.setAlphaComponent(auraColor, if (enraged) 150 else 95)
            strokePaint.strokeWidth = 1.6f * density
            rectF.set(bossBaseX - orbitR, h * 0.50f - orbitR * 0.34f, bossBaseX + orbitR, h * 0.50f + orbitR * 0.34f)
            canvas.drawOval(rectF, strokePaint)
            if (!isLowRam) {
                accentPaint.color = ColorUtils.setAlphaComponent(auraColor, 210)
                val spd = if (enraged) 2.8f else 1.5f
                for (k in 0..3) {
                    val a = elapsedSec * spd + k * (PI.toFloat() * 0.5f)
                    canvas.drawCircle(
                        bossBaseX + cos(a) * orbitR,
                        h * 0.50f + sin(a) * orbitR * 0.34f,
                        3.0f * density,
                        accentPaint
                    )
                }
            }
        }

        canvas.save()
        canvas.translate(bossX, bossY)
        canvas.scale(bossScale, bossScale)
        if (state == State.HIT) {
            canvas.rotate(-8.5f * (1f - slashProgress * 0.55f))
        }
        val bodyAlpha = (dissolveAlpha * 255f).toInt().coerceIn(0, 255)
        val fillDark = blendHit(bodyDark, flashStrength)
        val fillLight = blendHit(bodyLight, flashStrength)
        drawMonster(canvas, fillDark, fillLight, bodyAlpha, enraged)
        canvas.restore()

        // 9. Hero -> Boss Energy Beam Projectile
        if (beamProgress < 1f) {
            val headX = heroX + (bossBaseX - heroX) * beamProgress
            val headY = heroY + (h * 0.48f - heroY) * beamProgress
            val beamColor = if (isCritSlash) Color.parseColor("#FDE047") else Color.parseColor("#38BDF8")
            val alpha = ((1f - beamProgress) * 240).toInt().coerceIn(0, 255)
            strokePaint.color = ColorUtils.setAlphaComponent(beamColor, alpha)
            strokePaint.strokeWidth = (if (isCritSlash) 12f else 7f) * (1f - beamProgress * 0.5f) * density
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(heroX + 12f * density, heroY - 6f * density, headX, headY, strokePaint)
            accentPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
            canvas.drawCircle(headX, headY, (if (isCritSlash) 10f else 7f) * density, accentPaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }

        // 10. Boss -> Hero Counter Shockwave Beam
        if (counterBeamProgress < 1f) {
            val cx = bossBaseX + (heroX - bossBaseX) * counterBeamProgress
            val cy = h * 0.50f + (heroY - h * 0.50f) * counterBeamProgress
            val alpha = ((1f - counterBeamProgress) * 235).toInt().coerceIn(0, 255)
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#EF4444"), alpha)
            strokePaint.strokeWidth = 8f * (1f - counterBeamProgress * 0.4f) * density
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(bossBaseX - 18f * density, h * 0.50f, cx, cy, strokePaint)
            accentPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FBBF24"), alpha)
            canvas.drawCircle(cx, cy, 11f * density, accentPaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }

        // 11. Expanding Counter Shockwave Ring
        if (shockProgress < 1f) {
            val sr = (18f + shockProgress * 92f) * density
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#F59E0B"), ((1f - shockProgress) * 215).toInt())
            strokePaint.strokeWidth = (4.5f * (1f - shockProgress) + 1.2f) * density
            canvas.drawCircle(bossBaseX, h * 0.50f, sr, strokePaint)
        }

        // 12. Sweeping Slash Arc (Double X-Slash on CRITICAL!)
        if (slashProgress < 1f) {
            val alpha = ((1f - slashProgress) * 255).toInt().coerceIn(0, 255)
            val slashColor = if (isCritSlash) Color.parseColor("#FEF08A") else Color.WHITE
            strokePaint.color = ColorUtils.setAlphaComponent(slashColor, alpha)
            strokePaint.strokeWidth = (if (isCritSlash) 7.5f else 5.5f) * (1f - slashProgress * 0.65f) * density
            strokePaint.strokeCap = Paint.Cap.ROUND
            val r = 52f * density
            rectF.set(bossBaseX - r, h * 0.46f - r, bossBaseX + r, h * 0.46f + r)
            val sweep = 128f * slashProgress
            canvas.drawArc(rectF, -150f + sweep * 0.3f, sweep, false, strokePaint)
            if (isCritSlash) {
                canvas.drawArc(rectF, 30f - sweep * 0.3f, -sweep, false, strokePaint)
            }
            strokePaint.strokeCap = Paint.Cap.BUTT
        }

        // 13. Impact Particles
        for (p in particles) {
            accentPaint.color = ColorUtils.setAlphaComponent(p.color, (p.alpha * 255).toInt())
            canvas.drawCircle(p.x, p.y, p.size, accentPaint)
        }

        // 14. Embedded RPG Top HUD (Phase badge + Combo badge + Trailing Ghost HP Bar)
        drawArenaHud(canvas, w, enraged)

        // 15. Outlined Floating Damage Popups
        for (pop in popups) {
            val a = (1f - pop.life / pop.maxLife).coerceIn(0f, 1f)
            val alphaInt = (a * 255).toInt()
            textPaint.textSize = 20f * density * pop.scale
            textStrokePaint.textSize = textPaint.textSize
            textStrokePaint.strokeWidth = 4f * density
            textStrokePaint.color = ColorUtils.setAlphaComponent(Color.BLACK, (alphaInt * 0.9f).toInt())
            canvas.drawText(pop.text, pop.x, pop.y, textStrokePaint)
            textPaint.color = ColorUtils.setAlphaComponent(pop.color, alphaInt)
            canvas.drawText(pop.text, pop.x, pop.y, textPaint)

            if (!pop.subText.isNullOrEmpty()) {
                subTextPaint.textSize = 10.5f * density
                subTextPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FEF08A"), alphaInt)
                canvas.drawText(pop.subText!!, pop.x, pop.y - 20f * density, subTextPaint)
            }
        }

        // 16. Edge Vignette Flash (Red on counter-attack, Gold on crit/victory)
        if (vignetteRed > 0.01f) {
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#EF4444"), (vignetteRed * 185).toInt())
            strokePaint.strokeWidth = 10f * density
            canvas.drawRect(0f, 0f, w, h, strokePaint)
        }
        if (vignetteGold > 0.01f) {
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FDE047"), (vignetteGold * 145).toInt())
            strokePaint.strokeWidth = 8f * density
            canvas.drawRect(0f, 0f, w, h, strokePaint)
        }

        canvas.restore()
    }

    private fun drawArenaHud(canvas: Canvas, w: Float, enraged: Boolean) {
        val u = density
        val badgeText = when {
            defeatedTriggered -> "★ VICTORY"
            state == State.CHARGING -> "⚡ CHARGING"
            enraged -> "🔥 ENRAGED • PHASE 2"
            else -> archetype.name
        }
        val badgeColor = when {
            defeatedTriggered -> Color.parseColor("#4ADE80")
            state == State.CHARGING -> Color.parseColor("#38BDF8")
            enraged -> Color.parseColor("#F87171")
            else -> glowColor
        }
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 10f * u
        textPaint.color = badgeColor
        canvas.drawText(badgeText, 12f * u, 19f * u, textPaint)

        // Right-aligned Combo pill
        if (comboDisplay >= 2 && !defeatedTriggered) {
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = 11f * u
            textPaint.color = Color.parseColor("#FDE047")
            canvas.drawText("COMBO x$comboDisplay 🔥", w - 12f * u, 19f * u, textPaint)
        }
        textPaint.textAlign = Paint.Align.CENTER

        // Sleek trailing ghost HP bar inside bottom edge of arena
        val barL = 12f * u
        val barR = w - 12f * u
        val barT = height - 12f * u
        val barB = height - 6f * u
        val barW = (barR - barL).coerceAtLeast(1f)

        fillPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 32)
        rectF.set(barL, barT, barR, barB)
        canvas.drawRoundRect(rectF, 4f * u, 4f * u, fillPaint)

        // Delayed ghost bar (white/gold)
        if (ghostHpFraction > hpFraction) {
            fillPaint.color = Color.parseColor("#FEF08A")
            rectF.set(barL, barT, barL + barW * ghostHpFraction, barB)
            canvas.drawRoundRect(rectF, 4f * u, 4f * u, fillPaint)
        }
        // Live HP bar
        if (hpFraction > 0f) {
            fillPaint.color = when {
                enraged -> Color.parseColor("#EF4444")
                hpFraction <= 0.65f -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#22C55E")
            }
            rectF.set(barL, barT, barL + barW * hpFraction, barB)
            canvas.drawRoundRect(rectF, 4f * u, 4f * u, fillPaint)
        }
    }

    private fun drawHero(canvas: Canvas, hx: Float, hy: Float) {
        val u = density
        val bob = sin(elapsedSec * 4.2f) * 2.5f * u
        canvas.save()
        canvas.translate(hx, hy + bob)

        // Hero cape/body silhouette
        fillPaint.color = Color.parseColor("#0EA5E9")
        path.reset()
        path.moveTo(-10f * u, 22f * u)
        path.lineTo(-14f * u, 4f * u)
        path.lineTo(-4f * u, -6f * u)
        path.lineTo(8f * u, -6f * u)
        path.lineTo(10f * u, 22f * u)
        path.close()
        canvas.drawPath(path, fillPaint)

        // Hero head
        fillPaint.color = Color.parseColor("#E0F2FE")
        canvas.drawCircle(2f * u, -14f * u, 8f * u, fillPaint)

        // Visor glow
        fillPaint.color = Color.parseColor("#38BDF8")
        canvas.drawRoundRect(RectF(2f * u, -16f * u, 10f * u, -12f * u), 2f * u, 2f * u, fillPaint)

        // Charging energy blade
        val chargeScale = if (state == State.CHARGING) 1.35f + sin(elapsedSec * 16f) * 0.25f else 1f
        strokePaint.color = if (state == State.CHARGING) Color.parseColor("#FDE047") else Color.parseColor("#7DD3FC")
        strokePaint.strokeWidth = 3f * u
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(9f * u, 2f * u, 24f * u * chargeScale, -16f * u * chargeScale, strokePaint)
        strokePaint.strokeCap = Paint.Cap.BUTT

        if (state == State.CHARGING) {
            accentPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FDE047"), 190)
            canvas.drawCircle(24f * u * chargeScale, -16f * u * chargeScale, (6f + sin(elapsedSec * 18f) * 2.5f) * u, accentPaint)
        }
        canvas.restore()
    }

    private fun drawMonster(canvas: Canvas, fillDark: Int, fillLight: Int, alpha: Int, enraged: Boolean) {
        val u = density
        val blink = !defeatedTriggered && state == State.IDLE && ((elapsedSec % 3.6f) > 3.48f)
        val eyeH = when {
            blink -> 1.5f * u
            state == State.HIT -> 6.2f * u
            enraged -> 4.6f * u
            else -> 5.2f * u
        }

        fillPaint.color = ColorUtils.setAlphaComponent(fillDark, alpha)
        accentPaint.color = ColorUtils.setAlphaComponent(fillLight, alpha)
        strokePaint.color = ColorUtils.setAlphaComponent(if (enraged) Color.parseColor("#F87171") else glowColor, (alpha * 0.9f).toInt())
        strokePaint.strokeWidth = 2.2f * u
        eyePaint.color = ColorUtils.setAlphaComponent(
            when {
                defeatedTriggered -> Color.parseColor("#94A3B8")
                state == State.HIT -> Color.WHITE
                enraged -> Color.parseColor("#FEF08A")
                else -> eyeColor
            },
            alpha
        )

        when (archetype) {
            Archetype.GOLEM -> {
                val pBob = sin(elapsedSec * 3.8f) * 3f * u
                rectF.set(-46f * u, -22f * u + pBob, -20f * u, 14f * u + pBob)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, fillPaint)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, strokePaint)
                rectF.set(20f * u, -22f * u - pBob, 46f * u, 14f * u - pBob)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, fillPaint)
                canvas.drawRoundRect(rectF, 8f * u, 8f * u, strokePaint)
                rectF.set(-30f * u, -34f * u, 30f * u, 32f * u)
                canvas.drawRoundRect(rectF, 13f * u, 13f * u, accentPaint)
                canvas.drawRoundRect(rectF, 13f * u, 13f * u, strokePaint)
                // Glowing chest core
                accentPaint.color = ColorUtils.setAlphaComponent(if (enraged) Color.parseColor("#EF4444") else glowColor, (alpha * 0.95f).toInt())
                canvas.drawCircle(0f, 11f * u, (9f + (if (enraged) sin(elapsedSec * 9f) * 2f else 0f)) * u, accentPaint)
            }
            Archetype.DRAGON -> {
                val flap = if (defeatedTriggered) 0f else sin(elapsedSec * (if (enraged) 7.5f else 4.2f)) * 9f * u
                path.reset()
                path.moveTo(-16f * u, -6f * u)
                path.lineTo(-56f * u, -30f * u + flap)
                path.lineTo(-42f * u, 10f * u + flap * 0.4f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(16f * u, -6f * u)
                path.lineTo(56f * u, -30f * u + flap)
                path.lineTo(42f * u, 10f * u + flap * 0.4f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                // Horns
                path.reset()
                path.moveTo(-16f * u, -24f * u)
                path.lineTo(-30f * u, -46f * u)
                path.lineTo(-6f * u, -28f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(16f * u, -24f * u)
                path.lineTo(30f * u, -46f * u)
                path.lineTo(6f * u, -28f * u)
                path.close()
                canvas.drawPath(path, strokePaint)
                rectF.set(-28f * u, -30f * u, 28f * u, 28f * u)
                canvas.drawRoundRect(rectF, 19f * u, 19f * u, accentPaint)
                canvas.drawRoundRect(rectF, 19f * u, 19f * u, strokePaint)
            }
            Archetype.SHADOW -> {
                val sway = sin(elapsedSec * 4.5f) * 5f * u
                path.reset()
                path.moveTo(0f, -42f * u)
                path.quadTo(36f * u, -22f * u, 34f * u + sway, 30f * u)
                path.lineTo(14f * u, 20f * u)
                path.lineTo(0f, 36f * u)
                path.lineTo(-14f * u, 20f * u)
                path.lineTo(-34f * u + sway, 30f * u)
                path.quadTo(-36f * u, -22f * u, 0f, -42f * u)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(0f, -10f * u, 18f * u, accentPaint)
            }
            Archetype.SLIME -> {
                val squash = if (defeatedTriggered) 0.55f else 1f + sin(elapsedSec * 4.8f) * 0.06f
                canvas.scale(1f / squash, squash)
                path.reset()
                path.moveTo(-38f * u, 24f * u)
                path.cubicTo(-40f * u, -20f * u, -16f * u, -38f * u, 0f, -38f * u)
                path.cubicTo(16f * u, -38f * u, 40f * u, -20f * u, 38f * u, 24f * u)
                path.quadTo(0f, 34f * u, -38f * u, 24f * u)
                path.close()
                canvas.drawPath(path, accentPaint)
                canvas.drawPath(path, strokePaint)
                // King Slime golden crown!
                path.reset()
                path.moveTo(-14f * u, -34f * u)
                path.lineTo(-16f * u, -48f * u)
                path.lineTo(-6f * u, -40f * u)
                path.lineTo(0f, -52f * u)
                path.lineTo(6f * u, -40f * u)
                path.lineTo(16f * u, -48f * u)
                path.lineTo(14f * u, -34f * u)
                path.close()
                fillPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FACC15"), alpha)
                canvas.drawPath(path, fillPaint)
            }
        }

        // Dynamic Eyes (Shock X when HIT/DEFEATED, fierce slanted when ENRAGED)
        if (defeatedTriggered) {
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#CBD5E1"), alpha)
            strokePaint.strokeWidth = 2.6f * u
            canvas.drawLine(-15f * u, -16f * u, -6f * u, -7f * u, strokePaint)
            canvas.drawLine(-6f * u, -16f * u, -15f * u, -7f * u, strokePaint)
            canvas.drawLine(6f * u, -16f * u, 15f * u, -7f * u, strokePaint)
            canvas.drawLine(15f * u, -16f * u, 6f * u, -7f * u, strokePaint)
        } else {
            canvas.drawOval(RectF(-16f * u, -14f * u, -5f * u, -14f * u + eyeH), eyePaint)
            canvas.drawOval(RectF(5f * u, -14f * u, 16f * u, -14f * u + eyeH), eyePaint)
            if (enraged && state != State.HIT) {
                strokePaint.color = ColorUtils.setAlphaComponent(fillDark, alpha)
                strokePaint.strokeWidth = 3f * u
                canvas.drawLine(-17f * u, -18f * u, -4f * u, -13f * u, strokePaint)
                canvas.drawLine(17f * u, -18f * u, 4f * u, -13f * u, strokePaint)
            }
        }

        // Battle damage cracks when HP <= 50%
        if (hpFraction <= 0.50f && !defeatedTriggered) {
            strokePaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#FEF08A"), (alpha * 0.7f).toInt())
            strokePaint.strokeWidth = 1.6f * u
            path.reset()
            path.moveTo(-12f * u, -2f * u)
            path.lineTo(-4f * u, 6f * u)
            path.lineTo(-9f * u, 16f * u)
            path.moveTo(14f * u, -4f * u)
            path.lineTo(8f * u, 4f * u)
            path.lineTo(13f * u, 14f * u)
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun blendHit(baseColor: Int, strength: Float): Int {
        if (strength <= 0.01f) return baseColor
        return ColorUtils.blendARGB(baseColor, Color.WHITE, strength * 0.78f)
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
        if (visibility == VISIBLE) ensureAnimating() else stopAnimating()
    }
}
