package com.edusync.feature.stage3.review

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
import com.edusync.feature.stage3.databinding.FragmentAiCodeReviewBinding
import kotlinx.coroutines.launch

class AiCodeReviewFragment : Fragment() {

    private var _binding: FragmentAiCodeReviewBinding? = null
    private val binding get() = _binding!!
    private var isAuditing = false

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

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackCodeReview)
        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        binding.btnRunAudit.setOnClickListener {
            if (isAuditing) return@setOnClickListener
            val code = binding.etReviewCode.text?.toString()?.trim().orEmpty().ifEmpty { "// empty" }
            isAuditing = true
            binding.btnRunAudit.isEnabled = false
            binding.tvReviewOutput.text = "Audit Status: Reviewing code..."
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-3", AiFeature.CODE_REVIEW, UserRole.STUDENT, code)
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isAuditing = false
                binding.btnRunAudit.isEnabled = true
                result.onSuccess { res ->
                    binding.tvReviewOutput.text = MarkdownFormatter.format(res.message, accentColor)
                }.onFailure { err ->
                    binding.tvReviewOutput.text = "Audit unavailable: ${err.message ?: "try again"}"
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
