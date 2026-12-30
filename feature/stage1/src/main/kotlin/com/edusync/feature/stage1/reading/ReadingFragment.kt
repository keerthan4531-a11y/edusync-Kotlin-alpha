package com.edusync.feature.stage1.reading

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentReadingBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Clean Stage 1 Reading Passage screen:
 * - Zero overlap: sticky header row + progress bar strictly ABOVE clipped ScrollView + pinned bottom slot
 * - Highlighted countdown timer per level: Easy = 120s (02:00), Normal = 60s (01:00), Hard = 30s (00:30)
 * - Auto-navigates to Quiz when countdown ends at 00:00
 * - Strict 10-second gate: "Ready ›" stays completely hidden from 0s–9s, unlocks at >= 10s so fast readers can proceed early
 */
class ReadingFragment : Fragment() {

    private var _binding: FragmentReadingBinding? = null
    private val binding get() = _binding!!

    private var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var totalLimitSeconds: Int = 60
    private var remainingSeconds: Int = 60
    private var elapsedSeconds: Int = 0
    private var challenge: ReadingChallenge? = null
    private var exerciseNumber: Int = 1
    private var requestGeneration: Int = 0
    private var isReadyUnlocked: Boolean = false
    private var isPassageLoaded: Boolean = false
    private var navigatedToQuiz: Boolean = false

    private var loadJob: Job? = null
    private var timerJob: Job? = null
    private val shimmerAnimators = mutableListOf<ObjectAnimator>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReadingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val diffName = arguments?.getString(ARG_DIFF) ?: Stage1Difficulty.MEDIUM.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)
        totalLimitSeconds = readingLimitSeconds(difficulty)

        // Hide redundant inline back button when MainActivity top bar already shows back
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackReading.visibility = View.GONE
        } else {
            binding.btnBackReading.visibility = View.VISIBLE
            binding.btnBackReading.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        binding.tvReadingLevelPill.text = difficultyLabel(difficulty)
        val levelIconRes = when (difficulty) {
            Stage1Difficulty.HARD -> com.edusync.feature.stage1.R.drawable.ic_read_hard_3d
            Stage1Difficulty.MEDIUM -> com.edusync.feature.stage1.R.drawable.ic_read_normal_3d
            else -> com.edusync.feature.stage1.R.drawable.ic_read_easy_3d
        }
        binding.ivReadingLevelIcon.setImageResource(levelIconRes)
        val iconDensity = resources.displayMetrics.density
        val iconRadius = 9f * iconDensity
        val iconStroke = if (com.edusync.core.designsystem.ThemeManager.isLightNeumorphism(requireContext())) {
            0x240B1220
        } else {
            0x26FFFFFF
        }
        binding.ivReadingLevelIcon.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, iconRadius)
            }
        }
        binding.ivReadingLevelIcon.clipToOutline = true
        binding.ivReadingLevelIcon.foreground = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = iconRadius
            setColor(0x00000000)
            setStroke((0.85f * iconDensity).toInt().coerceAtLeast(1), iconStroke)
        }
        PageMotionBlueprint.attachTactileScalePress(binding.btnReadyQuestions)
        PageMotionBlueprint.attachTactileScalePress(binding.btnRetryReading)

        binding.btnRetryReading.setOnClickListener {
            Haptics.confirm(it)
            startGeneration(isFreshRegen = exerciseNumber > 1)
        }

        binding.btnReadyQuestions.setOnClickListener {
            if (!isReadyUnlocked) return@setOnClickListener
            Haptics.confirm(it)
            openQuizPage()
        }

        parentFragmentManager.setFragmentResultListener(RESULT_NEW_EXERCISE, viewLifecycleOwner) { _, _ ->
            exerciseNumber += 1
            startGeneration(isFreshRegen = true)
        }

        val existing = challenge
        if (existing != null && isPassageLoaded && !navigatedToQuiz) {
            showPassageContent(existing, restartTimer = false)
            if (isReadyUnlocked) {
                revealReadyButton(animate = false)
            }
            startCountdownTimer()
        } else {
            navigatedToQuiz = false
            startGeneration(isFreshRegen = false)
        }
    }

    override fun onPause() {
        super.onPause()
        stopReadingTimer()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && isPassageLoaded && challenge != null && !navigatedToQuiz && remainingSeconds > 0) {
            startCountdownTimer()
        }
    }

    private fun openQuizPage() {
        val loaded = challenge ?: return
        if (!isAdded || _binding == null || navigatedToQuiz) return
        navigatedToQuiz = true
        stopReadingTimer()
        val timeSpent = elapsedSeconds.coerceIn(0, totalLimitSeconds)
        ReadingSessionBridge.activeChallenge = loaded
        ReadingSessionBridge.readingTimeSeconds = timeSpent
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, ReadingQuizFragment.newInstance(difficulty, timeSpent))
            .addToBackStack("reading_quiz")
            .commit()
    }

    private fun startGeneration(isFreshRegen: Boolean) {
        loadJob?.cancel()
        stopReadingTimer()

        val gen = ++requestGeneration
        challenge = null
        isPassageLoaded = false
        isReadyUnlocked = false
        navigatedToQuiz = false
        elapsedSeconds = 0
        remainingSeconds = totalLimitSeconds

        val levelName = difficultyLabel(difficulty)
        binding.tvReadingExerciseBadge.text = "Exercise $exerciseNumber"
        binding.tvReadingTimer.text = "--:--"
        applyTimerAccent(Color.parseColor("#38BDF8"))
        binding.pbReadingCountdownBar.progress = 1000

        binding.readingBottomSlot.visibility = View.GONE
        binding.btnReadyQuestions.visibility = View.GONE
        binding.readyCountdownGroup.visibility = View.GONE

        binding.readingContentGroup.visibility = View.GONE
        binding.readingErrorGroup.visibility = View.GONE
        binding.readingGeneratingGroup.visibility = View.VISIBLE
        binding.tvGeneratingTitle.text = if (isFreshRegen) {
            "Generating new $levelName passage..."
        } else {
            "Generating $levelName passage..."
        }
        binding.tvGeneratingHelper.text = if (isFreshRegen) {
            "Previous paragraph cleared. Creating a fresh exercise."
        } else {
            "Preparing your reading paragraph. Please wait."
        }

        binding.scrollReadingPassage.post { _binding?.scrollReadingPassage?.scrollTo(0, 0) }
        startShimmer()

        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val generated = Stage1AiHarness.generateReadingChallenge(difficulty)
                if (_binding == null || !isAdded || gen != requestGeneration) return@launch
                stopShimmer()
                challenge = generated
                isPassageLoaded = true
                showPassageContent(generated, restartTimer = true)
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Cancelled cleanly
            } catch (_: Throwable) {
                if (_binding != null && isAdded && gen == requestGeneration) {
                    stopShimmer()
                    binding.readingGeneratingGroup.visibility = View.GONE
                    binding.readingContentGroup.visibility = View.GONE
                    binding.readingBottomSlot.visibility = View.GONE
                    binding.readingErrorGroup.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun showPassageContent(loaded: ReadingChallenge, restartTimer: Boolean) {
        val b = _binding ?: return
        b.readingGeneratingGroup.visibility = View.GONE
        b.readingErrorGroup.visibility = View.GONE

        val cleanTitle = loaded.title
            .replace(Regex("\\s*\\((easy|medium|normal|hard)\\)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()
        b.tvPassageTitle.text = cleanTitle

        renderParagraphs(loaded.passage)

        b.readingContentGroup.alpha = 0f
        b.readingContentGroup.visibility = View.VISIBLE
        b.readingContentGroup.animate().alpha(1f).setDuration(240L).start()

        b.readingBottomSlot.visibility = View.GONE
        if (restartTimer) {
            elapsedSeconds = 0
            remainingSeconds = totalLimitSeconds
            isReadyUnlocked = false
            b.btnReadyQuestions.visibility = View.GONE
            b.readyCountdownGroup.visibility = View.GONE
            b.pbReadingCountdownBar.progress = 1000
            updateTimerVisuals()
            startCountdownTimer()
        } else {
            updateTimerVisuals()
            if (isReadyUnlocked) {
                revealReadyButton(animate = false)
            }
        }
    }

    private fun renderParagraphs(rawPassage: String) {
        val ctx = context ?: return
        val container = binding.passageParagraphsContainer
        container.removeAllViews()
        val d = resources.displayMetrics.density

        val isDark = ThemeManager.isDarkMode(ctx)
        val textColor = if (isDark) {
            Color.parseColor("#E2E8F0")
        } else {
            ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        }

        val paragraphs = rawPassage
            .replace("\r\n", "\n")
            .split(Regex("\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(rawPassage.trim()) }

        paragraphs.forEachIndexed { idx, para ->
            val tv = TextView(ctx).apply {
                text = para
                textSize = 15.5f
                setTextColor(textColor)
                setLineSpacing(7f * d, 1f)
                gravity = Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = (12 * d).toInt()
                }
            }
            container.addView(tv)
        }
    }

    private fun startCountdownTimer() {
        stopReadingTimer()
        val startGen = requestGeneration
        timerJob = viewLifecycleOwner.lifecycleScope.launch {
            while (_binding != null && isAdded && startGen == requestGeneration && isPassageLoaded && !navigatedToQuiz) {
                updateTimerVisuals()

                if (elapsedSeconds >= READY_GATE_SECONDS && !isReadyUnlocked) {
                    revealReadyButton(animate = true)
                }

                if (remainingSeconds <= 0) {
                    openQuizPage()
                    break
                }

                delay(1000L)
                elapsedSeconds += 1
                remainingSeconds = (totalLimitSeconds - elapsedSeconds).coerceAtLeast(0)
            }
        }
    }

    private fun updateTimerVisuals() {
        val b = _binding ?: return
        b.tvReadingTimer.text = formatMmSs(remainingSeconds)
        val pct = if (totalLimitSeconds > 0) {
            (remainingSeconds * 1000) / totalLimitSeconds
        } else 0
        b.pbReadingCountdownBar.progress = pct.coerceIn(0, 1000)

        val accentColor = when {
            remainingSeconds <= 5 -> Color.parseColor("#EF4444")
            remainingSeconds <= 15 -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#38BDF8")
        }
        applyTimerAccent(accentColor)
    }

    private fun applyTimerAccent(color: Int) {
        val b = _binding ?: return
        val d = resources.displayMetrics.density
        b.tvReadingTimer.setTextColor(color)
        b.ivTimerIcon.imageTintList = ColorStateList.valueOf(color)
        b.pbReadingCountdownBar.progressTintList = ColorStateList.valueOf(color)
        val fillColor = Color.argb(42, Color.red(color), Color.green(color), Color.blue(color))
        b.readingTimerPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * d
            setColor(fillColor)
            setStroke((1.5f * d).toInt().coerceAtLeast(2), color)
        }
    }

    private fun revealReadyButton(animate: Boolean) {
        val b = _binding ?: return
        isReadyUnlocked = true
        b.readyCountdownGroup.visibility = View.GONE
        b.readingBottomSlot.visibility = View.VISIBLE
        b.btnReadyQuestions.visibility = View.VISIBLE
        if (animate) {
            b.btnReadyQuestions.alpha = 0f
            b.btnReadyQuestions.translationY = 12f
            b.btnReadyQuestions.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260L)
                .start()
        } else {
            b.btnReadyQuestions.alpha = 1f
            b.btnReadyQuestions.translationY = 0f
        }
    }

    private fun stopReadingTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun startShimmer() {
        stopShimmer()
        val container = binding.shimmerSkeletonLines
        for (i in 0 until container.childCount) {
            val line = container.getChildAt(i)
            val anim = ObjectAnimator.ofFloat(line, View.ALPHA, 0.30f, 0.85f).apply {
                duration = 900L
                startDelay = (i * 70L)
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            shimmerAnimators.add(anim)
        }
    }

    private fun stopShimmer() {
        shimmerAnimators.forEach { it.cancel() }
        shimmerAnimators.clear()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        stopReadingTimer()
        stopShimmer()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_DIFF = "arg_diff"
        const val RESULT_NEW_EXERCISE = "reading_new_exercise"
        private const val READY_GATE_SECONDS = 10

        fun readingLimitSeconds(difficulty: Stage1Difficulty): Int = when (difficulty) {
            Stage1Difficulty.EASY -> 120
            Stage1Difficulty.MEDIUM -> 60
            Stage1Difficulty.HARD -> 30
        }

        fun newInstance(difficulty: Stage1Difficulty) = ReadingFragment().apply {
            arguments = bundleOf(ARG_DIFF to difficulty.name)
        }

        fun difficultyLabel(difficulty: Stage1Difficulty): String = when (difficulty) {
            Stage1Difficulty.EASY -> "Easy"
            Stage1Difficulty.MEDIUM -> "Normal"
            Stage1Difficulty.HARD -> "Hard"
        }

        fun formatMmSs(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
