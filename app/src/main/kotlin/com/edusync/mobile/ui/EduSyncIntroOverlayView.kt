package com.edusync.mobile.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.edusync.core.designsystem.DesignTokens.CeramicLight
import com.edusync.core.designsystem.DesignTokens.ObsidianDark
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SurfaceDrawable
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import com.edusync.core.designsystem.glass.DarkNeumorphicDrawable
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.LightNeumorphicDrawable
import com.edusync.mobile.R
import com.edusync.mobile.databinding.ViewEdusyncIntroOverlayBinding
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin + XML Views Cold-Start Intro Choreography Engine.
 *
 * Rotates automatically through 4 distinct signature launch animations on every cold app open
 * (`0 -> 1 -> 2 -> 3 -> 0` persisted in SharedPreferences):
 * 1. [IntroVariant.IOS_KEYNOTE_LIQUID]: Subtle logo scale-up + diagonal glass shimmer sweep +
 *    vertical mask-revealed `"EduSync"` with wide-to-tight letter-spacing settle + zoom-fade exit.
 * 2. [IntroVariant.KINETIC_EDU_SYNC]: Spring logo pop -> slide left -> `"Edu"` (white) and
 *    `"Sync"` (cyan-violet gradient) collide & lock in from opposite sides with radial pulse & haptic tick.
 * 3. [IntroVariant.NEUMORPHIC_EMBOSS]: Theme-aware canvas (`#262A32` Dark Neu 2.0 / `#E8ECF2` Light /
 *    `#1B1E26` Obsidian / `#000000` Pure Black / `#0A0A0C` Glass) + soft 3D extruded logo pedestal +
 *    35ms staggered spring letter wave (`E d u S y n c`) + left-to-right cyan-violet light bar.
 * 4. [IntroVariant.VECTOR_TRACE_SHIMMER]: Pure XML `AnimatedVectorDrawable` trimPath stroke trace ->
 *    liquid-chrome emblem fade-in -> vertical clip reveal `"EduSync"` + single silver light sweep.
 *
 * Strictly 60fps on 2GB RAM Android 10/11 (GPU-composited properties only, zero Compose/Lottie,
 * respects Reduce Motion, and cancels every animator cleanly on detach/skip).
 */
class EduSyncIntroOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    enum class IntroVariant {
        IOS_KEYNOTE_LIQUID,
        KINETIC_EDU_SYNC,
        NEUMORPHIC_EMBOSS,
        VECTOR_TRACE_SHIMMER
    }

    private val density = resources.displayMetrics.density
    private val binding: ViewEdusyncIntroOverlayBinding =
        ViewEdusyncIntroOverlayBinding.inflate(LayoutInflater.from(context), this)

    private val staggerLetters: List<TextView> = listOf(
        binding.tvLetterE,
        binding.tvLetterD,
        binding.tvLetterU,
        binding.tvLetterS,
        binding.tvLetterY,
        binding.tvLetterN,
        binding.tvLetterC
    )

    private val activeAnimators = mutableListOf<Animator>()
    private val pendingRunnables = mutableListOf<Runnable>()

    private var activeVariant: IntroVariant = IntroVariant.IOS_KEYNOTE_LIQUID
    private var minDisplayMs: Long = MIN_INTRO_DISPLAY_MS
    private var navBottomInsetPx = 0
    private var startedAtMs = 0L
    private var isStarted = false
    private var isAppReady = false
    private var isFadingOut = false
    private var onIntroFinished: (() -> Unit)? = null

    private val fadeOutRunnable = Runnable { performExitTransition() }

    init {
        setBackgroundColor(INTRO_BG_DARK)
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            navBottomInsetPx = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            updateResponsiveSpinnerMetrics(width, height)
            insets
        }
    }

    fun start(onFinished: () -> Unit) {
        cancelActiveAnimations()
        onIntroFinished = onFinished
        startedAtMs = SystemClock.elapsedRealtime()
        isStarted = true
        isFadingOut = false
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        translationY = 0f
        visibility = View.VISIBLE

        activeVariant = consumeNextIntroVariant()
        resetStageViews()

        if (isReduceMotionEnabled()) {
            showReducedMotionIntro()
            minDisplayMs = REDUCED_MOTION_HOLD_MS
        } else {
            minDisplayMs = MIN_INTRO_DISPLAY_MS
            when (activeVariant) {
                IntroVariant.IOS_KEYNOTE_LIQUID -> playIosKeynoteLiquidReveal()
                IntroVariant.KINETIC_EDU_SYNC -> playKineticEduSyncLockIn()
                IntroVariant.NEUMORPHIC_EMBOSS -> playThemeAwareNeumorphicEmboss()
                IntroVariant.VECTOR_TRACE_SHIMMER -> playMinimalistVectorTraceShimmer()
            }
        }

        if (isAppReady) {
            scheduleExitIfReady()
        }
    }

    fun markAppReady() {
        if (isAppReady) return
        isAppReady = true
        if (isStarted && !isFadingOut) {
            scheduleExitIfReady()
        }
    }

    fun skipImmediately() {
        cancelActiveAnimations()
        isStarted = false
        isAppReady = true
        isFadingOut = false
        visibility = View.GONE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateResponsiveSpinnerMetrics(w, h)
    }

    override fun onDetachedFromWindow() {
        cancelActiveAnimations()
        super.onDetachedFromWindow()
    }

    private fun consumeNextIntroVariant(): IntroVariant {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_INTRO, Context.MODE_PRIVATE)
        val variants = IntroVariant.entries
        val currentIdx = prefs.getInt(KEY_VARIANT_INDEX, 0).mod(variants.size)
        prefs.edit().putInt(KEY_VARIANT_INDEX, (currentIdx + 1) % variants.size).apply()
        return variants[currentIdx]
    }

    private fun isReduceMotionEnabled(): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    private fun resetStageViews() {
        binding.introStage.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
        }
        binding.introSyncPulse.apply {
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.7f
            scaleY = 0.7f
        }
        binding.introEmbossPedestal.apply {
            visibility = View.GONE
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            background = null
        }
        binding.introLogoGroup.apply {
            visibility = View.VISIBLE
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
        }
        binding.introLogoTraceView.apply {
            visibility = View.GONE
            alpha = 0f
            scaleX = 1f
            scaleY = 1f
            (drawable as? Animatable)?.stop()
        }
        binding.introLogoImage.apply {
            visibility = View.VISIBLE
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
        }
        binding.introLogoShimmer.apply {
            visibility = View.GONE
            alpha = 0f
            translationX = -140f * density
        }
        binding.introNameMaskContainer.visibility = View.GONE
        binding.introAppNameText.apply {
            alpha = 0f
            translationY = 46f * density
            letterSpacing = -0.02f
            setTextColor(Color.WHITE)
        }
        binding.introNameShimmer.apply {
            visibility = View.GONE
            alpha = 0f
            translationX = -110f * density
        }
        binding.introKineticRow.visibility = View.GONE
        binding.introKineticEdu.apply {
            alpha = 0f
            translationX = -38f * density
            setTextColor(Color.WHITE)
        }
        binding.introKineticSync.apply {
            alpha = 0f
            translationX = 52f * density
            paint.shader = null
        }
        binding.introStaggerContainer.visibility = View.GONE
        binding.introAccentBar.apply {
            scaleX = 0f
            alpha = 0f
        }
        binding.introTaglineText.apply {
            visibility = View.GONE
            alpha = 0f
            translationY = 110f * density
            setTextColor(TAGLINE_DARK_COLOR)
        }
        applyDarkSpinnerTheme()
    }

    private fun showReducedMotionIntro() {
        applyThemeBackdropForEmboss()
        binding.introLogoGroup.translationY = -32f * density
        binding.introNameMaskContainer.visibility = View.VISIBLE
        binding.introAppNameText.apply {
            alpha = 1f
            translationY = 0f
            setTextColor(if (ThemeManager.isLightNeumorphism(context)) LIGHT_INK_PRIMARY else Color.WHITE)
        }
        binding.introTaglineText.apply {
            visibility = View.VISIBLE
            alpha = 0.72f
            translationY = 100f * density
        }
    }

    // -------------------------------------------------------------------------
    // VARIANT 1: iOS Keynote Liquid Reveal
    // -------------------------------------------------------------------------
    private fun playIosKeynoteLiquidReveal() {
        setBackgroundColor(if (ThemeManager.isPureBlackLiquidGlass(context)) Color.BLACK else INTRO_BG_DARK)
        applyDarkSpinnerTheme()

        binding.introLogoGroup.apply {
            scaleX = 0.92f
            scaleY = 0.92f
            alpha = 0.75f
            translationY = 0f
        }
        binding.introLogoShimmer.apply {
            visibility = View.VISIBLE
            alpha = 0f
            translationX = -135f * density
        }
        binding.introNameMaskContainer.visibility = View.VISIBLE
        binding.introAppNameText.apply {
            alpha = 0f
            translationY = 48f * density
            letterSpacing = 0.28f
        }
        binding.introTaglineText.apply {
            visibility = View.VISIBLE
            alpha = 0f
            translationY = 112f * density
        }

        // 1. Subtle logo scale-up (0.92 -> 1.0)
        binding.introLogoGroup.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(480L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        // 2. Smooth diagonal glass shimmer sweep across the emblem
        trackAnimator(
            ObjectAnimator.ofFloat(binding.introLogoShimmer, View.TRANSLATION_X, -135f * density, 145f * density).apply {
                startDelay = 130L
                duration = 620L
                interpolator = AccelerateDecelerateInterpolator()
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationStart(animation: Animator) {
                        binding.introLogoShimmer.alpha = 0.85f
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        binding.introLogoShimmer.alpha = 0f
                    }
                })
                start()
            }
        )

        // 3. Logo glides gently upward to unveil the wordmark below
        scheduleRunnable(360L) {
            binding.introLogoGroup.animate()
                .translationY(-36f * density)
                .setDuration(520L)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }

        // 4. "EduSync" rises out of invisible vertical clip mask + wide-to-crisp letter-spacing settle
        binding.introAppNameText.animate()
            .translationY(0f)
            .alpha(1f)
            .setStartDelay(460L)
            .setDuration(540L)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .start()

        trackAnimator(
            ValueAnimator.ofFloat(0.28f, -0.02f).apply {
                startDelay = 460L
                duration = 580L
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { anim ->
                    binding.introAppNameText.letterSpacing = anim.animatedValue as Float
                }
                start()
            }
        )

        // 5. Subtle tagline fade-in
        binding.introTaglineText.animate()
            .alpha(0.72f)
            .translationY(100f * density)
            .setStartDelay(860L)
            .setDuration(420L)
            .setInterpolator(DecelerateInterpolator(1.8f))
            .start()
    }

    // -------------------------------------------------------------------------
    // VARIANT 2: Kinetic "Edu + Sync" Lock-In (Linear / Arc vibe)
    // -------------------------------------------------------------------------
    private fun playKineticEduSyncLockIn() {
        setBackgroundColor(if (ThemeManager.isPureBlackLiquidGlass(context)) Color.BLACK else INTRO_BG_DARK)
        applyDarkSpinnerTheme()

        binding.introLogoGroup.apply {
            scaleX = 0.72f
            scaleY = 0.72f
            alpha = 0f
            translationX = 0f
            translationY = 0f
        }
        binding.introKineticRow.visibility = View.VISIBLE
        binding.introKineticEdu.apply {
            alpha = 0f
            translationX = -42f * density
        }
        binding.introKineticSync.apply {
            alpha = 0f
            translationX = 56f * density
            post { applyCyanVioletTextShader(this) }
        }
        binding.introSyncPulse.apply {
            visibility = View.VISIBLE
            alpha = 0f
            scaleX = 0.65f
            scaleY = 0.65f
        }
        binding.introTaglineText.apply {
            visibility = View.VISIBLE
            alpha = 0f
            translationY = 76f * density
        }

        // 1. Soft elastic spring pop at center
        binding.introLogoGroup.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(440L)
            .setInterpolator(OvershootInterpolator(1.45f))
            .start()

        // 2. Smooth slide to the left side to pair horizontally with "EduSync"
        scheduleRunnable(440L) {
            binding.introLogoGroup.animate()
                .translationX(-82f * density)
                .scaleX(0.68f)
                .scaleY(0.68f)
                .setDuration(440L)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }

        // 3. "Edu" (crisp white) & "Sync" (electric cyan->violet) glide from opposite sides & lock
        binding.introKineticEdu.animate()
            .translationX(0f)
            .alpha(1f)
            .setStartDelay(560L)
            .setDuration(420L)
            .setInterpolator(DecelerateInterpolator(2.1f))
            .start()

        binding.introKineticSync.animate()
            .translationX(0f)
            .alpha(1f)
            .setStartDelay(590L)
            .setDuration(420L)
            .setInterpolator(OvershootInterpolator(1.1f))
            .start()

        // 4. Subtle haptic tick + soft radial cyan-violet pulse at exact lock-in moment
        scheduleRunnable(960L) {
            Haptics.confirm(this)
            binding.introSyncPulse.animate()
                .alpha(0.68f)
                .scaleX(1.15f)
                .scaleY(1.15f)
                .setDuration(240L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    binding.introSyncPulse.animate()
                        .alpha(0f)
                        .scaleX(1.38f)
                        .scaleY(1.38f)
                        .setDuration(380L)
                        .start()
                }
                .start()
        }

        // 5. Tagline fade-in underneath
        binding.introTaglineText.animate()
            .alpha(0.68f)
            .translationY(66f * density)
            .setStartDelay(980L)
            .setDuration(360L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    // -------------------------------------------------------------------------
    // VARIANT 3: Theme-Aware Soft Neumorphic Emboss
    // -------------------------------------------------------------------------
    private fun playThemeAwareNeumorphicEmboss() {
        val isLight = applyThemeBackdropForEmboss()

        // Configure soft 3D extruded pedestal matching the user's active theme
        val pedestalDrawable = when (ThemeManager.getUiStyle(context)) {
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> LightNeumorphicDrawable(
                LightNeumorphicDrawable.Style.HERO,
                32f * density,
                density
            )
            ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.HERO,
                32f * density,
                density
            )
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> DarkNeumorphicDrawable(
                DarkNeumorphicDrawable.Style.HERO,
                32f * density,
                density
            )
            ThemeManager.UiStyle.LIQUID_GLASS_BLACK,
            ThemeManager.UiStyle.LIQUID_GLASS -> GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0x28FFFFFF, 0x0AFFFFFF)
            ).apply {
                cornerRadius = 32f * density
                setStroke((1f * density).roundToInt(), 0x44FFFFFF)
            }
        }

        binding.introEmbossPedestal.apply {
            visibility = View.VISIBLE
            background = pedestalDrawable
            alpha = 0f
            scaleX = 0.86f
            scaleY = 0.86f
        }

        binding.introLogoGroup.apply {
            alpha = 1f
            scaleX = 0.92f
            scaleY = 0.92f
            translationY = 4f * density
        }
        binding.introLogoImage.apply {
            alpha = 0.65f
            scaleX = 0.84f
            scaleY = 0.84f
        }

        val primaryInk = if (isLight) LIGHT_INK_PRIMARY else Color.WHITE
        val syncAccent = if (isLight) {
            ContextCompat.getColor(context, com.edusync.core.designsystem.R.color.edusync_accent)
        } else {
            Neumorph2Tokens.CYAN_BRIGHT
        }

        binding.introStaggerContainer.visibility = View.VISIBLE
        staggerLetters.forEachIndexed { idx, tv ->
            tv.setTextColor(if (idx < 3) primaryInk else syncAccent)
            tv.alpha = 0f
            tv.translationY = 22f * density
            tv.scaleX = 0.85f
            tv.scaleY = 0.85f
        }
        binding.introAccentBar.apply {
            pivotX = 0f
            scaleX = 0f
            alpha = 0.45f
        }

        // 1. Logo pedestal smoothly "pops out" (extrudes) from the flat theme canvas
        binding.introEmbossPedestal.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(580L)
            .setInterpolator(DecelerateInterpolator(2.0f))
            .start()

        binding.introLogoImage.animate()
            .alpha(1f)
            .scaleX(0.88f)
            .scaleY(0.88f)
            .setDuration(540L)
            .setInterpolator(OvershootInterpolator(1.25f))
            .start()

        binding.introLogoGroup.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(-40f * density)
            .setDuration(620L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        // 2. "E d u S y n c" 35ms letter-by-letter staggered spring rise
        staggerLetters.forEachIndexed { idx, tv ->
            tv.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(440L + idx * 35L)
                .setDuration(360L)
                .setInterpolator(OvershootInterpolator(1.35f))
                .start()
        }

        // 3. Thin cyan-to-violet glowing light bar draws smoothly left-to-right
        binding.introAccentBar.animate()
            .scaleX(1f)
            .alpha(1f)
            .setStartDelay(820L)
            .setDuration(460L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()
    }

    // -------------------------------------------------------------------------
    // VARIANT 4: Minimalist Vector Trace + Shimmer (Ultra-Light)
    // -------------------------------------------------------------------------
    private fun playMinimalistVectorTraceShimmer() {
        setBackgroundColor(if (ThemeManager.isPureBlackLiquidGlass(context)) Color.BLACK else INTRO_BG_DARK)
        applyDarkSpinnerTheme()

        // Reset AVD drawable cleanly so trimPathEnd starts from 0 every time
        binding.introLogoTraceView.apply {
            setImageResource(R.drawable.avd_edusync_logo_trace)
            visibility = View.VISIBLE
            alpha = 1f
        }
        binding.introLogoImage.apply {
            visibility = View.VISIBLE
            alpha = 0f
            scaleX = 0.96f
            scaleY = 0.96f
        }
        binding.introNameMaskContainer.visibility = View.VISIBLE
        binding.introAppNameText.apply {
            alpha = 0f
            translationY = 44f * density
            letterSpacing = -0.02f
        }
        binding.introNameShimmer.apply {
            visibility = View.VISIBLE
            alpha = 0f
            translationX = -95f * density
        }

        // 1. Start Pure XML AnimatedVectorDrawable trimPath trace
        (binding.introLogoTraceView.drawable as? Animatable)?.start()

        // 2. Fade in the full liquid-chrome emblem as the outline trace completes
        binding.introLogoImage.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(520L)
            .setDuration(440L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        binding.introLogoTraceView.animate()
            .alpha(0f)
            .setStartDelay(680L)
            .setDuration(320L)
            .start()

        // 3. Gently lift logo and clip-reveal "EduSync" from bottom-to-top
        binding.introLogoGroup.animate()
            .translationY(-34f * density)
            .setStartDelay(560L)
            .setDuration(440L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        binding.introAppNameText.animate()
            .translationY(0f)
            .alpha(1f)
            .setStartDelay(660L)
            .setDuration(420L)
            .setInterpolator(DecelerateInterpolator(2.1f))
            .start()

        // 4. Single crisp silver light sweep across "EduSync"
        trackAnimator(
            ObjectAnimator.ofFloat(binding.introNameShimmer, View.TRANSLATION_X, -95f * density, 165f * density).apply {
                startDelay = 980L
                duration = 520L
                interpolator = AccelerateDecelerateInterpolator()
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationStart(animation: Animator) {
                        binding.introNameShimmer.alpha = 0.78f
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        binding.introNameShimmer.alpha = 0f
                    }
                })
                start()
            }
        )
    }

    private fun applyThemeBackdropForEmboss(): Boolean {
        return when (ThemeManager.getUiStyle(context)) {
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> {
                setBackgroundColor(CeramicLight.CANVAS)
                binding.introSpinner.setIndicatorColor(LIGHT_INK_PRIMARY)
                binding.introSpinner.trackColor = 0x24181C24
                binding.introTaglineText.setTextColor(0xFF5A657A.toInt())
                true
            }
            ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> {
                setBackgroundColor(Neumorph2Tokens.CANVAS)
                applyDarkSpinnerTheme()
                false
            }
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> {
                setBackgroundColor(ObsidianDark.CANVAS)
                applyDarkSpinnerTheme()
                false
            }
            ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> {
                setBackgroundColor(Color.BLACK)
                applyDarkSpinnerTheme()
                false
            }
            ThemeManager.UiStyle.LIQUID_GLASS -> {
                setBackgroundColor(INTRO_BG_DARK)
                applyDarkSpinnerTheme()
                false
            }
        }
    }

    private fun applyDarkSpinnerTheme() {
        binding.introSpinner.setIndicatorColor(Color.WHITE)
        binding.introSpinner.trackColor = TRACK_COLOR_WHITE_22
    }

    private fun applyCyanVioletTextShader(tv: TextView) {
        val w = tv.measuredWidth.toFloat().coerceAtLeast(64f * density)
        tv.paint.shader = LinearGradient(
            0f, 0f, w, tv.textSize,
            intArrayOf(
                Neumorph2Tokens.CYAN_ELECTRIC,
                Neumorph2Tokens.CYAN_BRIGHT,
                Neumorph2Tokens.NEON_VIOLET
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        tv.invalidate()
    }

    private fun updateResponsiveSpinnerMetrics(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val minDimPx = min(w, h).toFloat()
        val spinnerPx = (minDimPx * 0.068f)
            .coerceIn(22f * density, 30f * density)
            .roundToInt()
        val bottomPadPx = (h * 0.085f)
            .coerceIn(48f * density, 88f * density)
            .roundToInt()

        if (binding.introSpinner.indicatorSize != spinnerPx) {
            binding.introSpinner.indicatorSize = spinnerPx
        }
        val lp = binding.introSpinner.layoutParams as? LayoutParams ?: return
        val targetBottom = navBottomInsetPx + bottomPadPx
        if (lp.bottomMargin != targetBottom) {
            lp.bottomMargin = targetBottom
            binding.introSpinner.layoutParams = lp
        }
    }

    private fun scheduleExitIfReady() {
        if (isFadingOut) return
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingHoldMs = (minDisplayMs - elapsedMs).coerceAtLeast(0L)
        removeCallbacks(fadeOutRunnable)
        if (remainingHoldMs > 0L) {
            postDelayed(fadeOutRunnable, remainingHoldMs)
        } else {
            performExitTransition()
        }
    }

    private fun performExitTransition() {
        if (isFadingOut) return
        isFadingOut = true

        val zoomExit = !isReduceMotionEnabled() && (
            activeVariant == IntroVariant.IOS_KEYNOTE_LIQUID ||
                activeVariant == IntroVariant.KINETIC_EDU_SYNC
            )

        val exitAnim = animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(FastOutSlowInInterpolator())
            .withLayer()
            .withEndAction {
                cancelActiveAnimations()
                visibility = View.GONE
                scaleX = 1f
                scaleY = 1f
                translationY = 0f
                onIntroFinished?.invoke()
                onIntroFinished = null
            }

        if (zoomExit) {
            exitAnim.scaleX(1.06f).scaleY(1.06f)
        } else if (!isReduceMotionEnabled() && activeVariant == IntroVariant.NEUMORPHIC_EMBOSS) {
            binding.introStage.animate()
                .translationY(-14f * density)
                .setDuration(FADE_OUT_MS)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }
        exitAnim.start()
    }

    private fun trackAnimator(animator: Animator) {
        activeAnimators.add(animator)
    }

    private fun scheduleRunnable(delayMs: Long, block: () -> Unit) {
        val r = Runnable {
            if (isAttachedToWindow && visibility == View.VISIBLE && !isFadingOut) {
                block()
            }
        }
        pendingRunnables.add(r)
        postDelayed(r, delayMs)
    }

    private fun cancelActiveAnimations() {
        removeCallbacks(fadeOutRunnable)
        for (i in 0 until pendingRunnables.size) {
            removeCallbacks(pendingRunnables[i])
        }
        pendingRunnables.clear()

        for (i in 0 until activeAnimators.size) {
            activeAnimators[i].cancel()
        }
        activeAnimators.clear()

        animate().cancel()
        binding.introStage.animate().cancel()
        binding.introSyncPulse.animate().cancel()
        binding.introEmbossPedestal.animate().cancel()
        binding.introLogoGroup.animate().cancel()
        binding.introLogoTraceView.animate().cancel()
        (binding.introLogoTraceView.drawable as? Animatable)?.stop()
        binding.introLogoImage.animate().cancel()
        binding.introLogoShimmer.animate().cancel()
        binding.introAppNameText.animate().cancel()
        binding.introNameShimmer.animate().cancel()
        binding.introKineticEdu.animate().cancel()
        binding.introKineticSync.animate().cancel()
        binding.introAccentBar.animate().cancel()
        binding.introTaglineText.animate().cancel()
        for (i in 0 until staggerLetters.size) {
            staggerLetters[i].animate().cancel()
        }
    }

    companion object {
        private const val PREFS_INTRO = "edusync_intro_prefs"
        private const val KEY_VARIANT_INDEX = "launch_variant_index"
        private const val INTRO_BG_DARK = 0xFF0A0A0C.toInt()
        private const val LIGHT_INK_PRIMARY = 0xFF181C24.toInt()
        private const val TAGLINE_DARK_COLOR = 0xFFB8C2D6.toInt()
        private const val TRACK_COLOR_WHITE_22 = 0x38FFFFFF
        private const val MIN_INTRO_DISPLAY_MS = 1650L
        private const val REDUCED_MOTION_HOLD_MS = 700L
        private const val FADE_OUT_MS = 320L
    }
}
