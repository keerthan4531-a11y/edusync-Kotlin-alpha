package com.edusync.feature.stage3.ai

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
import com.edusync.feature.stage3.databinding.FragmentProjectAiBinding
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "AI Assistant" screen (renamed from "Project AI").
 *
 * - Single top bar (`< AI Assistant`); redundant eyebrows, duplicate heading, and subtitle removed.
 * - Tight prompt composer card with clear `×`, 3 quick-fill starter chips, calibrated `Ask AI`
 *   (muted disabled when blank) & `Generate Ideas` (enabled when blank — real handler uses "Fullstack & Mobile").
 * - Dedicated mutually exclusive `Idle | Loading | Error | Success` response area below composer
 *   with untinted 60dp `ic_stage3_3d_ai_assistant`, `Copy`, `Clear`, and `Retry`.
 * - Zero fake AI answers, zero dots/ellipses/trailing periods, zero emerald green.
 */
class ProjectAiFragment : Fragment() {

    private enum class ResponseState { IDLE, LOADING, ERROR, SUCCESS }

    private var _binding: FragmentProjectAiBinding? = null
    private val binding get() = _binding!!

    private var isSending = false
    private var activeFeature: AiFeature? = null
    private var lastFeature: AiFeature? = null
    private var lastPrompt: String? = null
    private var lastRawResponse: String = ""
    private var promptWatcher: TextWatcher? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProjectAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackProjectAi.visibility = View.GONE
        } else {
            binding.btnBackProjectAi.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }
        LowRamRenderGuard.optimizeScrollTree(binding.root)

        // Smooth IME clearance: 148dp bottom clearance when keyboard closed, 16dp when open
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
                updateComposerState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        promptWatcher = watcher
        binding.etProjectAiPrompt.addTextChangedListener(watcher)
        binding.btnClearAiPrompt.setOnClickListener {
            binding.etProjectAiPrompt.text?.clear()
        }

        // Quick-fill starter chips (never auto-submits!)
        binding.chipStarterDebug.setOnClickListener { prefill("Help me debug this error: ") }
        binding.chipStarterArch.setOnClickListener { prefill("Design the architecture for ") }
        binding.chipStarterIdeas.setOnClickListener { prefill("Suggest capstone project ideas using ") }

        binding.btnAskProjectAi.setOnClickListener {
            val prompt = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty()
            if (prompt.isEmpty() || isSending) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            runPrompt(AiFeature.CHAT, prompt)
        }

        binding.btnGenIdeas.setOnClickListener {
            if (isSending) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            val topic = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty().ifEmpty { "Fullstack & Mobile" }
            runPrompt(AiFeature.IDEA_GEN, topic)
        }

        binding.btnRetryAi.setOnClickListener {
            val f = lastFeature ?: return@setOnClickListener
            val p = lastPrompt ?: return@setOnClickListener
            if (!isSending) runPrompt(f, p)
        }

        binding.btnCopyAiReply.setOnClickListener {
            if (lastRawResponse.isEmpty()) return@setOnClickListener
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("EduSync AI Response", lastRawResponse))
            GlassToast.show(requireContext(), "Copied")
        }

        binding.btnClearAiReply.setOnClickListener {
            lastRawResponse = ""
            showResponseState(ResponseState.IDLE)
        }

        updateComposerState()
        if (lastRawResponse.isNotEmpty()) {
            binding.tvAiResponseHeader.text = if (lastFeature == AiFeature.IDEA_GEN) "PROJECT IDEAS" else "RESPONSE"
            binding.tvProjectAiReply.text = MarkdownFormatter.format(lastRawResponse, Color.parseColor("#38BDF8"))
            showResponseState(ResponseState.SUCCESS)
        } else {
            showResponseState(ResponseState.IDLE)
        }
    }

    private fun prefill(starter: String) {
        Haptics.nav(binding.root, dragging = false)
        binding.etProjectAiPrompt.setText(starter)
        binding.etProjectAiPrompt.setSelection(starter.length)
        binding.etProjectAiPrompt.requestFocus()
    }

    private fun updateComposerState() {
        val b = _binding ?: return
        val hasText = !b.etProjectAiPrompt.text.isNullOrBlank()
        b.btnClearAiPrompt.visibility = if (hasText && !isSending) View.VISIBLE else View.GONE

        val askEnabled = hasText && !isSending
        b.btnAskProjectAi.isEnabled = askEnabled
        b.btnAskProjectAi.isClickable = askEnabled

        val askLoading = isSending && activeFeature == AiFeature.CHAT
        val ideasLoading = isSending && activeFeature == AiFeature.IDEA_GEN

        b.tvAskAiLabel.visibility = if (askLoading) View.GONE else View.VISIBLE
        b.pbAskAi.visibility = if (askLoading) View.VISIBLE else View.GONE

        if (askEnabled || askLoading) {
            b.btnAskProjectAi.setBackgroundResource(R.drawable.bg_brief_cta_white)
            b.tvAskAiLabel.setTextColor(Color.parseColor("#090D16"))
        } else {
            b.btnAskProjectAi.setBackgroundResource(R.drawable.bg_squad_send_disabled)
            b.tvAskAiLabel.setTextColor(Color.parseColor("#9994A3B8"))
        }

        b.btnGenIdeas.isEnabled = !isSending
        b.btnGenIdeas.isClickable = !isSending
        b.btnGenIdeas.alpha = if (isSending && !ideasLoading) 0.55f else 1f
        b.tvGenIdeasLabel.visibility = if (ideasLoading) View.GONE else View.VISIBLE
        b.pbGenIdeas.visibility = if (ideasLoading) View.VISIBLE else View.GONE
    }

    private fun showResponseState(state: ResponseState) {
        val b = _binding ?: return
        b.aiIdleCard.visibility = if (state == ResponseState.IDLE) View.VISIBLE else View.GONE
        b.aiLoadingCard.visibility = if (state == ResponseState.LOADING) View.VISIBLE else View.GONE
        b.aiErrorCard.visibility = if (state == ResponseState.ERROR) View.VISIBLE else View.GONE
        b.aiSuccessCard.visibility = if (state == ResponseState.SUCCESS) View.VISIBLE else View.GONE
    }

    private fun runPrompt(feature: AiFeature, promptText: String) {
        isSending = true
        activeFeature = feature
        lastFeature = feature
        lastPrompt = promptText
        updateComposerState()

        binding.tvAiLoadingLabel.text = if (feature == AiFeature.IDEA_GEN) "GENERATING IDEAS" else "THINKING"
        showResponseState(ResponseState.LOADING)

        val cyanAccent = Color.parseColor("#38BDF8")
        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-3", feature, UserRole.STUDENT, promptText)
                )
            }
            if (_binding == null || !isAdded) return@launch
            isSending = false
            activeFeature = null
            updateComposerState()

            result.onSuccess { res ->
                lastRawResponse = res.message
                binding.tvAiResponseHeader.text = if (feature == AiFeature.IDEA_GEN) "PROJECT IDEAS" else "RESPONSE"
                binding.tvProjectAiReply.text = MarkdownFormatter.format(res.message, cyanAccent)
                showResponseState(ResponseState.SUCCESS)
            }.onFailure { err ->
                val msg = err.message?.trim()?.trimEnd('.').orEmpty()
                binding.tvAiErrorMessage.text = msg.ifEmpty { "Check your connection and retry" }
                showResponseState(ResponseState.ERROR)
            }
        }
    }

    override fun onDestroyView() {
        promptWatcher?.let { _binding?.etProjectAiPrompt?.removeTextChangedListener(it) }
        promptWatcher = null
        super.onDestroyView()
        _binding = null
    }
}
