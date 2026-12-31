package com.edusync.feature.stage3.review

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage3.R
import com.edusync.feature.stage3.databinding.FragmentAiCodeReviewBinding
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "Code Review" screen.
 *
 * - Top bar shows `< Code Review`; redundant eyebrows, duplicate heading, subtitle,
 *   3 macOS traffic-light dots, and fake `pull_request.diff • SCANNER` chrome removed.
 * - Real `Paste` (Android ClipboardManager) and `Clear` helpers in `CODE INPUT` header.
 * - `Run Audit` stays muted disabled when blank/running; turns active solid white with non-empty code.
 * - Dedicated mutually exclusive `Idle | Loading | Error | Success` report card with untinted
 *   60dp `ic_stage3_3d_code_review`, `Copy`, `Clear`, and `Retry`.
 * - Smooth IME insets handling (`148dp` dock clearance closed, `16dp` open).
 */
class AiCodeReviewFragment : Fragment() {

    private enum class ReportState { IDLE, LOADING, ERROR, SUCCESS }

    private var _binding: FragmentAiCodeReviewBinding? = null
    private val binding get() = _binding!!

    private var isAuditing = false
    private var lastSubmittedCode: String? = null
    private var lastRawReport: String = ""
    private var codeWatcher: TextWatcher? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiCodeReviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackCodeReview.visibility = View.GONE
        } else {
            binding.btnBackCodeReview.setOnClickListener {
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
                updateEditorState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        codeWatcher = watcher
        binding.etReviewCode.addTextChangedListener(watcher)

        binding.btnPasteCode.setOnClickListener {
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                ?.coerceToText(requireContext())?.toString().orEmpty()
            if (clipText.isBlank()) {
                GlassToast.show(requireContext(), "Clipboard is empty")
            } else {
                Haptics.nav(it, dragging = false)
                binding.etReviewCode.setText(clipText)
                binding.etReviewCode.setSelection(clipText.length)
            }
        }

        binding.btnClearCode.setOnClickListener {
            binding.etReviewCode.text?.clear()
        }

        binding.btnRunAudit.setOnClickListener {
            val code = binding.etReviewCode.text?.toString()?.trim().orEmpty()
            if (code.isEmpty() || isAuditing) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            runAudit(code)
        }

        binding.btnRetryAudit.setOnClickListener {
            val code = lastSubmittedCode ?: return@setOnClickListener
            if (!isAuditing) runAudit(code)
        }

        binding.btnCopyReport.setOnClickListener {
            if (lastRawReport.isEmpty()) return@setOnClickListener
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("EduSync Code Audit Report", lastRawReport))
            GlassToast.show(requireContext(), "Copied")
        }

        binding.btnClearReport.setOnClickListener {
            lastRawReport = ""
            showReportState(ReportState.IDLE)
        }

        updateEditorState()
        if (lastRawReport.isNotEmpty()) {
            binding.tvReviewOutput.text = MarkdownFormatter.format(lastRawReport, Color.parseColor("#38BDF8"))
            showReportState(ReportState.SUCCESS)
        } else {
            showReportState(ReportState.IDLE)
        }
    }

    private fun updateEditorState() {
        val b = _binding ?: return
        val hasCode = !b.etReviewCode.text.isNullOrBlank()
        b.btnClearCode.visibility = if (hasCode && !isAuditing) View.VISIBLE else View.GONE

        val runEnabled = hasCode && !isAuditing
        b.btnRunAudit.isEnabled = runEnabled
        b.btnRunAudit.isClickable = runEnabled
        b.tvRunAuditLabel.visibility = if (isAuditing) View.GONE else View.VISIBLE
        b.pbRunAudit.visibility = if (isAuditing) View.VISIBLE else View.GONE

        if (runEnabled || isAuditing) {
            b.btnRunAudit.setBackgroundResource(R.drawable.bg_brief_cta_white)
            b.tvRunAuditLabel.setTextColor(Color.parseColor("#090D16"))
        } else {
            b.btnRunAudit.setBackgroundResource(R.drawable.bg_squad_send_disabled)
            b.tvRunAuditLabel.setTextColor(Color.parseColor("#9994A3B8"))
        }
    }

    private fun showReportState(state: ReportState) {
        val b = _binding ?: return
        b.reviewIdleCard.visibility = if (state == ReportState.IDLE) View.VISIBLE else View.GONE
        b.reviewLoadingCard.visibility = if (state == ReportState.LOADING) View.VISIBLE else View.GONE
        b.reviewErrorCard.visibility = if (state == ReportState.ERROR) View.VISIBLE else View.GONE
        b.reviewSuccessCard.visibility = if (state == ReportState.SUCCESS) View.VISIBLE else View.GONE
    }

    private fun runAudit(code: String) {
        isAuditing = true
        lastSubmittedCode = code
        updateEditorState()
        showReportState(ReportState.LOADING)

        val cyanAccent = Color.parseColor("#38BDF8")
        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-3", AiFeature.CODE_REVIEW, UserRole.STUDENT, code)
                )
            }
            if (_binding == null || !isAdded) return@launch
            isAuditing = false
            updateEditorState()

            result.onSuccess { res ->
                lastRawReport = res.message
                binding.tvReviewOutput.text = MarkdownFormatter.format(res.message, cyanAccent)
                showReportState(ReportState.SUCCESS)
            }.onFailure { err ->
                val msg = err.message?.trim()?.trimEnd('.').orEmpty()
                binding.tvReviewErrorMessage.text = msg.ifEmpty { "Check your connection and retry" }
                showReportState(ReportState.ERROR)
            }
        }
    }

    override fun onDestroyView() {
        codeWatcher?.let { _binding?.etReviewCode?.removeTextChangedListener(it) }
        codeWatcher = null
        super.onDestroyView()
        _binding = null
    }
}
