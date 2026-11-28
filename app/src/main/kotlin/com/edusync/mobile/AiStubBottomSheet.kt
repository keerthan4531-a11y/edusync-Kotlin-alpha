package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.SessionRepository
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

        binding.btnSendPrompt.setOnClickListener {
            val prompt = binding.etAiPrompt.text?.toString()?.trim().orEmpty()
            if (prompt.isEmpty()) return@setOnClickListener

            val role = SessionRepository.session.value?.role ?: UserRole.STUDENT
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest(
                        stage = "general",
                        feature = AiFeature.CHAT,
                        role = role,
                        prompt = prompt
                    )
                )
                binding.tvAiReply.text = "${res.message}\n(${res.modelLabel})"
                binding.etAiPrompt.text?.clear()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
