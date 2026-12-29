package com.edusync.feature.stage1.speaking

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.AudioWaveformView
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.voice.EduSyncSpeechSession
import com.edusync.core.designsystem.voice.SpeechErrorHelper
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentSpeakingPracticeBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

internal object SpeakingSessionBridge {
    @Volatile var mode: String = SpeakingFragment.MODE_SPEAK_IT
    @Volatile var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    @Volatile var cleanPrompt: String = ""
}

/**
 * Step 4 & 5 of Stage 1 Speaking:
 * - Always-visible full cleaned prompt card at the top
 * - Explicit audio/recording state machine (IDLE / RECORDING / TRANSCRIBING / RECORDED)
 * - Real-time SpeechRecognizer waveform + timer + graceful RECORD_AUDIO permission fallback
 * - Speaker icon on Listen Model (zero music note)
 * - Inline Check Pronunciation pill inside ScrollView (zero bottom nav overlap!)
 * - Clear Result View with Target vs Spoken comparison, Try Again & New Exercise
 */
class SpeakingPracticeFragment : Fragment() {

    private enum class VoiceState { IDLE, RECORDING, TRANSCRIBING, RECORDED }

    private var _binding: FragmentSpeakingPracticeBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var speechSession: EduSyncSpeechSession? = null
    private var isModelPlaying = false
    private var voiceState: VoiceState = VoiceState.IDLE
    private var recordingDotAnim: ObjectAnimator? = null
    private var timerJob: Job? = null
    private var evalJob: Job? = null
    private var recordedSeconds = 0
    private var isEvaluating = false
    private var hasTranscriptFromMic = false

    private var mode: String = SpeakingFragment.MODE_SPEAK_IT
    private var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var targetPrompt: String = ""

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (_binding == null || !isAdded) return@registerForActivityResult
        if (granted) {
            binding.tvMicNotice.visibility = View.GONE
            startSpeechRecording()
        } else {
            binding.tvMicNotice.text = "Microphone permission denied — tap to open app permissions."
            binding.tvMicNotice.visibility = View.VISIBLE
            binding.tvMicNotice.setOnClickListener {
                context?.let { c -> SpeechErrorHelper.openAppPermissionSettings(c) }
            }
        }
    }

    private val speechFallbackLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (_binding == null || !isAdded) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            val best = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            if (best.isNotEmpty()) {
                hasTranscriptFromMic = true
                binding.tvMicNotice.visibility = View.GONE
                binding.etSpokenResponse.setText(best)
                applyVoiceState(VoiceState.RECORDED)
                return@registerForActivityResult
            }
        }
        applyVoiceState(if (hasTranscriptFromMic) VoiceState.RECORDED else VoiceState.IDLE)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSpeakingPracticeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        mode = arguments?.getString(ARG_MODE) ?: SpeakingSessionBridge.mode
        val diffName = arguments?.getString(ARG_DIFF) ?: SpeakingSessionBridge.difficulty.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)
        targetPrompt = SpeakingSessionBridge.cleanPrompt.ifBlank {
            Stage1Repository.speakingSentences.first()
        }

        // Dynamic bottom clearance for BOTH floating bottom nav bar AND soft keyboard
        val baseBottomPx = (136 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollSpeakPractice) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val bottom = if (ime > 0) ime + (24 * resources.displayMetrics.density).toInt() else baseBottomPx + nav
            v.updatePadding(bottom = bottom)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackSpeakPractice.visibility = View.GONE
        } else {
            binding.btnBackSpeakPractice.visibility = View.VISIBLE
            binding.btnBackSpeakPractice.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        // Always-visible prompt header card at top + highlighted top-right level badge
        binding.tvTopPromptLabel.text = SpeakingFragment.promptHeaderLabel(mode)
        styleTopRightLevelBadge(difficulty)
        val bodyColor = if (ThemeManager.isDarkMode(requireContext())) {
            Color.parseColor("#E2E8F0")
        } else {
            ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface)
        }
        binding.tvTopPromptBody.setTextColor(bodyColor)
        binding.tvTopPromptBody.text = targetPrompt
        binding.etSpokenResponse.setTextColor(bodyColor)
        binding.etSpokenResponse.keyListener = null
        binding.etSpokenResponse.isCursorVisible = false
        binding.etSpokenResponse.isFocusable = false
        binding.etSpokenResponse.isFocusableInTouchMode = false

        // Setup TTS model voice helper
        speech = Stage1SpeechHelper(requireContext()).apply {
            setOnReadyListener {
                if (_binding != null) updateListenModelButton()
            }
            setOnPlaybackStateListener { playing ->
                if (_binding == null) return@setOnPlaybackStateListener
                isModelPlaying = playing
                updateListenModelButton()
                if (voiceState != VoiceState.RECORDING) {
                    binding.practiceWaveform.setWaveMode(
                        if (playing) AudioWaveformView.WaveMode.PLAYING else AudioWaveformView.WaveMode.IDLE
                    )
                }
            }
        }
        updateListenModelButton()

        // Tint coral recording dot
        binding.viewRecordingDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EF4444"))
        }

        PageMotionBlueprint.attachTactileScalePress(binding.btnListenModel)
        PageMotionBlueprint.attachTactileScalePress(binding.btnSpeakRecord)
        PageMotionBlueprint.attachTactileScalePress(binding.btnCheckPronunciation)

        binding.btnListenModel.setOnClickListener {
            if (voiceState == VoiceState.RECORDING) return@setOnClickListener
            val engine = speech ?: return@setOnClickListener
            if (!engine.isReady) {
                GlassToast.show(requireContext(), "Audio is still preparing...")
                return@setOnClickListener
            }
            Haptics.nav(it, dragging = false)
            if (isModelPlaying) {
                engine.stop()
            } else {
                engine.speak(targetPrompt)
            }
        }

        binding.btnSpeakRecord.setOnClickListener {
            Haptics.confirm(it)
            when (voiceState) {
                VoiceState.RECORDING -> stopSpeechRecording()
                VoiceState.TRANSCRIBING -> Unit
                VoiceState.IDLE, VoiceState.RECORDED -> requestPermissionAndRecord()
            }
        }

        binding.etSpokenResponse.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding != null) updateCheckButtonState(s?.toString().orEmpty())
            }
        })
        updateCheckButtonState(binding.etSpokenResponse.text?.toString().orEmpty())

        binding.btnCheckPronunciation.setOnClickListener {
            if (isEvaluating) return@setOnClickListener
            if (voiceState == VoiceState.RECORDING) stopSpeechRecording()
            speech?.stop()
            val response = binding.etSpokenResponse.text?.toString()?.trim().orEmpty()
            if (response.isBlank()) {
                GlassToast.show(requireContext(), "Record your speech first")
                return@setOnClickListener
            }
            Haptics.confirm(it)
            runEvaluation(response)
        }

        applyVoiceState(VoiceState.IDLE)
    }

    private fun updateListenModelButton() {
        val b = _binding ?: return
        val engineReady = speech?.isReady == true
        val locked = voiceState == VoiceState.RECORDING || voiceState == VoiceState.TRANSCRIBING

        b.btnListenModel.isEnabled = engineReady && !locked
        b.btnListenModel.alpha = if (locked) 0.40f else if (!engineReady) 0.72f else 1f

        when {
            !engineReady -> {
                b.pbModelAudioLoading.visibility = View.VISIBLE
                b.ivListenModelIcon.visibility = View.GONE
                b.tvListenModelLabel.text = "Loading Audio..."
            }
            isModelPlaying -> {
                b.pbModelAudioLoading.visibility = View.GONE
                b.ivListenModelIcon.visibility = View.VISIBLE
                b.ivListenModelIcon.setImageResource(DesignR.drawable.ic_stop_rounded)
                b.tvListenModelLabel.text = "Stop Model"
            }
            else -> {
                b.pbModelAudioLoading.visibility = View.GONE
                b.ivListenModelIcon.visibility = View.VISIBLE
                b.ivListenModelIcon.setImageResource(DesignR.drawable.ic_volume_up_rounded)
                b.tvListenModelLabel.text = "Listen Model"
            }
        }
    }

    private fun applyVoiceState(state: VoiceState) {
        voiceState = state
        val b = _binding ?: return
        stopRecordingDotPulse()

        when (state) {
            VoiceState.IDLE -> {
                stopTimer()
                recordedSeconds = 0
                b.viewRecordingDot.visibility = View.GONE
                b.pbTranscribing.visibility = View.GONE
                b.tvRecordingTimer.visibility = View.GONE
                b.tvVoiceStateLabel.text = "Tap Speak Now and read aloud clearly"
                b.ivSpeakRecordIcon.setImageResource(DesignR.drawable.ic_mic_vec)
                b.tvSpeakRecordLabel.text = "Speak Now"
                b.btnSpeakRecord.isEnabled = true
                b.btnSpeakRecord.alpha = 1f
                if (!isModelPlaying) b.practiceWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
            }
            VoiceState.RECORDING -> {
                speech?.stop()
                b.tvMicNotice.visibility = View.GONE
                b.pbTranscribing.visibility = View.GONE
                b.viewRecordingDot.visibility = View.VISIBLE
                startRecordingDotPulse()
                b.tvRecordingTimer.visibility = View.VISIBLE
                b.tvRecordingTimer.text = "00:00"
                b.tvVoiceStateLabel.text = "Recording... Tap Stop when done"
                b.ivSpeakRecordIcon.setImageResource(DesignR.drawable.ic_stop_rounded)
                b.tvSpeakRecordLabel.text = "Stop Recording"
                b.btnSpeakRecord.isEnabled = true
                b.btnSpeakRecord.alpha = 1f
                b.practiceWaveform.setWaveMode(AudioWaveformView.WaveMode.PLAYING)
                startTimer()
            }
            VoiceState.TRANSCRIBING -> {
                stopTimer()
                b.viewRecordingDot.visibility = View.GONE
                b.pbTranscribing.visibility = View.VISIBLE
                b.tvVoiceStateLabel.text = "Converting your voice to text..."
                b.btnSpeakRecord.isEnabled = false
                b.btnSpeakRecord.alpha = 0.5f
                b.practiceWaveform.setWaveMode(AudioWaveformView.WaveMode.LOADING)
            }
            VoiceState.RECORDED -> {
                stopTimer()
                b.viewRecordingDot.visibility = View.GONE
                b.pbTranscribing.visibility = View.GONE
                b.tvVoiceStateLabel.text = "Recording captured"
                b.ivSpeakRecordIcon.setImageResource(DesignR.drawable.ic_mic_vec)
                b.tvSpeakRecordLabel.text = "Record Again"
                b.btnSpeakRecord.isEnabled = true
                b.btnSpeakRecord.alpha = 1f
                if (!isModelPlaying) b.practiceWaveform.setWaveMode(AudioWaveformView.WaveMode.READY)
            }
        }
        updateListenModelButton()
    }

    private fun requestPermissionAndRecord() {
        val ctx = context ?: return
        val hasPerm = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startSpeechRecording()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun styleTopRightLevelBadge(level: Stage1Difficulty) {
        val d = resources.displayMetrics.density
        val (label, bgHex, strokeHex, textHex) = when (level) {
            Stage1Difficulty.EASY -> arrayOf("Easy", "#2B22C55E", "#804ADE80", "#4ADE80")
            Stage1Difficulty.MEDIUM -> arrayOf("Normal", "#2B38BDF8", "#8038BDF8", "#7DD3FC")
            Stage1Difficulty.HARD -> arrayOf("Hard", "#38EF4444", "#99F87171", "#FCA5A5")
        }
        binding.tvTopPromptDiffPill.text = label
        binding.tvTopPromptDiffPill.setTextColor(Color.parseColor(textHex))
        binding.tvTopPromptDiffPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * d
            setColor(Color.parseColor(bgHex))
            setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun startSpeechRecording() {
        val ctx = context ?: return
        val wasModelPlaying = isModelPlaying
        speech?.stop()
        if (speechSession == null) {
            speechSession = EduSyncSpeechSession(object : EduSyncSpeechSession.Callbacks {
                override fun onListeningStarted() {
                    if (_binding != null && isAdded) applyVoiceState(VoiceState.RECORDING)
                }

                override fun onTranscribing() {
                    if (_binding != null && isAdded && voiceState == VoiceState.RECORDING) {
                        applyVoiceState(VoiceState.TRANSCRIBING)
                    }
                }

                override fun onRmsChanged(rmsDb: Float) {
                    if (_binding != null && voiceState == VoiceState.RECORDING) {
                        binding.practiceWaveform.setLiveAmplitude(rmsDb)
                    }
                }

                override fun onPartialResult(text: String) {
                    if (_binding != null && isAdded) {
                        hasTranscriptFromMic = true
                        binding.etSpokenResponse.setText(text)
                    }
                }

                override fun onFinalResult(text: String) {
                    if (_binding == null || !isAdded) return
                    hasTranscriptFromMic = true
                    binding.tvMicNotice.visibility = View.GONE
                    binding.etSpokenResponse.setText(text)
                    applyVoiceState(VoiceState.RECORDED)
                }

                override fun onError(message: String, isPermissionError: Boolean) {
                    if (_binding == null || !isAdded) return
                    binding.tvMicNotice.text = message
                    binding.tvMicNotice.visibility = View.VISIBLE
                    if (isPermissionError) {
                        binding.tvMicNotice.setOnClickListener {
                            context?.let { c -> SpeechErrorHelper.openAppPermissionSettings(c) }
                        }
                    } else {
                        binding.tvMicNotice.setOnClickListener(null)
                    }
                    applyVoiceState(if (hasTranscriptFromMic) VoiceState.RECORDED else VoiceState.IDLE)
                }

                override fun onFallbackToSystemPrompt() {
                    launchSystemSpeechFallback()
                }
            })
        }
        val langTag = if (VoicePreferences.getLanguageSetting(ctx) == VoicePreferences.LANG_TAMIL) {
            VoicePreferences.LANG_TAMIL
        } else {
            "en-IN"
        }
        speechSession?.start(
            context = ctx,
            languageOverride = langTag,
            prompt = "Read the phrase aloud clearly",
            settleDelayMs = if (wasModelPlaying) 280L else 180L
        )
    }

    private fun launchSystemSpeechFallback() {
        val ctx = context ?: return
        val langTag = if (VoicePreferences.getLanguageSetting(ctx) == VoicePreferences.LANG_TAMIL) {
            VoicePreferences.LANG_TAMIL
        } else {
            "en-IN"
        }
        val intent = SpeechErrorHelper.buildRecognizeIntent(
            context = ctx,
            prompt = "Read the phrase aloud clearly",
            languageOverride = langTag
        )
        try {
            speechFallbackLauncher.launch(intent)
        } catch (_: Exception) {
            applyVoiceState(if (hasTranscriptFromMic) VoiceState.RECORDED else VoiceState.IDLE)
            binding.tvMicNotice.text = "Mic unavailable — please try again."
            binding.tvMicNotice.visibility = View.VISIBLE
        }
    }

    private fun stopSpeechRecording() {
        val session = speechSession
        if (session == null) {
            applyVoiceState(if (hasTranscriptFromMic) VoiceState.RECORDED else VoiceState.IDLE)
            return
        }
        session.stop()
    }

    private fun releaseRecognizer() {
        speechSession?.cancel()
    }

    private fun startTimer() {
        stopTimer()
        recordedSeconds = 0
        timerJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive && voiceState == VoiceState.RECORDING) {
                delay(1000L)
                recordedSeconds += 1
                val mins = recordedSeconds / 60
                val secs = recordedSeconds % 60
                _binding?.tvRecordingTimer?.text = String.format(Locale.US, "%02d:%02d", mins, secs)
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun startRecordingDotPulse() {
        stopRecordingDotPulse()
        recordingDotAnim = ObjectAnimator.ofFloat(binding.viewRecordingDot, View.ALPHA, 1f, 0.25f).apply {
            duration = 650L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopRecordingDotPulse() {
        recordingDotAnim?.cancel()
        recordingDotAnim = null
        _binding?.viewRecordingDot?.alpha = 1f
    }

    private fun updateCheckButtonState(raw: String) {
        val ready = raw.trim().isNotEmpty()
        binding.btnCheckPronunciation.alpha = if (ready) 1f else 0.45f
    }

    private fun runEvaluation(spokenText: String) {
        isEvaluating = true
        binding.speakEvalErrorCard.visibility = View.GONE
        binding.speakActiveGroup.visibility = View.GONE
        binding.speakEvaluatingGroup.visibility = View.VISIBLE
        binding.scrollSpeakPractice.post { _binding?.scrollSpeakPractice?.smoothScrollTo(0, 0) }

        evalJob?.cancel()
        evalJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val feedback = Stage1AiHarness.evaluateSpeaking(mode, targetPrompt, spokenText)
                if (_binding == null || !isAdded) return@launch
                isEvaluating = false
                binding.speakEvaluatingGroup.visibility = View.GONE

                val parsedScore = Regex("Score:\\s*(\\d{1,3})\\s*/\\s*100", RegexOption.IGNORE_CASE)
                    .find(feedback)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
                val xp = 30
                Stage1Repository.recordStage1Completion(difficulty, xp, 10)

                val outcome = when {
                    parsedScore == null -> "Feedback Ready"
                    parsedScore >= 80 -> "Great Pronunciation!"
                    parsedScore >= 55 -> "Good Effort"
                    else -> "Keep Practicing"
                }

                showResultView(
                    score = parsedScore,
                    outcomeTitle = outcome,
                    xpEarned = xp,
                    spokenText = spokenText,
                    feedbackBody = feedback
                )
            } catch (_: Throwable) {
                if (_binding == null || !isAdded) return@launch
                // Keep user's transcribed/typed text intact on error!
                isEvaluating = false
                binding.speakEvaluatingGroup.visibility = View.GONE
                binding.speakActiveGroup.visibility = View.VISIBLE
                binding.speakEvalErrorCard.visibility = View.VISIBLE
                binding.btnCheckPronunciation.text = "Retry"
                binding.btnCheckPronunciation.alpha = 1f
            }
        }
    }

    private fun showResultView(
        score: Int?,
        outcomeTitle: String,
        xpEarned: Int,
        spokenText: String,
        feedbackBody: String
    ) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        val greenColor = Color.parseColor("#22C55E")
        val amberColor = Color.parseColor("#F59E0B")
        val redColor = Color.parseColor("#EF4444")

        val outcomeColor = when {
            score == null -> accent
            score >= 80 -> greenColor
            score >= 55 -> amberColor
            else -> redColor
        }

        val container = binding.speakResultContainer
        container.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }

        // Outcome header + XP Pill
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(ctx).apply {
            text = outcomeTitle
            textSize = 20f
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
            setTextColor(accent)
            setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
        })
        card.addView(header)

        if (score != null) {
            card.addView(TextView(ctx).apply {
                text = "Score: $score / 100"
                textSize = 14f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
                setPadding(0, (8 * d).toInt(), 0, 0)
            })
        }

        // Clean Target vs Spoken Comparison (exact word matching for non-free-speaking modes)
        val divider = { topDp: Int, botDp: Int ->
            View(ctx).apply {
                setBackgroundColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (1 * d).toInt().coerceAtLeast(1)
                ).apply {
                    topMargin = (topDp * d).toInt()
                    bottomMargin = (botDp * d).toInt()
                }
            }
        }
        card.addView(divider(14, 12))

        card.addView(TextView(ctx).apply {
            text = if (mode == SpeakingFragment.MODE_PRACTICE) "PROMPT" else "TARGET PHRASE"
            textSize = 10.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.09f
            setTextColor(secondary)
        })
        card.addView(TextView(ctx).apply {
            text = if (mode == SpeakingFragment.MODE_PRACTICE) {
                targetPrompt
            } else {
                buildWordMatchSpan(targetPrompt, spokenText, greenColor, redColor)
            }
            textSize = 14f
            setLineSpacing(4f * d, 1f)
            setBackgroundResource(DesignR.drawable.bg_reading_surface)
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        })

        card.addView(TextView(ctx).apply {
            text = "YOUR SPOKEN TEXT"
            textSize = 10.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.09f
            setTextColor(secondary)
            setPadding(0, (12 * d).toInt(), 0, 0)
        })
        card.addView(TextView(ctx).apply {
            text = spokenText
            textSize = 14f
            setLineSpacing(4f * d, 1f)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        })

        card.addView(divider(14, 12))

        // Feedback & Tips returned by backend
        card.addView(TextView(ctx).apply {
            text = MarkdownFormatter.format(feedbackBody, accent)
            textSize = 13.5f
            setLineSpacing(5f * d, 1f)
            setTextColor(onSurface)
        })

        container.addView(card)

        // Bottom Action Row: Try Again + New Exercise
        val actionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * d).toInt() }
        }
        val btnTryAgain = TextView(ctx).apply {
            text = "Try Again"
            textSize = 14f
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
                binding.speakResultContainer.visibility = View.GONE
                binding.speakEvalErrorCard.visibility = View.GONE
                binding.btnCheckPronunciation.text = "Check Pronunciation"
                binding.etSpokenResponse.text?.clear()
                hasTranscriptFromMic = false
                applyVoiceState(VoiceState.IDLE)
                binding.speakActiveGroup.visibility = View.VISIBLE
                binding.scrollSpeakPractice.post { _binding?.scrollSpeakPractice?.smoothScrollTo(0, 0) }
            }
        }
        val btnNewExercise = TextView(ctx).apply {
            text = "New Exercise"
            textSize = 14f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.confirm(it)
                speech?.stop()
                releaseRecognizer()
                stopTimer()
                SpeakingSessionBridge.cleanPrompt = ""
                parentFragmentManager.setFragmentResult(SpeakingFragment.RESULT_NEW_EXERCISE, bundleOf())
                parentFragmentManager.popBackStack()
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnTryAgain)
        PageMotionBlueprint.attachTactileScalePress(btnNewExercise)
        actionRow.addView(btnTryAgain)
        actionRow.addView(btnNewExercise)
        container.addView(actionRow)

        container.alpha = 0f
        container.visibility = View.VISIBLE
        container.animate().alpha(1f).setDuration(240L).start()
        binding.scrollSpeakPractice.post { _binding?.scrollSpeakPractice?.smoothScrollTo(0, 0) }
    }

    private fun buildWordMatchSpan(
        target: String,
        spoken: String,
        matchedColor: Int,
        missedColor: Int
    ): CharSequence {
        val spokenSet = spoken.lowercase(Locale.US)
            .split(Regex("[^a-z0-9']+"))
            .filter { it.isNotBlank() }
            .toSet()
        val ssb = SpannableStringBuilder()
        val tokens = target.split(Regex("\\s+")).filter { it.isNotBlank() }
        tokens.forEachIndexed { idx, rawWord ->
            if (idx > 0) ssb.append(" ")
            val normalized = rawWord.lowercase(Locale.US).replace(Regex("[^a-z0-9']"), "")
            val start = ssb.length
            ssb.append(rawWord)
            val color = if (normalized.isNotEmpty() && normalized in spokenSet) matchedColor else missedColor
            ssb.setSpan(ForegroundColorSpan(color), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ssb
    }

    override fun onStop() {
        if (voiceState == VoiceState.RECORDING) {
            releaseRecognizer()
            applyVoiceState(if (hasTranscriptFromMic) VoiceState.RECORDED else VoiceState.IDLE)
        }
        speech?.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        evalJob?.cancel()
        stopTimer()
        stopRecordingDotPulse()
        releaseRecognizer()
        speech?.release()
        speech = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_speak_mode"
        const val ARG_DIFF = "arg_speak_diff"

        fun newInstance(mode: String, difficulty: Stage1Difficulty) = SpeakingPracticeFragment().apply {
            arguments = bundleOf(
                ARG_MODE to mode,
                ARG_DIFF to difficulty.name
            )
        }
    }
}
