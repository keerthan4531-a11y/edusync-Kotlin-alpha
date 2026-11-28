package com.edusync.feature.stage2.coach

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
import com.edusync.feature.stage2.databinding.FragmentCodeCoachBinding
import kotlinx.coroutines.launch

class CodeCoachFragment : Fragment() {

    private var _binding: FragmentCodeCoachBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeCoachBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackCoach.setOnClickListener { parentFragmentManager.popBackStack() }

        binding.btnCoachHint.setOnClickListener {
            val code = binding.etCoachCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Give a hint for:\n$code")
                )
                binding.tvCoachOutput.text = "AI Coach: ${res.message}"
            }
        }

        binding.btnCoachRun.setOnClickListener {
            val code = binding.etCoachCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                binding.tvCoachOutput.text = "Execution: ${res.statusText}"
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
