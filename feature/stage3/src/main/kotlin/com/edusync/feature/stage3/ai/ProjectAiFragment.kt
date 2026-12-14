package com.edusync.feature.stage3.ai

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage3.databinding.FragmentProjectAiBinding
import kotlinx.coroutines.launch

class ProjectAiFragment : Fragment() {

    private var _binding: FragmentProjectAiBinding? = null
    private val binding get() = _binding!!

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

        binding.btnBackProjectAi.setOnClickListener { parentFragmentManager.popBackStack() }

        binding.btnAskProjectAi.setOnClickListener {
            val prompt = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty().ifEmpty { "Help with project" }
            binding.tvProjectAiReply.text = "AI Assistant: Thinking..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-3", AiFeature.CHAT, UserRole.STUDENT, prompt)
                )
                if (_binding == null) return@launch
                binding.tvProjectAiReply.text = "AI Assistant: ${res.message}"
            }
        }

        binding.btnGenIdeas.setOnClickListener {
            val topic = binding.etProjectAiPrompt.text?.toString()?.trim().orEmpty().ifEmpty { "Fullstack & Mobile" }
            binding.tvProjectAiReply.text = "Idea Generator: Brainstorming..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-3", AiFeature.IDEA_GEN, UserRole.STUDENT, topic)
                )
                if (_binding == null) return@launch
                binding.tvProjectAiReply.text = "Idea Generator: ${res.message}"
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
