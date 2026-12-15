package com.edusync.feature.stage2.coach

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
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentCodeCoachBinding
import kotlinx.coroutines.launch

class CodeCoachFragment : Fragment() {

    private var _binding: FragmentCodeCoachBinding? = null
    private val binding get() = _binding!!
    private var isCoachBusy = false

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

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackCoach)

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        binding.btnCoachHint.setOnClickListener { btn ->
            if (isCoachBusy) return@setOnClickListener
            val code = binding.etCoachCode.text?.toString().orEmpty()
            isCoachBusy = true
            binding.btnCoachHint.isEnabled = false
            binding.btnCoachRun.isEnabled = false
            binding.shimmerCoachOutput.visibility = View.VISIBLE
            binding.tvCoachOutput.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Give a hint for:\n$code")
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isCoachBusy = false
                binding.btnCoachHint.isEnabled = true
                binding.btnCoachRun.isEnabled = true
                binding.shimmerCoachOutput.visibility = View.GONE
                binding.tvCoachOutput.visibility = View.VISIBLE
                result.onSuccess { res ->
                    binding.tvCoachOutput.text = MarkdownFormatter.format(res.message, accentColor)
                    Haptics.nav(btn, dragging = false)
                }.onFailure { err ->
                    binding.tvCoachOutput.text = "AI Coach error: ${err.message ?: "try again"}"
                }
                UiMotionKit.animateBadgePop(binding.tvCoachOutput)
            }
        }

        binding.btnCoachRun.setOnClickListener { btn ->
            if (isCoachBusy) return@setOnClickListener
            val code = binding.etCoachCode.text?.toString().orEmpty()
            isCoachBusy = true
            binding.btnCoachHint.isEnabled = false
            binding.btnCoachRun.isEnabled = false
            binding.shimmerCoachOutput.visibility = View.VISIBLE
            binding.tvCoachOutput.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching { AiServiceLocator.gateway.executeCodeStub("python", code) }
                if (_binding == null || !isAdded) return@launch
                isCoachBusy = false
                binding.btnCoachHint.isEnabled = true
                binding.btnCoachRun.isEnabled = true
                binding.shimmerCoachOutput.visibility = View.GONE
                binding.tvCoachOutput.visibility = View.VISIBLE
                result.onSuccess { res ->
                    binding.tvCoachOutput.text = "Execution: ${res.statusText}"
                    Haptics.confirm(btn)
                    ConfettiBurstView.trigger(btn)
                }.onFailure { err ->
                    binding.tvCoachOutput.text = "Execution error: ${err.message ?: "try again"}"
                }
                UiMotionKit.animateBadgePop(binding.tvCoachOutput)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
