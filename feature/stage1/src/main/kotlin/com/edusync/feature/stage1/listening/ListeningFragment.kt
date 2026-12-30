package com.edusync.feature.stage1.listening

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.AudioWaveformView
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.Stage1McqQuestion
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentListeningBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Stage 1 Listening Exercise screen with:
 * - Explicit 5-state audio card state machine (GENERATING -> READY -> PLAYING -> PAUSED / COMPLETED_AUDIO -> ERROR)
 * - Real OpenAI.fm WAV playback with Pause/Resume/Replay/Duration (plus graceful device TTS fallback)
 * - Easy-to-read Result Summary Card with per-item review & collapsible View Transcript toggle
 * - Unmistakable race-safe New Exercise regeneration flow
 */
class ListeningFragment : Fragment() {

    private enum class AudioUiState {
        GENERATING, READY, PLAYING, PAUSED, COMPLETED_AUDIO, ERROR
    }

    private data class ReviewItem(
        val label: String,
        val prompt: String,
        val userAnswer: String,
        val correctAnswer: String,
        val isCorrect: Boolean
    )

    private var _binding: FragmentListeningBinding? = null
    private val binding get() = _binding!!

    private lateinit var audioPlayer: ListeningAudioPlayer
    private var currentMode: String = MODE_MCQ
    private var currentDifficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var currentScript: String = ""
    private var currentContext: String = ""
    private var audioState: AudioUiState = AudioUiState.GENERATING
    private var audioDurationMs: Long = 0L

    private var exerciseNumber: Int = 1
    private var loadGeneration: Int = 0
    private var activeLoadJob: Job? = null
    private var activeExplainJob: Job? = null
    private var isRegenerating: Boolean = false
    private var hasAnswered: Boolean = false
    private var skeletonAnimators: MutableList<ObjectAnimator> = mutableListOf()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListeningBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        currentMode = arguments?.getString(ARG_MODE) ?: MODE_MCQ
        currentDifficulty = arguments?.getString(ARG_DIFFICULTY)
            ?.let { raw -> runCatching { Stage1Difficulty.valueOf(raw) }.getOrNull() }
            ?: Stage1Difficulty.MEDIUM
        audioPlayer = ListeningAudioPlayer(requireContext())
        audioPlayer.setListener(object : ListeningAudioPlayer.Listener {
            override fun onProgress(elapsedMs: Long, totalMs: Long) {
                val b = _binding ?: return
                val safeTotal = totalMs.coerceAtLeast(1L)
                val pct = ((elapsedMs * 1000L) / safeTotal).toInt().coerceIn(0, 1000)
                b.pbAudioPlayback.progress = pct
                b.tvAudioElapsed.text = ListeningAudioPlayer.formatTime(elapsedMs)
                b.tvAudioTotal.text = ListeningAudioPlayer.formatTime(totalMs)
            }

            override fun onPlaybackStateChanged(isPlaying: Boolean, isPaused: Boolean, completed: Boolean) {
                if (_binding == null) return
                when {
                    isPlaying -> setAudioUiState(AudioUiState.PLAYING)
                    completed -> setAudioUiState(AudioUiState.COMPLETED_AUDIO)
                    isPaused -> setAudioUiState(AudioUiState.PAUSED)
                    else -> if (audioPlayer.hasAudioReady()) setAudioUiState(AudioUiState.READY)
                }
            }
        })

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackListening)
        bindModeHeaderIcon()
        updateDifficultyBadge()

        binding.btnDifficultyBadge.setOnClickListener {
            if (audioState == AudioUiState.GENERATING) return@setOnClickListener
            val picker = DifficultyPickerBottomSheet.newInstance(
                modeTitle(currentMode),
                useCleanLevelLabels = true
            )
            picker.onSelect = { diff ->
                if (diff != currentDifficulty || audioState == AudioUiState.ERROR) {
                    currentDifficulty = diff
                    updateDifficultyBadge()
                    startNewExercise(isFreshRegen = true)
                }
            }
            picker.show(parentFragmentManager, "listen_diff_$currentMode")
        }

        binding.btnPlayAudio.setOnClickListener { handlePrimaryAudioAction() }
        binding.btnSecondaryReplay.setOnClickListener {
            Haptics.nav(it, dragging = false)
            audioPlayer.replay()
        }
        PageMotionBlueprint.attachTactileScalePress(binding.btnPlayAudio)
        PageMotionBlueprint.attachTactileScalePress(binding.btnSecondaryReplay)

        startNewExercise(isFreshRegen = false)
    }

    private fun bindModeHeaderIcon() {
        val b = _binding ?: return
        val iconRes = when (currentMode) {
            MODE_FILL_BLANKS -> com.edusync.feature.stage1.R.drawable.ic_listen_fill_3d
            MODE_DIRECTIONS -> com.edusync.feature.stage1.R.drawable.ic_listen_directions_3d
            MODE_TONE_ANALYSIS -> com.edusync.feature.stage1.R.drawable.ic_listen_tone_3d
            else -> com.edusync.feature.stage1.R.drawable.ic_listen_mcq_3d
        }
        b.ivListeningModeIcon.setImageResource(iconRes)
        b.tvListeningModeHeader.text = modeTitle(currentMode)
        val density = resources.displayMetrics.density
        val radius = 11f * density
        val strokeColor = if (com.edusync.core.designsystem.ThemeManager.isLightNeumorphism(requireContext())) {
            0x240B1220
        } else {
            0x26FFFFFF
        }
        b.ivListeningModeIcon.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        b.ivListeningModeIcon.clipToOutline = true
        b.ivListeningModeIcon.foreground = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(0x00000000)
            setStroke((0.85f * density).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    private fun handlePrimaryAudioAction() {
        val v = binding.btnPlayAudio
        when (audioState) {
            AudioUiState.READY -> {
                Haptics.nav(v, dragging = false)
                binding.tvNewAudioReadyTag.visibility = View.GONE
                audioPlayer.playFromCurrent()
            }
            AudioUiState.PLAYING -> {
                Haptics.nav(v, dragging = false)
                audioPlayer.pause()
            }
            AudioUiState.PAUSED -> {
                Haptics.nav(v, dragging = false)
                audioPlayer.resume()
            }
            AudioUiState.COMPLETED_AUDIO -> {
                Haptics.nav(v, dragging = false)
                audioPlayer.replay()
            }
            AudioUiState.ERROR -> {
                Haptics.confirm(v)
                startNewExercise(isFreshRegen = isRegenerating)
            }
            AudioUiState.GENERATING -> Unit
        }
    }

    private fun updateDifficultyBadge() {
        val label = if (currentDifficulty == Stage1Difficulty.MEDIUM) "Normal" else currentDifficulty.label
        binding.btnDifficultyBadge.text = "$label ▾"
    }

    private fun startNewExercise(isFreshRegen: Boolean) {
        activeLoadJob?.cancel()
        activeExplainJob?.cancel()
        audioPlayer.stopAndReset()

        if (isFreshRegen) {
            exerciseNumber += 1
        }
        isRegenerating = isFreshRegen
        hasAnswered = false
        currentScript = ""
        currentContext = ""
        audioDurationMs = 0L

        val gen = ++loadGeneration
        binding.tvExerciseCounter.text = "Exercise $exerciseNumber"
        binding.tvNewAudioReadyTag.visibility = View.GONE
        binding.listeningDynamicContent.removeAllViews()
        binding.listeningDynamicContent.visibility = View.GONE
        binding.listeningResultContainer.removeAllViews()
        binding.listeningResultContainer.visibility = View.GONE
        binding.tvStepGuide.visibility = View.GONE
        binding.tvListenContext.visibility = View.GONE
        binding.pbAudioPlayback.progress = 0
        binding.tvAudioElapsed.text = "0:00"
        binding.tvAudioTotal.text = "0:00"
        binding.btnDifficultyBadge.isEnabled = false
        binding.btnDifficultyBadge.alpha = 0.5f

        if (isFreshRegen) {
            binding.scrollListening.post {
                _binding?.scrollListening?.smoothScrollTo(0, 0)
            }
        }

        setAudioUiState(AudioUiState.GENERATING, phaseTitle = if (isFreshRegen) {
            "Generating new exercise & voice..."
        } else {
            "Creating your exercise..."
        })
        showSkeletons()

        activeLoadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (currentMode) {
                    MODE_MCQ -> {
                        val (script, qs) = Stage1AiHarness.generateListeningMcq(currentDifficulty)
                        if (!isActiveRequest(gen)) return@launch
                        currentScript = script
                        updateGeneratingPhase(isFreshRegen, "Generating voice audio...")
                        val audioRes = audioPlayer.prepare(script, gen)
                        if (!isActiveRequest(gen)) return@launch
                        val dur = audioRes.getOrElse {
                            setAudioUiState(AudioUiState.ERROR)
                            hideSkeletons()
                            return@launch
                        }
                        audioDurationMs = dur
                        hideSkeletons()
                        renderMcqs(qs)
                    }
                    MODE_FILL_BLANKS -> {
                        val item = Stage1AiHarness.generateListeningGapFill(currentDifficulty)
                        if (!isActiveRequest(gen)) return@launch
                        currentScript = item.audioScript
                        updateGeneratingPhase(isFreshRegen, "Generating voice audio...")
                        val audioRes = audioPlayer.prepare(item.audioScript, gen)
                        if (!isActiveRequest(gen)) return@launch
                        val dur = audioRes.getOrElse {
                            setAudioUiState(AudioUiState.ERROR)
                            hideSkeletons()
                            return@launch
                        }
                        audioDurationMs = dur
                        hideSkeletons()
                        renderGapFill(item.sentenceWithBlank, item.missingWord)
                    }
                    MODE_DIRECTIONS -> {
                        val item = Stage1AiHarness.generateListeningDirection(currentDifficulty)
                        if (!isActiveRequest(gen)) return@launch
                        currentScript = item.audioScript
                        updateGeneratingPhase(isFreshRegen, "Generating voice audio...")
                        val audioRes = audioPlayer.prepare(item.audioScript, gen)
                        if (!isActiveRequest(gen)) return@launch
                        val dur = audioRes.getOrElse {
                            setAudioUiState(AudioUiState.ERROR)
                            hideSkeletons()
                            return@launch
                        }
                        audioDurationMs = dur
                        hideSkeletons()
                        renderDirectionsPad(item.expectedMoves)
                    }
                    MODE_TONE_ANALYSIS -> {
                        val item = Stage1AiHarness.generateListeningTone(currentDifficulty)
                        if (!isActiveRequest(gen)) return@launch
                        currentScript = item.audioScript
                        currentContext = item.speakerContext
                        updateGeneratingPhase(isFreshRegen, "Generating voice audio...")
                        val audioRes = audioPlayer.prepare(item.audioScript, gen)
                        if (!isActiveRequest(gen)) return@launch
                        val dur = audioRes.getOrElse {
                            setAudioUiState(AudioUiState.ERROR)
                            hideSkeletons()
                            return@launch
                        }
                        audioDurationMs = dur
                        hideSkeletons()
                        binding.tvListenContext.text = "Context: ${item.speakerContext}"
                        binding.tvListenContext.visibility = View.VISIBLE
                        renderMcqs(
                            listOf(
                                Stage1McqQuestion(
                                    id = item.id,
                                    question = "Identify the speaker's tone:",
                                    options = item.options,
                                    correctIndex = item.correctIndex
                                )
                            )
                        )
                    }
                }

                if (!isActiveRequest(gen)) return@launch
                binding.tvAudioTotal.text = ListeningAudioPlayer.formatTime(audioDurationMs)
                binding.tvAudioDuration.text = ListeningAudioPlayer.formatTime(audioDurationMs)
                binding.btnDifficultyBadge.isEnabled = true
                binding.btnDifficultyBadge.alpha = 1f
                if (isFreshRegen) {
                    binding.tvNewAudioReadyTag.visibility = View.VISIBLE
                }
                binding.listeningDynamicContent.alpha = 0f
                binding.listeningDynamicContent.visibility = View.VISIBLE
                binding.listeningDynamicContent.animate().alpha(1f).setDuration(220L).start()
                applyDynamicAppearance(binding.listeningDynamicContent)
                setAudioUiState(AudioUiState.READY)
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Cancelled cleanly by New Exercise / back navigation
            } catch (_: Throwable) {
                if (isActiveRequest(gen)) {
                    hideSkeletons()
                    binding.btnDifficultyBadge.isEnabled = true
                    binding.btnDifficultyBadge.alpha = 1f
                    setAudioUiState(AudioUiState.ERROR)
                }
            }
        }
    }

    private fun updateGeneratingPhase(isFreshRegen: Boolean, defaultLabel: String) {
        val b = _binding ?: return
        b.tvAudioStatusTitle.text = if (isFreshRegen) {
            "Generating new exercise & voice..."
        } else {
            defaultLabel
        }
    }

    private fun isActiveRequest(gen: Int): Boolean =
        _binding != null && isAdded && gen == loadGeneration

    private fun setAudioUiState(state: AudioUiState, phaseTitle: String? = null) {
        val b = _binding ?: return
        audioState = state
        when (state) {
            AudioUiState.GENERATING -> {
                b.pbAudioStatusSpinner.visibility = View.VISIBLE
                b.tvAudioStatusTitle.text = phaseTitle ?: "Creating your exercise..."
                b.tvAudioStatusHelper.text = if (isRegenerating) {
                    "Previous audio cleared. Preparing a fresh clip."
                } else {
                    "Please wait — playback will unlock automatically."
                }
                b.tvAudioStatusHelper.visibility = View.VISIBLE
                b.tvAudioDuration.visibility = View.GONE
                b.playbackProgressGroup.visibility = View.GONE
                b.pillPreparingAudio.visibility = View.VISIBLE
                b.tvPreparingAudioLabel.text = if (isRegenerating) "Preparing New Audio..." else "Preparing Audio..."
                b.btnPlayAudio.visibility = View.GONE
                b.btnSecondaryReplay.visibility = View.GONE
                b.tvStepGuide.visibility = View.GONE
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.LOADING)
            }
            AudioUiState.READY -> {
                b.pbAudioStatusSpinner.visibility = View.GONE
                b.tvAudioStatusTitle.text = "Audio ready"
                b.tvAudioStatusHelper.visibility = View.GONE
                b.tvAudioDuration.visibility = if (audioDurationMs > 0L) View.VISIBLE else View.GONE
                b.playbackProgressGroup.visibility = View.GONE
                b.pillPreparingAudio.visibility = View.GONE
                b.btnPlayAudio.visibility = View.VISIBLE
                b.btnPlayAudio.text = "▶  Tap to Play Audio"
                b.btnSecondaryReplay.visibility = View.GONE
                b.tvStepGuide.text = "Step 1: Listen  •  Step 2: Answer below"
                b.tvStepGuide.visibility = if (hasAnswered) View.GONE else View.VISIBLE
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.READY)
            }
            AudioUiState.PLAYING -> {
                b.pbAudioStatusSpinner.visibility = View.GONE
                b.tvAudioStatusTitle.text = "Playing audio..."
                b.tvAudioStatusHelper.visibility = View.GONE
                b.tvAudioDuration.visibility = View.GONE
                b.playbackProgressGroup.visibility = View.VISIBLE
                b.pillPreparingAudio.visibility = View.GONE
                b.btnPlayAudio.visibility = View.VISIBLE
                b.btnPlayAudio.text = "❚❚  Pause Audio"
                b.btnSecondaryReplay.visibility = View.GONE
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.PLAYING)
            }
            AudioUiState.PAUSED -> {
                b.pbAudioStatusSpinner.visibility = View.GONE
                b.tvAudioStatusTitle.text = "Paused"
                b.tvAudioStatusHelper.visibility = View.GONE
                b.tvAudioDuration.visibility = View.GONE
                b.playbackProgressGroup.visibility = View.VISIBLE
                b.pillPreparingAudio.visibility = View.GONE
                b.btnPlayAudio.visibility = View.VISIBLE
                b.btnPlayAudio.text = "▶  Resume Audio"
                b.btnSecondaryReplay.visibility = View.VISIBLE
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.PAUSED)
            }
            AudioUiState.COMPLETED_AUDIO -> {
                b.pbAudioStatusSpinner.visibility = View.GONE
                b.tvAudioStatusTitle.text = "Finished listening"
                b.tvAudioStatusHelper.text = when (currentMode) {
                    MODE_FILL_BLANKS -> "Fill in your answer below"
                    MODE_DIRECTIONS -> "Tap the route arrows below"
                    else -> "Now select your answer below"
                }
                b.tvAudioStatusHelper.visibility = if (hasAnswered) View.GONE else View.VISIBLE
                b.tvAudioDuration.visibility = if (audioDurationMs > 0L) View.VISIBLE else View.GONE
                b.playbackProgressGroup.visibility = View.VISIBLE
                b.pillPreparingAudio.visibility = View.GONE
                b.btnPlayAudio.visibility = View.VISIBLE
                b.btnPlayAudio.text = "↻  Replay Audio"
                b.btnSecondaryReplay.visibility = View.GONE
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.READY)
            }
            AudioUiState.ERROR -> {
                b.pbAudioStatusSpinner.visibility = View.GONE
                b.tvAudioStatusTitle.text = "Couldn't generate audio"
                b.tvAudioStatusHelper.text = "Couldn't generate audio. Check your connection and try again."
                b.tvAudioStatusHelper.visibility = View.VISIBLE
                b.tvAudioDuration.visibility = View.GONE
                b.playbackProgressGroup.visibility = View.GONE
                b.pillPreparingAudio.visibility = View.GONE
                b.btnPlayAudio.visibility = View.VISIBLE
                b.btnPlayAudio.text = "Retry"
                b.btnSecondaryReplay.visibility = View.GONE
                b.tvStepGuide.visibility = View.GONE
                b.btnDifficultyBadge.isEnabled = true
                b.btnDifficultyBadge.alpha = 1f
                b.listeningWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
            }
        }
    }

    private fun showSkeletons() {
        val b = _binding ?: return
        val ctx = context ?: return
        hideSkeletons()
        val d = resources.displayMetrics.density
        val count = when (currentMode) {
            MODE_MCQ -> 2
            else -> 1
        }
        val heightDp = when (currentMode) {
            MODE_MCQ -> 128
            MODE_TONE_ANALYSIS -> 148
            MODE_DIRECTIONS -> 112
            else -> 104
        }
        b.listeningSkeletonContainer.visibility = View.VISIBLE
        repeat(count) {
            val box = View(ctx).apply {
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                alpha = 0.45f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (heightDp * d).toInt()
                ).apply { bottomMargin = (10 * d).toInt() }
            }
            b.listeningSkeletonContainer.addView(box)
            val anim = ObjectAnimator.ofFloat(box, View.ALPHA, 0.28f, 0.65f).apply {
                duration = 850L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            skeletonAnimators.add(anim)
        }
    }

    private fun hideSkeletons() {
        skeletonAnimators.forEach { it.cancel() }
        skeletonAnimators.clear()
        _binding?.listeningSkeletonContainer?.let {
            it.removeAllViews()
            it.visibility = View.GONE
        }
    }

    private fun applyDynamicAppearance(container: View) {
        container.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    private fun renderMcqs(questions: List<Stage1McqQuestion>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val picks = mutableMapOf<String, Int>()
        val radioButtons = mutableListOf<RadioButton>()

        questions.forEachIndexed { idx, q ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = "${idx + 1}. ${q.question}"
                textSize = 14.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
            })
            val rg = RadioGroup(ctx).apply {
                setPadding(0, (6 * density).toInt(), 0, 0)
            }
            q.options.forEachIndexed { oIdx, opt ->
                val rb = RadioButton(ctx).apply {
                    text = opt
                    textSize = 13.5f
                    setTextColor(onSurface)
                    setOnClickListener { picks[q.id] = oIdx }
                }
                radioButtons.add(rb)
                rg.addView(rb)
            }
            card.addView(rg)
            binding.listeningDynamicContent.addView(card)
        }

        val btnCheck = Button(ctx).apply {
            text = "Check Answer"
            isAllCaps = false
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply { topMargin = (6 * density).toInt() }
            setOnClickListener {
                if (hasAnswered) return@setOnClickListener
                if (picks.size < questions.size) {
                    GlassToast.show(ctx, "Please select an answer for every question")
                    return@setOnClickListener
                }
                Haptics.confirm(it)
                hasAnswered = true
                radioButtons.forEach { rb -> rb.isEnabled = false }
                visibility = View.GONE
                binding.tvStepGuide.visibility = View.GONE

                val score = questions.count { picks[it.id] == it.correctIndex }
                val xp = 25 + score * 15
                Stage1Repository.recordStage1Completion(currentDifficulty, xp, 10)

                val reviews = questions.mapIndexed { idx, q ->
                    val picked = picks[q.id]?.let { o -> q.options.getOrNull(o) } ?: "Not answered"
                    val correct = q.options.getOrNull(q.correctIndex).orEmpty()
                    ReviewItem(
                        label = "Q${idx + 1}",
                        prompt = q.question,
                        userAnswer = picked,
                        correctAnswer = correct,
                        isCorrect = picks[q.id] == q.correctIndex
                    )
                }

                val tvAiNote = showResultSummaryCard(
                    score = score,
                    total = questions.size,
                    xpEarned = xp,
                    reviews = reviews,
                    showAiExplanationSlot = true
                )

                val accentColor = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
                activeExplainJob?.cancel()
                activeExplainJob = viewLifecycleOwner.lifecycleScope.launch {
                    val explanation = Stage1AiHarness.explainMcqMistakesStream(
                        moduleName = "Listening",
                        passageOrScript = currentScript,
                        questions = questions,
                        selectedIndices = picks
                    ) { live ->
                        if (_binding != null && tvAiNote != null) {
                            tvAiNote.text = MarkdownFormatter.format(live, accentColor)
                        }
                    }
                    if (_binding != null && tvAiNote != null) {
                        tvAiNote.text = MarkdownFormatter.format(explanation, accentColor)
                    }
                }
            }
        }
        binding.listeningDynamicContent.addView(btnCheck)
    }

    private fun renderGapFill(sentence: String, answer: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = sentence
            textSize = 15f
            setLineSpacing(4f * density, 1f)
            setTextColor(onSurface)
        })
        val et = EditText(ctx).apply {
            hint = "Type the missing word..."
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * density).toInt() }
        }
        val btnCheck = Button(ctx).apply {
            text = "Check Answer"
            isAllCaps = false
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply { topMargin = (12 * density).toInt() }
            setOnClickListener {
                if (hasAnswered) return@setOnClickListener
                val input = et.text?.toString()?.trim().orEmpty()
                if (input.isEmpty()) {
                    GlassToast.show(ctx, "Type the missing word first")
                    return@setOnClickListener
                }
                Haptics.confirm(it)
                hasAnswered = true
                et.isEnabled = false
                visibility = View.GONE
                binding.tvStepGuide.visibility = View.GONE

                val correct = input.equals(answer, ignoreCase = true)
                val xp = if (correct) 35 else 10
                Stage1Repository.recordStage1Completion(currentDifficulty, xp, if (correct) 15 else 5)

                showResultSummaryCard(
                    score = if (correct) 1 else 0,
                    total = 1,
                    xpEarned = xp,
                    reviews = listOf(
                        ReviewItem(
                            label = "Blank 1",
                            prompt = sentence,
                            userAnswer = input,
                            correctAnswer = answer,
                            isCorrect = correct
                        )
                    ),
                    showAiExplanationSlot = false
                )
            }
        }
        card.addView(et)
        binding.listeningDynamicContent.addView(card)
        binding.listeningDynamicContent.addView(btnCheck)
    }

    private fun renderDirectionsPad(expectedMoves: List<String>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val moves = mutableListOf<String>()
        val arrowButtons = mutableListOf<Button>()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        val tvMoves = TextView(ctx).apply {
            text = "Your Route: Tap arrows below"
            textSize = 14f
            setTextColor(onSurface)
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        card.addView(tvMoves)

        val arrowsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("UP" to "↑ N", "DOWN" to "↓ S", "LEFT" to "← W", "RIGHT" to "→ E").forEach { (dir, label) ->
            val btn = Button(ctx).apply {
                text = label
                isAllCaps = false
                setTextColor(onSurface)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(0, (44 * density).toInt(), 1f).apply {
                    marginEnd = (4 * density).toInt()
                }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    moves.add(dir)
                    tvMoves.text = "Your Route: ${formatMoves(moves)}"
                }
            }
            arrowButtons.add(btn)
            arrowsRow.addView(btn)
        }
        card.addView(arrowsRow)

        val actionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (12 * density).toInt(), 0, 0)
        }
        val btnReset = Button(ctx).apply {
            text = "Reset"
            isAllCaps = false
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(0, (46 * density).toInt(), 1f).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener {
                moves.clear()
                tvMoves.text = "Your Route: Tap arrows below"
            }
        }
        val btnCheck = Button(ctx).apply {
            text = "Check Answer"
            isAllCaps = false
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(0, (46 * density).toInt(), 1.5f)
            setOnClickListener {
                if (hasAnswered) return@setOnClickListener
                if (moves.isEmpty()) {
                    GlassToast.show(ctx, "Tap at least one direction arrow")
                    return@setOnClickListener
                }
                Haptics.confirm(it)
                hasAnswered = true
                arrowButtons.forEach { b -> b.isEnabled = false }
                actionRow.visibility = View.GONE
                binding.tvStepGuide.visibility = View.GONE

                val correct = moves == expectedMoves
                val xp = if (correct) 45 else 10
                Stage1Repository.recordStage1Completion(currentDifficulty, xp, if (correct) 20 else 5)

                showResultSummaryCard(
                    score = if (correct) 1 else 0,
                    total = 1,
                    xpEarned = xp,
                    reviews = listOf(
                        ReviewItem(
                            label = "Route",
                            prompt = "Follow the spoken directions (${expectedMoves.size} steps)",
                            userAnswer = formatMoves(moves),
                            correctAnswer = formatMoves(expectedMoves),
                            isCorrect = correct
                        )
                    ),
                    showAiExplanationSlot = false
                )
            }
        }
        actionRow.addView(btnReset)
        actionRow.addView(btnCheck)
        card.addView(actionRow)
        binding.listeningDynamicContent.addView(card)
    }

    private fun showResultSummaryCard(
        score: Int,
        total: Int,
        xpEarned: Int,
        reviews: List<ReviewItem>,
        showAiExplanationSlot: Boolean
    ): TextView? {
        val ctx = context ?: return null
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val greenColor = Color.parseColor("#22C55E")
        val amberColor = Color.parseColor("#F59E0B")
        val redColor = Color.parseColor("#EF4444")

        val allRight = score == total
        val outcomeColor = when {
            allRight -> greenColor
            score > 0 -> amberColor
            else -> redColor
        }
        val outcomeTitle = when {
            allRight && total == 1 -> "Correct!"
            allRight -> "$score / $total Correct!"
            score > 0 -> "$score / $total Correct"
            else -> "Keep Practicing"
        }

        val container = binding.listeningResultContainer
        container.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
        }

        // Outcome Header Row + XP Pill
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(ctx).apply {
            text = outcomeTitle
            textSize = 19f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(outcomeColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(ctx).apply {
            text = "+$xpEarned XP"
            textSize = 12f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
        })
        card.addView(header)

        // Divider
        card.addView(View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * d).toInt().coerceAtLeast(1)
            ).apply {
                topMargin = (14 * d).toInt()
                bottomMargin = (12 * d).toInt()
            }
        })

        // Per-Item Review List
        reviews.forEachIndexed { idx, item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = (12 * d).toInt()
                }
            }
            val topLine = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topLine.addView(TextView(ctx).apply {
                text = if (item.isCorrect) "✓" else "✗"
                textSize = 15f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (item.isCorrect) greenColor else redColor)
                setPadding(0, 0, (8 * d).toInt(), 0)
            })
            topLine.addView(TextView(ctx).apply {
                text = "${item.label}: ${item.prompt}"
                textSize = 13.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
                maxLines = 2
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(topLine)

            row.addView(TextView(ctx).apply {
                text = "Your answer: ${item.userAnswer}"
                textSize = 12.5f
                setTextColor(if (item.isCorrect) greenColor else redColor)
                setPadding((22 * d).toInt(), (4 * d).toInt(), 0, 0)
            })
            if (!item.isCorrect) {
                row.addView(TextView(ctx).apply {
                    text = "Correct answer: ${item.correctAnswer}"
                    textSize = 12.5f
                    typeface = displayFont
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(greenColor)
                    setPadding((22 * d).toInt(), (2 * d).toInt(), 0, 0)
                })
            }
            card.addView(row)
        }

        // Optional AI explanation block (MCQ & Tone Analysis)
        var tvAiNote: TextView? = null
        if (showAiExplanationSlot) {
            tvAiNote = TextView(ctx).apply {
                text = "Generating concise explanation..."
                textSize = 12.5f
                setLineSpacing(3f * d, 1f)
                setTextColor(secondary)
                setBackgroundResource(DesignR.drawable.bg_neu_inset)
                setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (14 * d).toInt() }
            }
            card.addView(tvAiNote)
        }

        // Collapsible "View Transcript" toggle (collapsed by default)
        val transcriptBody = TextView(ctx).apply {
            text = currentScript.ifBlank { "Transcript unavailable." }
            textSize = 13f
            setLineSpacing(4f * d, 1f)
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * d).toInt() }
        }
        val transcriptToggle = TextView(ctx).apply {
            text = "View Transcript  ▾"
            textSize = 12.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding((4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                val expand = transcriptBody.visibility != View.VISIBLE
                transcriptBody.visibility = if (expand) View.VISIBLE else View.GONE
                text = if (expand) "Hide Transcript  ▴" else "View Transcript  ▾"
            }
        }
        card.addView(transcriptToggle)
        card.addView(transcriptBody)

        container.addView(card)

        // Bottom Action Row: Replay Audio | New Exercise
        val bottomActions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * d).toInt() }
        }
        val btnReplayBottom = TextView(ctx).apply {
            text = "Replay Audio"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                binding.scrollListening.smoothScrollTo(0, 0)
                audioPlayer.replay()
            }
        }
        val btnNewExercise = TextView(ctx).apply {
            text = "New Exercise"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (48 * d).toInt(), 1.15f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.confirm(it)
                startNewExercise(isFreshRegen = true)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnReplayBottom)
        PageMotionBlueprint.attachTactileScalePress(btnNewExercise)
        bottomActions.addView(btnReplayBottom)
        bottomActions.addView(btnNewExercise)
        container.addView(bottomActions)

        container.alpha = 0f
        container.visibility = View.VISIBLE
        container.animate().alpha(1f).setDuration(240L).start()
        applyDynamicAppearance(container)
        return tvAiNote
    }

    private fun formatMoves(moves: List<String>): String = moves.joinToString(" → ") { dir ->
        when (dir) {
            "UP" -> "North"
            "DOWN" -> "South"
            "LEFT" -> "West"
            "RIGHT" -> "East"
            else -> dir
        }
    }

    private fun modeTitle(mode: String): String = when (mode) {
        MODE_MCQ -> "MCQ"
        MODE_FILL_BLANKS -> "Fill Blanks"
        MODE_DIRECTIONS -> "Directions"
        MODE_TONE_ANALYSIS -> "Tone Analysis"
        else -> "Listening"
    }

    override fun onDestroyView() {
        activeLoadJob?.cancel()
        activeExplainJob?.cancel()
        hideSkeletons()
        audioPlayer.release()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_listening_mode"
        const val ARG_DIFFICULTY = "arg_listening_difficulty"
        const val MODE_MCQ = "MCQ"
        const val MODE_FILL_BLANKS = "FILL_BLANKS"
        const val MODE_DIRECTIONS = "DIRECTIONS"
        const val MODE_TONE_ANALYSIS = "TONE_ANALYSIS"

        fun newInstance(mode: String, difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM) =
            ListeningFragment().apply {
                arguments = bundleOf(
                    ARG_MODE to mode,
                    ARG_DIFFICULTY to difficulty.name
                )
            }
    }
}
