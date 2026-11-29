package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.BottomSheetAiBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class AiStubBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAiBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            ThemeManager.applyAppearanceToTree(view)
        }

        binding.chipPrompt1.setOnClickListener { sendPrompt("Explain the Sliding Window technique with a clean example.") }
        binding.chipPrompt2.setOnClickListener { sendPrompt("Give me 3 behavioral interview questions and strong answer tips.") }
        binding.chipPrompt3.setOnClickListener { sendPrompt("Suggest a focused 5-day study sprint plan for DSA and system design.") }

        binding.btnSendPrompt.setOnClickListener {
            val prompt = binding.etAiPrompt.text?.toString()?.trim().orEmpty()
            if (prompt.isNotEmpty()) {
                sendPrompt(prompt)
            }
        }
    }

    private fun sendPrompt(prompt: String) {
        val role = SessionRepository.session.value?.role ?: UserRole.STUDENT
        binding.btnSendPrompt.isEnabled = false
        binding.tvAiSubtitle.text = "Thinking..."
        binding.etAiPrompt.text?.clear()

        viewLifecycleOwner.lifecycleScope.launch {
            val res = AiServiceLocator.gateway.generate(
                AiRequest(
                    stage = "general",
                    feature = AiFeature.CHAT,
                    role = role,
                    prompt = prompt
                )
            )
            if (_binding != null && isAdded) {
                val accent = ContextCompat.getColor(
                    requireContext(),
                    com.edusync.core.designsystem.R.color.edusync_accent
                )
                binding.tvAiReply.text = MarkdownFormatter.format(res.message, accent)
                binding.tvAiSubtitle.text = "Answered via ${res.modelLabel}"
                binding.btnSendPrompt.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
