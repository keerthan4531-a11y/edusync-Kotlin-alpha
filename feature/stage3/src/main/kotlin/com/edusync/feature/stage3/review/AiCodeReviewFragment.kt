package com.edusync.feature.stage3.review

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
import com.edusync.feature.stage3.databinding.FragmentAiCodeReviewBinding
import kotlinx.coroutines.launch

class AiCodeReviewFragment : Fragment() {

    private var _binding: FragmentAiCodeReviewBinding? = null
    private val binding get() = _binding!!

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

        binding.btnBackCodeReview.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnRunAudit.setOnClickListener {
            val code = binding.etReviewCode.text?.toString()?.trim().orEmpty().ifEmpty { "// empty" }
            binding.tvReviewOutput.text = "Audit Status: Reviewing code..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-3", AiFeature.CODE_REVIEW, UserRole.STUDENT, code)
                )
                if (_binding == null) return@launch
                binding.tvReviewOutput.text = "Audit Status: ${res.message}"
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
