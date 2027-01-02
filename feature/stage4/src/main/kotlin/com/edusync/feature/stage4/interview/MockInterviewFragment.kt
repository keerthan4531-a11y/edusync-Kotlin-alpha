package com.edusync.feature.stage4.interview

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.voice.SpeechErrorHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.FragmentMockInterviewBinding
import kotlinx.coroutines.launch

/**
 * Polished Stage 4 "Mock Interview" screen.
 *
 * - Top bar shows `< | Mock Interview | Q1 / 3` (removed duplicate heading, subtitle, and fake ON AIR badge).
 * - Clean question box with 3dp `#38BDF8` accent bar (disabled tap-to-skip); explicit `‹ Prev` / `Next ›` buttons.
 * - Preserves per-question typed drafts when switching questions so users never lose text silently.
 * - Static idle waveform hidden; shown strictly while mic recognition is actively running.
 * - Neutral answer placeholder (zero STAR mismatch on technical CS questions).
 * - Dedicated mutually exclusive `Idle | Loading | Error | Success` scorecard with untinted 60dp 3D mic icon.
 */
class MockInterviewFragment : Fragment() {

    private enum class FeedbackState { IDLE, LOADING, ERROR, SUCCESS }

    private var _binding: FragmentMockInterviewBinding? = null
    private val binding get() = _binding!!

    private var qIdx = 0
    private var isListening = false
    private var isEvaluating = false
    private var lastEvaluatedAnswer: String? = null
    private var lastRawFeedback: String = ""
    private var answerWatcher: TextWatcher? = null
    private var suppressWatcher = false
    private val answerDrafts = mutableMapOf<Int, String>()

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        setListeningState(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
                .trim()
            if (spoken.isNotEmpty()) {
                _binding?.let { b ->
                    b.tvInterviewVoiceNotice.visibility = View.GONE
                    b.etInterviewAnswer.setText(spoken)
                    b.etInterviewAnswer.setSelection(spoken.length)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMockInterviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackInterview.visibility = View.GONE
        } else {
            binding.btnBackInterview.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }
        LowRamRenderGuard.optimizeScrollTree(binding.root)

        val density = resources.displayMetrics.density
        val closedBottomPx = (148 * density).toInt()
        val openBottomPx = (16 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom
            val targetBottom = if (keyboardVisible) openBottomPx else closedBottomPx
            if (v.paddingBottom != targetBottom) {
                v.updatePadding(bottom = targetBottom)
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!suppressWatcher) {
                    answerDrafts[qIdx] = s?.toString().orEmpty()
                    updateActionStates()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        answerWatcher = watcher
        binding.etInterviewAnswer.addTextChangedListener(watcher)
        binding.btnClearAnswer.setOnClickListener {
            binding.etInterviewAnswer.text?.clear()
        }

        binding.btnPrevQuestion.setOnClickListener {
            if (qIdx > 0) {
                Haptics.nav(it, dragging = false)
                answerDrafts[qIdx] = binding.etInterviewAnswer.text?.toString().orEmpty()
                qIdx -= 1
                bindQuestion()
            }
        }
        binding.btnNextQuestion.setOnClickListener {
            val total = Stage4Repository.mockInterviewQuestions.size
            if (qIdx < total - 1) {
                Haptics.nav(it, dragging = false)
                answerDrafts[qIdx] = binding.etInterviewAnswer.text?.toString().orEmpty()
                qIdx += 1
                bindQuestion()
            }
        }

        binding.btnInterviewMic.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            if (isListening) {
                setListeningState(false)
                return@setOnClickListener
            }
            binding.tvInterviewVoiceNotice.visibility = View.GONE
            val intent = SpeechErrorHelper.buildRecognizeIntent(ctx, "Speak your interview answer")
            try {
                setListeningState(true)
                micLauncher.launch(intent)
            } catch (_: Exception) {
                setListeningState(false)
                binding.tvInterviewVoiceNotice.text = "Voice input unavailable on this device — type your answer"
                binding.tvInterviewVoiceNotice.visibility = View.VISIBLE
            }
        }

        binding.btnSubmitInterview.setOnClickListener {
            val answer = binding.etInterviewAnswer.text?.toString()?.trim().orEmpty()
            if (answer.isEmpty() || isEvaluating) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            evaluateAnswer(answer)
        }

        binding.btnRetryInterview.setOnClickListener {
            val ans = lastEvaluatedAnswer ?: return@setOnClickListener
            if (!isEvaluating) evaluateAnswer(ans)
        }

        binding.btnCopyFeedback.setOnClickListener {
            if (lastRawFeedback.isEmpty()) return@setOnClickListener
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("EduSync Interview Feedback", lastRawFeedback))
            GlassToast.show(requireContext(), "Copied")
        }

        binding.btnClearFeedback.setOnClickListener {
            lastRawFeedback = ""
            showFeedbackState(FeedbackState.IDLE)
        }

        bindQuestion()
        setListeningState(false)
        if (lastRawFeedback.isNotEmpty()) {
            binding.tvInterviewFeedback.text = MarkdownFormatter.format(lastRawFeedback, Color.parseColor("#38BDF8"))
            showFeedbackState(FeedbackState.SUCCESS)
        } else {
            showFeedbackState(FeedbackState.IDLE)
        }
    }

    private fun bindQuestion() {
        val b = _binding ?: return
        val questions = Stage4Repository.mockInterviewQuestions
        if (questions.isEmpty()) {
            b.tvInterviewCountPill.visibility = View.GONE
            b.tvInterviewQuestion.text = "No interview questions available"
            b.btnPrevQuestion.isEnabled = false
            b.btnNextQuestion.isEnabled = false
            return
        }
        qIdx = qIdx.coerceIn(0, questions.lastIndex)
        b.tvInterviewCountPill.text = "Q${qIdx + 1} / ${questions.size}"
        b.tvInterviewCountPill.visibility = View.VISIBLE
        b.tvQuestionBadge.text = "QUESTION ${qIdx + 1}"
        b.tvInterviewQuestion.text = questions[qIdx]

        val hasPrev = qIdx > 0
        val hasNext = qIdx < questions.lastIndex
        b.btnPrevQuestion.isEnabled = hasPrev
        b.btnPrevQuestion.isClickable = hasPrev
        b.btnPrevQuestion.alpha = if (hasPrev) 1f else 0.35f

        b.btnNextQuestion.isEnabled = hasNext
        b.btnNextQuestion.isClickable = hasNext
        b.btnNextQuestion.alpha = if (hasNext) 1f else 0.35f

        suppressWatcher = true
        val draft = answerDrafts[qIdx].orEmpty()
        b.etInterviewAnswer.setText(draft)
        b.etInterviewAnswer.setSelection(draft.length)
        suppressWatcher = false
        updateActionStates()
    }

    private fun setListeningState(active: Boolean) {
        isListening = active
        val b = _binding ?: return
        b.liveListeningBadge.visibility = if (active) View.VISIBLE else View.GONE
        b.interviewWaveformContainer.visibility = if (active) View.VISIBLE else View.GONE
        b.interviewWaveform.setActive(active)

        if (active) {
            b.btnInterviewMic.setBackgroundResource(R.drawable.bg_s4_mic_live)
            b.ivInterviewMicIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
            b.tvInterviewMicLabel.text = "Stop Listening"
            b.tvInterviewMicLabel.setTextColor(Color.parseColor("#FCA5A5"))
        } else {
            b.btnInterviewMic.setBackgroundResource(R.drawable.bg_s4_secondary_pill)
            b.ivInterviewMicIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#38BDF8"))
            b.tvInterviewMicLabel.text = "Answer with Voice"
            b.tvInterviewMicLabel.setTextColor(Color.parseColor("#E2E8F0"))
        }
    }

    private fun updateActionStates() {
        val b = _binding ?: return
        val hasAnswer = !b.etInterviewAnswer.text.isNullOrBlank()
        b.btnClearAnswer.visibility = if (hasAnswer && !isEvaluating) View.VISIBLE else View.GONE

        val evalEnabled = hasAnswer && !isEvaluating
        b.btnSubmitInterview.isEnabled = evalEnabled
        b.btnSubmitInterview.isClickable = evalEnabled
        b.tvSubmitInterviewLabel.visibility = if (isEvaluating) View.GONE else View.VISIBLE
        b.pbSubmitInterview.visibility = if (isEvaluating) View.VISIBLE else View.GONE

        if (evalEnabled || isEvaluating) {
            b.btnSubmitInterview.setBackgroundResource(R.drawable.bg_s4_cta_white)
            b.tvSubmitInterviewLabel.setTextColor(Color.parseColor("#090D16"))
        } else {
            b.btnSubmitInterview.setBackgroundResource(R.drawable.bg_s4_btn_disabled)
            b.tvSubmitInterviewLabel.setTextColor(Color.parseColor("#9994A3B8"))
        }
    }

    private fun showFeedbackState(state: FeedbackState) {
        val b = _binding ?: return
        b.interviewIdleCard.visibility = if (state == FeedbackState.IDLE) View.VISIBLE else View.GONE
        b.interviewLoadingCard.visibility = if (state == FeedbackState.LOADING) View.VISIBLE else View.GONE
        b.interviewErrorCard.visibility = if (state == FeedbackState.ERROR) View.VISIBLE else View.GONE
        b.interviewSuccessCard.visibility = if (state == FeedbackState.SUCCESS) View.VISIBLE else View.GONE
    }

    private fun evaluateAnswer(answer: String) {
        isEvaluating = true
        lastEvaluatedAnswer = answer
        updateActionStates()
        showFeedbackState(FeedbackState.LOADING)

        val currentQuestion = Stage4Repository.mockInterviewQuestions.getOrNull(qIdx).orEmpty()
        val payload = if (currentQuestion.isNotBlank()) {
            "Question: $currentQuestion\nAnswer: $answer"
        } else {
            answer
        }
        val cyanAccent = Color.parseColor("#38BDF8")

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-4", AiFeature.MOCK_INTERVIEW, UserRole.STUDENT, payload)
                )
            }
            if (_binding == null || !isAdded) return@launch
            isEvaluating = false
            updateActionStates()

            result.onSuccess { res ->
                lastRawFeedback = res.message
                binding.tvInterviewFeedback.text = MarkdownFormatter.format(res.message, cyanAccent)
                showFeedbackState(FeedbackState.SUCCESS)
            }.onFailure { err ->
                val msg = err.message?.trim()?.trimEnd('.').orEmpty()
                binding.tvInterviewErrorMsg.text = msg.ifEmpty { "Check your connection and retry" }
                showFeedbackState(FeedbackState.ERROR)
            }
        }
    }

    override fun onDestroyView() {
        answerWatcher?.let { _binding?.etInterviewAnswer?.removeTextChangedListener(it) }
        answerWatcher = null
        _binding?.interviewWaveform?.setActive(false)
        super.onDestroyView()
        _binding = null
    }
}
