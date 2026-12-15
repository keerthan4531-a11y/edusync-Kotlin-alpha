package com.edusync.feature.stage3.ai

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage3.databinding.FragmentProjectAiBinding
import kotlinx.coroutines.launch

class ProjectAiFragment : Fragment() {

    private var _binding: FragmentProjectAiBinding? = null
    private val binding get() = _binding!!
    private var isSending = false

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

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackProjectAi)

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        val runPrompt: (AiFeature, String, String) -> Unit = { feature, promptText, waitLabel ->
            if (!isSending) {
                isSending = true
                binding.btnAskProjectAi.isEnabled = false
                binding.btnGenIdeas.isEnabled = false
                binding.tvProjectAiReply.text = waitLabel
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = runCatching {
                        AiServiceLocator.gateway.generate(
                            AiRequest("stage-3", feature, UserRole.STUDENT, promptText)
                        )
                    }
                    if (_binding == null || !isAdded) return@launch
                    isSending = false
                    binding.btnAskProjectAi.isEnabled = true
                    binding.btnGenIdeas.isEnabled = true
                    result.onSuccess { res ->
                        binding.tvProjectAiReply.text = MarkdownFormatter.format(res.message, accentColor)
                    }.onFailure { err ->
                        binding.tvProjectAiReply.text = "Unable to reach AI Assistant: ${err.message ?: "try again"}"
                    }
                }
            }
        }

        binding.btnAskProjectAi.setOnClickListener {
            val prompt = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty().ifEmpty { "Help with project" }
            runPrompt(AiFeature.CHAT, prompt, "AI Assistant: Thinking...")
        }

        binding.btnGenIdeas.setOnClickListener {
            val topic = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty().ifEmpty { "Fullstack & Mobile" }
            runPrompt(AiFeature.IDEA_GEN, topic, "Idea Generator: Brainstorming...")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
