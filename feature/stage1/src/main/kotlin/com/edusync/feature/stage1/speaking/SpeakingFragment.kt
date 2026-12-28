package com.edusync.feature.stage1.speaking

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.designsystem.AudioWaveformView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentSpeakingBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Step 3 of Stage 1 Speaking: clean Prompt Preview screen with shimmer skeleton,
 * stripped difficulty bracket prefixes, optional Preview Audio for Listen & Speak,
 * and prominent "Ready ›" handoff to the dedicated SpeakingPracticeFragment.
 */
class SpeakingFragment : Fragment() {

    private var _binding: FragmentSpeakingBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var isPreviewPlaying = false

    private var mode: String = MODE_SPEAK_IT
    private var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var exerciseNumber: Int = 1
    private var loadGeneration: Int = 0
    private var loadJob: Job? = null
    private val shimmerAnimators = mutableListOf<ObjectAnimator>()

    private var loadedPromptText: String = ""
    private var hasLoaded: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSpeakingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        mode = arguments?.getString(ARG_MODE) ?: MODE_SPEAK_IT
        val diffName = arguments?.getString(ARG_DIFF) ?: Stage1Difficulty.MEDIUM.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)

        val baseBottomPx = (132 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollSpeakingPrompt) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.updatePadding(bottom = baseBottomPx + nav)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackSpeaking.visibility = View.GONE
        } else {
            binding.btnBackSpeaking.visibility = View.VISIBLE
            binding.btnBackSpeaking.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        val levelLabel = difficultyLabel(difficulty)
        binding.tvSpeakLevelPill.text = levelLabel
        binding.tvSpeakCardDiffBadge.text = levelLabel
        binding.tvSpeakPromptHeaderLabel.text = promptHeaderLabel(mode)
        binding.tvSpeakPreviewCue.text = if (mode == MODE_PRACTICE) {
            "Review the topic, then tap Ready to start speaking."
        } else {
            "Review the phrase, then tap Ready to start speaking."
        }

        if (mode == MODE_SHADOWING) {
            speech = Stage1SpeechHelper(requireContext()).apply {
                setOnPlaybackStateListener { playing ->
                    if (_binding == null) return@setOnPlaybackStateListener
                    isPreviewPlaying = playing
                    updatePreviewButton()
                }
            }
        }

        PageMotionBlueprint.attachTactileScalePress(binding.btnSpeakReady)
        PageMotionBlueprint.attachTactileScalePress(binding.btnRetrySpeakPrompt)
        PageMotionBlueprint.attachTactileScalePress(binding.btnPreviewModelAudio)

        binding.btnRetrySpeakPrompt.setOnClickListener {
            Haptics.confirm(it)
            startGeneration(isFreshRegen = exerciseNumber > 1)
        }

        binding.btnPreviewModelAudio.setOnClickListener {
            val engine = speech ?: return@setOnClickListener
            if (!hasLoaded || loadedPromptText.isBlank()) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            if (isPreviewPlaying) {
                engine.stop()
            } else {
                engine.speak(loadedPromptText)
            }
        }

        binding.btnSpeakReady.setOnClickListener {
            if (!hasLoaded || loadedPromptText.isBlank()) return@setOnClickListener
            speech?.stop()
            Haptics.confirm(it)
            SpeakingSessionBridge.mode = mode
            SpeakingSessionBridge.difficulty = difficulty
            SpeakingSessionBridge.cleanPrompt = loadedPromptText
            val containerId = (requireView().parent as ViewGroup).id
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(containerId, SpeakingPracticeFragment.newInstance(mode, difficulty))
                .addToBackStack("speaking_practice")
                .commit()
        }

        parentFragmentManager.setFragmentResultListener(RESULT_NEW_EXERCISE, viewLifecycleOwner) { _, _ ->
            exerciseNumber += 1
            startGeneration(isFreshRegen = true)
        }

        if (hasLoaded && loadedPromptText.isNotBlank()) {
            renderLoadedPrompt()
        } else {
            startGeneration(isFreshRegen = false)
        }
    }

    private fun startGeneration(isFreshRegen: Boolean) {
        loadJob?.cancel()
        speech?.stop()
        isPreviewPlaying = false
        val gen = ++loadGeneration

        hasLoaded = false
        loadedPromptText = ""

        val levelName = difficultyLabel(difficulty)
        val modeName = modeTitle(mode)

        binding.tvSpeakExerciseBadge.text = "Exercise $exerciseNumber"
        binding.btnSpeakReady.visibility = View.GONE
        binding.speakPromptReadyGroup.visibility = View.GONE
        binding.speakErrorGroup.visibility = View.GONE
        binding.speakGeneratingGroup.visibility = View.VISIBLE
        binding.speakVoicePrepGroup.visibility = View.GONE
        binding.btnPreviewModelAudio.visibility = View.GONE
        binding.speakPrepWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)

        binding.tvSpeakGenTitle.text = if (isFreshRegen) {
            "Generating new $levelName prompt..."
        } else {
            "Generating $levelName prompt..."
        }
        binding.tvSpeakGenHelper.text = if (isFreshRegen) {
            "Previous attempt cleared. Preparing a fresh phrase."
        } else {
            "Preparing your $modeName activity. Please wait."
        }

        binding.scrollSpeakingPrompt.post { _binding?.scrollSpeakingPrompt?.scrollTo(0, 0) }
        startShimmer()

        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val raw = Stage1AiHarness.generateSpeakingSentence(mode, difficulty)
                if (!isActiveGen(gen)) return@launch
                val cleaned = stripBracketDifficultyPrefix(raw)
                if (cleaned.isBlank()) throw IllegalStateException("Empty prompt")
                loadedPromptText = cleaned
                stopShimmer()
                hasLoaded = true
                renderLoadedPrompt()
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } catch (_: Throwable) {
                if (isActiveGen(gen)) {
                    stopShimmer()
                    binding.speakGeneratingGroup.visibility = View.GONE
                    binding.speakPromptReadyGroup.visibility = View.GONE
                    binding.btnSpeakReady.visibility = View.GONE
                    binding.speakErrorGroup.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun renderLoadedPrompt() {
        val b = _binding ?: return
        val ctx = context ?: return
        b.speakGeneratingGroup.visibility = View.GONE
        b.speakErrorGroup.visibility = View.GONE

        val promptColor = if (ThemeManager.isDarkMode(ctx)) {
            Color.parseColor("#E2E8F0")
        } else {
            ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        }
        b.tvSpeakPreviewText.setTextColor(promptColor)
        b.tvSpeakPreviewText.text = loadedPromptText

        if (mode == MODE_SHADOWING) {
            val engine = speech
            if (engine != null && engine.isReady) {
                b.speakVoicePrepGroup.visibility = View.GONE
                b.speakPrepWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
                b.btnPreviewModelAudio.visibility = View.VISIBLE
                updatePreviewButton()
            } else {
                b.btnPreviewModelAudio.visibility = View.GONE
                b.speakVoicePrepGroup.visibility = View.VISIBLE
                b.speakPrepWaveform.setWaveMode(AudioWaveformView.WaveMode.LOADING)
                engine?.setOnReadyListener {
                    val cur = _binding ?: return@setOnReadyListener
                    cur.speakVoicePrepGroup.visibility = View.GONE
                    cur.speakPrepWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
                    cur.btnPreviewModelAudio.visibility = View.VISIBLE
                    updatePreviewButton()
                }
            }
        } else {
            b.speakVoicePrepGroup.visibility = View.GONE
            b.btnPreviewModelAudio.visibility = View.GONE
        }

        b.speakPromptReadyGroup.alpha = 0f
        b.speakPromptReadyGroup.visibility = View.VISIBLE
        b.speakPromptReadyGroup.animate().alpha(1f).setDuration(240L).start()

        b.btnSpeakReady.alpha = 0f
        b.btnSpeakReady.visibility = View.VISIBLE
        b.btnSpeakReady.animate().alpha(1f).setDuration(260L).start()
    }

    private fun updatePreviewButton() {
        val b = _binding ?: return
        if (isPreviewPlaying) {
            b.ivPreviewAudioIcon.setImageResource(DesignR.drawable.ic_stop_rounded)
            b.tvPreviewAudioLabel.text = "Stop Audio"
        } else {
            b.ivPreviewAudioIcon.setImageResource(DesignR.drawable.ic_volume_up_rounded)
            b.tvPreviewAudioLabel.text = "Preview Audio"
        }
    }

    private fun isActiveGen(gen: Int): Boolean =
        _binding != null && isAdded && gen == loadGeneration

    private fun startShimmer() {
        stopShimmer()
        val container = binding.speakShimmerLines
        for (i in 0 until container.childCount) {
            val line = container.getChildAt(i)
            val anim = ObjectAnimator.ofFloat(line, View.ALPHA, 0.30f, 0.85f).apply {
                duration = 900L
                startDelay = (i * 75L)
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
        stopShimmer()
        binding.speakPrepWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
        speech?.release()
        speech = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_speak_mode"
        const val ARG_DIFF = "arg_speak_diff"
        const val RESULT_NEW_EXERCISE = "speaking_new_exercise"
        const val MODE_SPEAK_IT = "speak_it"
        const val MODE_SHADOWING = "shadowing"
        const val MODE_PRACTICE = "practice"

        private val DIFF_PREFIX_REGEX = Regex("^\\s*\\[(easy|medium|normal|hard)\\]\\s*", RegexOption.IGNORE_CASE)

        fun stripBracketDifficultyPrefix(raw: String): String =
            raw.replace(DIFF_PREFIX_REGEX, "").trim()

        fun difficultyLabel(difficulty: Stage1Difficulty): String = when (difficulty) {
            Stage1Difficulty.EASY -> "Easy"
            Stage1Difficulty.MEDIUM -> "Normal"
            Stage1Difficulty.HARD -> "Hard"
        }

        fun modeTitle(mode: String): String = when (mode) {
            MODE_SHADOWING -> "Listen & Speak"
            MODE_PRACTICE -> "Practice"
            else -> "Speak It"
        }

        fun promptHeaderLabel(mode: String): String = when (mode) {
            MODE_SHADOWING -> "LISTEN & REPEAT"
            MODE_PRACTICE -> "SPEAKING TOPIC"
            else -> "TARGET PHRASE"
        }

        fun newInstance(mode: String, difficulty: Stage1Difficulty) = SpeakingFragment().apply {
            arguments = bundleOf(
                ARG_MODE to mode,
                ARG_DIFF to difficulty.name
            )
        }
    }
}
