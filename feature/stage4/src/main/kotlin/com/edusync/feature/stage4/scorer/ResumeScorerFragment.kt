package com.edusync.feature.stage4.scorer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.ResumeDraft
import com.edusync.core.model.UserRole
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.FragmentResumeScorerBinding
import kotlinx.coroutines.launch

/**
 * Polished Stage 4 "Resume Scorer" screen.
 *
 * - Top bar shows `< | Resume Scorer | {score} / 100` (badge visible strictly after real scan with score).
 * - Removed duplicate body heading, outer subtitle, yellow `ATS AUDIT` pill, and yellow labels.
 * - Idle ring draws 0% muted uniform track (no fake glowing arc or tip dot).
 * - Initializes strictly from real saved `ResumeDraft` (never hardcoded `"Aarav Kumar"` persona text).
 * - Real `Use Saved`, `Paste`, and `Clear` helpers; `Scan Resume` disabled when blank or scanning.
 * - Mutually exclusive `Idle | Loading | Error | Success` ATS Breakdown cards.
 * - Zero fabricated score fallback — displays real parsed score or `--` honestly.
 * - Generous bottom clearance (`168dp` + nav bar / IME insets) above the floating bottom capsule.
 */
class ResumeScorerFragment : Fragment() {

    private var _binding: FragmentResumeScorerBinding? = null
    private val binding get() = _binding!!

    private var uiState: BreakdownState = BreakdownState.IDLE
    private var lastRawReport: String = ""
    private var lastScore: Int? = null
    private var lastErrorMessage: String = ""
    private var textWatcher: TextWatcher? = null
    private var savedScrollY: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentResumeScorerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackScorer,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollResumeScorer) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val desiredBottom = if (imeBottom > 0) imeBottom + (28 * density).toInt() else minBottomPx + navBottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, desiredBottom)
            insets
        }

        binding.atsScoreRing.setStrokeWidthDp(6f)
        resetRingIdle()

        // Pre-fill ONLY if a real non-blank saved Resume Builder draft exists (zero fake defaults)
        val initialText = formatRealDraft(Stage4Repository.resumeDraft.value)
        if (initialText.isNotEmpty()) {
            binding.etResumeText.setText(initialText)
        }

        setupInputControls()
        renderBreakdownState()
        updateActionButtonState()

        binding.btnScoreResume.setOnClickListener { runAtsScan() }
        binding.btnRetryScorer.setOnClickListener { runAtsScan() }
        binding.btnCopyScorerReport.setOnClickListener {
            if (lastRawReport.isNotBlank()) {
                val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ATS Breakdown", lastRawReport))
                Haptics.confirm(it)
                GlassToast.show(requireContext(), "Report copied")
            }
        }
        binding.btnClearScorerReport.setOnClickListener {
            Haptics.nav(it, dragging = false)
            lastRawReport = ""
            lastScore = null
            lastErrorMessage = ""
            uiState = BreakdownState.IDLE
            resetRingIdle()
            renderBreakdownState()
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollResumeScorer?.post { _binding?.scrollResumeScorer?.scrollTo(0, restoreY) }
        }
    }

    private fun setupInputControls() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                _binding?.tvScorerInputNotice?.visibility = View.GONE
                updateActionButtonState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        textWatcher = watcher
        binding.etResumeText.addTextChangedListener(watcher)

        binding.btnUseSavedResume.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val draftText = formatRealDraft(Stage4Repository.resumeDraft.value)
            if (draftText.isEmpty()) {
                showInputNotice("No saved draft yet")
            } else {
                binding.etResumeText.setText(draftText)
                binding.etResumeText.setSelection(draftText.length)
                binding.tvScorerInputNotice.visibility = View.GONE
                GlassToast.show(requireContext(), "Loaded saved draft")
            }
        }

        binding.btnPasteResume.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = cm.primaryClip
                ?.takeIf { c -> c.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(requireContext())
                ?.toString()
                ?.trim()
                .orEmpty()
            if (clipText.isEmpty()) {
                showInputNotice("Clipboard is empty")
            } else {
                binding.etResumeText.setText(clipText)
                binding.etResumeText.setSelection(clipText.length)
                binding.tvScorerInputNotice.visibility = View.GONE
            }
        }

        binding.btnClearResumeText.setOnClickListener {
            Haptics.nav(it, dragging = false)
            binding.etResumeText.setText("")
            binding.tvScorerInputNotice.visibility = View.GONE
        }
    }

    private fun showInputNotice(msg: String) {
        val b = _binding ?: return
        b.tvScorerInputNotice.text = msg
        b.tvScorerInputNotice.visibility = View.VISIBLE
    }

    private fun updateActionButtonState() {
        val b = _binding ?: return
        val hasText = !b.etResumeText.text.isNullOrBlank()
        val isLoading = uiState == BreakdownState.LOADING

        b.btnClearResumeText.visibility = if (hasText && !isLoading) View.VISIBLE else View.GONE

        if (isLoading) {
            b.btnScoreResume.isEnabled = false
            b.btnScoreResume.isClickable = false
            b.btnScoreResume.setBackgroundResource(R.drawable.bg_s4_cta_white)
            b.tvScoreResumeLabel.visibility = View.GONE
            b.pbScoreResume.visibility = View.VISIBLE
        } else {
            b.pbScoreResume.visibility = View.GONE
            b.tvScoreResumeLabel.visibility = View.VISIBLE
            b.btnScoreResume.isEnabled = hasText
            b.btnScoreResume.isClickable = hasText
            if (hasText) {
                b.btnScoreResume.setBackgroundResource(R.drawable.bg_s4_cta_white)
                b.tvScoreResumeLabel.setTextColor(Color.parseColor("#090D16"))
            } else {
                b.btnScoreResume.setBackgroundResource(R.drawable.bg_s4_btn_disabled)
                b.tvScoreResumeLabel.setTextColor(Color.parseColor("#9994A3B8"))
            }
        }
    }

    private fun resetRingIdle() {
        val b = _binding ?: return
        b.atsScoreRing.setAccentColorOverride(null)
        b.atsScoreRing.setShowTipDot(false)
        b.atsScoreRing.setProgressPercent(0, animate = false)
        b.ringCenterTextGroup.visibility = View.VISIBLE
        b.pbAtsRingLoading.visibility = View.GONE
        b.tvAtsRingPercent.text = "--"
        b.tvAtsRingPercent.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvAtsRingCaption.text = "ATS"
        b.tvAtsRingCaption.setTextColor(Color.parseColor("#94A3B8"))
        b.tvAtsGradeLabel.text = "Ready for ATS Scan"
        b.tvScorerScorePill.visibility = View.GONE
    }

    private fun runAtsScan() {
        val b = _binding ?: return
        if (uiState == BreakdownState.LOADING) return
        val text = b.etResumeText.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return

        uiState = BreakdownState.LOADING
        lastErrorMessage = ""
        b.tvScorerInputNotice.visibility = View.GONE
        b.ringCenterTextGroup.visibility = View.GONE
        b.pbAtsRingLoading.visibility = View.VISIBLE
        b.atsScoreRing.setShowTipDot(false)
        b.atsScoreRing.setProgressPercent(0, animate = false)
        b.tvAtsGradeLabel.text = "Scanning resume"
        b.tvScorerScorePill.visibility = View.GONE
        updateActionButtonState()
        renderBreakdownState()
        Haptics.confirm(b.btnScoreResume)

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-4", AiFeature.RESUME_SCORER, UserRole.STUDENT, text)
                )
            }
            if (_binding == null || !isAdded) return@launch

            result.onSuccess { res ->
                val message = res.message.trim()
                if (message.isEmpty()) {
                    handleError("Empty response received")
                    return@onSuccess
                }
                lastRawReport = message
                val parsedScore = parseRealScore(message)
                lastScore = parsedScore
                uiState = BreakdownState.SUCCESS

                binding.pbAtsRingLoading.visibility = View.GONE
                binding.ringCenterTextGroup.visibility = View.VISIBLE

                if (parsedScore != null) {
                    val tierColor = scoreTierColor(parsedScore)
                    binding.atsScoreRing.setAccentColorOverride(tierColor)
                    binding.atsScoreRing.setShowTipDot(true)
                    binding.atsScoreRing.setProgressPercent(parsedScore, animate = true)
                    binding.tvAtsRingPercent.setTextColor(Color.WHITE)
                    UiMotionKit.animateNumberCountUp(
                        binding.tvAtsRingPercent,
                        parsedScore,
                        suffix = "",
                        useGrouping = false
                    )
                    binding.tvAtsRingCaption.setTextColor(tierColor)
                    binding.tvAtsGradeLabel.text = scoreTierLabel(parsedScore)
                    applyScoreBadge(parsedScore, tierColor)
                    UiMotionKit.animateBadgePop(binding.atsScoreRing)
                    if (parsedScore >= 80) {
                        Haptics.confirm(binding.atsScoreRing)
                        ConfettiBurstView.trigger(binding.atsScoreRing)
                    }
                } else {
                    // Honest non-fabricated state when AI report omits a numeric score
                    binding.atsScoreRing.setAccentColorOverride(null)
                    binding.atsScoreRing.setShowTipDot(false)
                    binding.atsScoreRing.setProgressPercent(0, animate = false)
                    binding.tvAtsRingPercent.text = "--"
                    binding.tvAtsRingPercent.setTextColor(Color.parseColor("#CBD5E1"))
                    binding.tvAtsRingCaption.setTextColor(Color.parseColor("#94A3B8"))
                    binding.tvAtsGradeLabel.text = "Audit complete"
                    binding.tvScorerScorePill.visibility = View.GONE
                }

                binding.tvScorerResult.text = MarkdownFormatter.format(message, Color.parseColor("#38BDF8"))
                updateActionButtonState()
                renderBreakdownState()
            }.onFailure { err ->
                handleError(cleanErrorMessage(err.message))
            }
        }
    }

    private fun handleError(message: String) {
        val b = _binding ?: return
        uiState = BreakdownState.ERROR
        lastErrorMessage = message
        b.pbAtsRingLoading.visibility = View.GONE
        b.ringCenterTextGroup.visibility = View.VISIBLE
        b.atsScoreRing.setAccentColorOverride(null)
        b.atsScoreRing.setShowTipDot(false)
        b.atsScoreRing.setProgressPercent(0, animate = false)
        b.tvAtsRingPercent.text = "--"
        b.tvAtsRingPercent.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvAtsRingCaption.setTextColor(Color.parseColor("#94A3B8"))
        b.tvAtsGradeLabel.text = "Scan Failed"
        b.tvScorerScorePill.visibility = View.GONE
        b.tvScorerErrorMsg.text = message
        updateActionButtonState()
        renderBreakdownState()
    }

    private fun renderBreakdownState() {
        val b = _binding ?: return
        b.scorerIdleCard.visibility = if (uiState == BreakdownState.IDLE) View.VISIBLE else View.GONE
        b.scorerLoadingCard.visibility = if (uiState == BreakdownState.LOADING) View.VISIBLE else View.GONE
        b.scorerErrorCard.visibility = if (uiState == BreakdownState.ERROR) View.VISIBLE else View.GONE
        b.scorerSuccessCard.visibility = if (uiState == BreakdownState.SUCCESS) View.VISIBLE else View.GONE
    }

    private fun applyScoreBadge(score: Int, tierColor: Int) {
        val b = _binding ?: return
        val density = resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(Color.argb(42, Color.red(tierColor), Color.green(tierColor), Color.blue(tierColor)))
        }
        b.tvScorerScorePill.background = bg
        b.tvScorerScorePill.setTextColor(tierColor)
        b.tvScorerScorePill.text = "$score / 100"
        b.tvScorerScorePill.visibility = View.VISIBLE
    }

    private fun parseRealScore(text: String): Int? {
        val patterns = listOf(
            Regex("\\b(100|[1-9]\\d?)\\s*/\\s*100\\b"),
            Regex("(?i)score\\s*[:\\-]\\s*(100|[1-9]\\d?)\\b"),
            Regex("\\b(100|[1-9]\\d?)\\s*%")
        )
        for (p in patterns) {
            val match = p.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (match != null && match in 1..100) return match
        }
        return null
    }

    private fun scoreTierColor(score: Int): Int = when {
        score >= 80 -> Color.parseColor("#22C55E")
        score >= 65 -> Color.parseColor("#38BDF8")
        score >= 45 -> Color.parseColor("#F59E0B")
        else -> Color.parseColor("#EF4444")
    }

    private fun scoreTierLabel(score: Int): String = when {
        score >= 80 -> "Strong ATS Match"
        score >= 65 -> "Good Match"
        score >= 45 -> "Moderate Match"
        else -> "Needs Improvement"
    }

    private fun formatRealDraft(draft: ResumeDraft): String {
        val lines = mutableListOf<String>()
        val header = listOf(draft.fullName.trim(), draft.headline.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" — ")
        if (header.isNotEmpty()) lines += header
        if (draft.summary.isNotBlank()) lines += draft.summary.trim()
        if (draft.skills.isNotBlank()) lines += "Skills: ${draft.skills.trim()}"
        if (draft.projects.isNotBlank()) lines += "Projects: ${draft.projects.trim()}"
        return lines.joinToString("\n")
    }

    private fun cleanErrorMessage(raw: String?): String =
        raw.orEmpty()
            .replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace("…", "")
            .trim()
            .trimEnd('.')
            .ifEmpty { "Check your connection and retry" }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollResumeScorer?.scrollY ?: savedScrollY
        textWatcher?.let { _binding?.etResumeText?.removeTextChangedListener(it) }
        textWatcher = null
        super.onDestroyView()
        _binding = null
    }

    private enum class BreakdownState { IDLE, LOADING, ERROR, SUCCESS }
}
