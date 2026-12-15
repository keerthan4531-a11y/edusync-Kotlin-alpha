package com.edusync.feature.stage2.arena

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.CodingChallenge
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentCodingArenaBinding
import kotlinx.coroutines.launch

class CodingArenaFragment : Fragment() {

    private var _binding: FragmentCodingArenaBinding? = null
    private val binding get() = _binding!!

    private var selectedChallenge: CodingChallenge = Stage2Repository.codingChallenges.first()
    private var selectedLanguage = "python"
    private var isArenaBusy = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodingArenaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackArena)
        binding.btnToggleLang.setOnClickListener {
            selectedLanguage = if (selectedLanguage == "python") "javascript" else "python"
            binding.btnToggleLang.text = if (selectedLanguage == "python") "Python" else "JavaScript"
            binding.etArenaCode.setText(selectedChallenge.initialCode[selectedLanguage].orEmpty())
        }

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        binding.btnArenaRun.setOnClickListener { btn ->
            if (isArenaBusy) return@setOnClickListener
            val code = binding.etArenaCode.text?.toString().orEmpty()
            isArenaBusy = true
            binding.btnArenaRun.isEnabled = false
            binding.btnArenaReview.isEnabled = false
            binding.shimmerArenaOutput.visibility = View.VISIBLE
            binding.tvArenaOutput.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching { AiServiceLocator.gateway.executeCodeStub(selectedLanguage, code) }
                if (_binding == null || !isAdded) return@launch
                isArenaBusy = false
                binding.btnArenaRun.isEnabled = true
                binding.btnArenaReview.isEnabled = true
                binding.shimmerArenaOutput.visibility = View.GONE
                binding.tvArenaOutput.visibility = View.VISIBLE
                result.onSuccess { res ->
                    binding.tvArenaOutput.text = "Execution: ${res.statusText}"
                    Haptics.confirm(btn)
                    ConfettiBurstView.trigger(btn)
                }.onFailure { err ->
                    binding.tvArenaOutput.text = "Execution error: ${err.message ?: "try again"}"
                }
                UiMotionKit.animateBadgePop(binding.tvArenaOutput)
            }
        }

        binding.btnArenaReview.setOnClickListener { btn ->
            if (isArenaBusy) return@setOnClickListener
            val code = binding.etArenaCode.text?.toString().orEmpty()
            isArenaBusy = true
            binding.btnArenaRun.isEnabled = false
            binding.btnArenaReview.isEnabled = false
            binding.shimmerArenaOutput.visibility = View.VISIBLE
            binding.tvArenaOutput.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, code)
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isArenaBusy = false
                binding.btnArenaRun.isEnabled = true
                binding.btnArenaReview.isEnabled = true
                binding.shimmerArenaOutput.visibility = View.GONE
                binding.tvArenaOutput.visibility = View.VISIBLE
                result.onSuccess { res ->
                    binding.tvArenaOutput.text = MarkdownFormatter.format(res.message, accentColor)
                    Haptics.nav(btn, dragging = false)
                }.onFailure { err ->
                    binding.tvArenaOutput.text = "AI Review unavailable: ${err.message ?: "try again"}"
                }
                UiMotionKit.animateBadgePop(binding.tvArenaOutput)
            }
        }

        renderProblemPills()
        bindChallenge()
    }

    private fun renderProblemPills() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.arenaProblemPills.removeAllViews()
        Stage2Repository.codingChallenges.forEach { ch ->
            val selected = ch.id == selectedChallenge.id
            val pill = TextView(ctx).apply {
                text = "${ch.title} (${ch.difficulty})"
                textSize = 12f
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    selectedChallenge = ch
                    renderProblemPills()
                    bindChallenge()
                }
            }
            binding.arenaProblemPills.addView(pill)
            ThemeManager.applySelectableTab(pill, selected = selected)
        }
    }

    private fun bindChallenge() {
        binding.tvProblemTitle.text = "${selectedChallenge.title} • +${selectedChallenge.rewardXp} XP"
        val cases = selectedChallenge.testCases.joinToString("\n") { "Input: ${it.first} → Output: ${it.second}" }
        binding.tvProblemDesc.text = "${selectedChallenge.description}\n\nTest Cases:\n$cases"
        binding.etArenaCode.setText(selectedChallenge.initialCode[selectedLanguage].orEmpty())
        binding.tvArenaOutput.text = "Output: Ready"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
