package com.edusync.feature.stage2.bughunter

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
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentBugHunterBinding
import kotlinx.coroutines.launch

class BugHunterFragment : Fragment() {

    private var _binding: FragmentBugHunterBinding? = null
    private val binding get() = _binding!!

    private var currentIdx = 0
    private val difficulties = listOf("Easy", "Medium", "Hard")
    private var diffIdx = 1

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBugHunterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackBug)
        binding.btnBugDifficulty.setOnClickListener {
            diffIdx = (diffIdx + 1) % difficulties.size
            binding.btnBugDifficulty.text = difficulties[diffIdx]
        }

        binding.btnBugHint.setOnClickListener {
            val bug = Stage2Repository.bugChallenges[currentIdx]
            binding.tvBugStatus.text = "Hint (Line ${bug.bugLine}): ${bug.hint}"
        }

        binding.btnBugReset.setOnClickListener {
            val bug = Stage2Repository.bugChallenges[currentIdx]
            binding.etBugCode.setText(bug.buggyCode)
            binding.tvBugStatus.text = "Code reset."
        }

        binding.btnBugVerify.setOnClickListener {
            val code = binding.etBugCode.text?.toString().orEmpty()
            val bug = Stage2Repository.bugChallenges[currentIdx]
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                if (_binding == null) return@launch
                binding.tvBugStatus.text = "Verification: ${res.statusText}"
                val unchanged = code.trim() == bug.buggyCode.trim()
                val passed = !unchanged && !res.statusText.contains("error", ignoreCase = true) &&
                    !res.statusText.contains("fail", ignoreCase = true)
                if (passed) {
                    binding.tvBugStatus.setTextColor(
                        ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.stage_3_color)
                    )
                    PageMotionBlueprint.animateRightPop(binding.tvBugStatus, binding.btnBugVerify)
                } else {
                    binding.tvBugStatus.setTextColor(
                        ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.color_danger_action)
                    )
                    PageMotionBlueprint.animateWrongShake(binding.tvBugStatus)
                }
            }
        }

        val accentColor = ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.edusync_accent)
        var isAiGenerating = false
        binding.btnBugAiNext.setOnClickListener {
            if (isAiGenerating) return@setOnClickListener
            isAiGenerating = true
            binding.btnBugAiNext.isEnabled = false
            binding.btnBugEfficiency.isEnabled = false
            binding.tvBugStatus.text = "Generating AI bug challenge..."
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Generate ${difficulties[diffIdx]} bug challenge")
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isAiGenerating = false
                binding.btnBugAiNext.isEnabled = true
                binding.btnBugEfficiency.isEnabled = true
                result.onSuccess { res ->
                    binding.tvBugStatus.text = com.edusync.core.designsystem.MarkdownFormatter.format(res.message, accentColor)
                }.onFailure { err ->
                    binding.tvBugStatus.text = "AI Bug generator error: ${err.message ?: "try again"}"
                }
            }
        }

        binding.btnBugEfficiency.setOnClickListener {
            if (isAiGenerating) return@setOnClickListener
            val code = binding.etBugCode.text?.toString().orEmpty()
            isAiGenerating = true
            binding.btnBugAiNext.isEnabled = false
            binding.btnBugEfficiency.isEnabled = false
            binding.tvBugStatus.text = "Analyzing code efficiency..."
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Analyze efficiency:\n$code")
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isAiGenerating = false
                binding.btnBugAiNext.isEnabled = true
                binding.btnBugEfficiency.isEnabled = true
                result.onSuccess { res ->
                    binding.tvBugStatus.text = com.edusync.core.designsystem.MarkdownFormatter.format(res.message, accentColor)
                }.onFailure { err ->
                    binding.tvBugStatus.text = "Efficiency analysis failed: ${err.message ?: "try again"}"
                }
            }
        }

        renderBugPills()
        bindBug()
    }

    private fun renderBugPills() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.bugChallengePills.removeAllViews()
        Stage2Repository.bugChallenges.forEachIndexed { idx, bug ->
            val selected = idx == currentIdx
            val pill = TextView(ctx).apply {
                text = bug.title
                textSize = 12f
                setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    currentIdx = idx
                    renderBugPills()
                    bindBug()
                }
            }
            binding.bugChallengePills.addView(pill)
            ThemeManager.applySelectableTab(pill, selected = selected)
        }
    }

    private fun bindBug() {
        val bug = Stage2Repository.bugChallenges[currentIdx]
        binding.tvBugTitle.text = "${bug.title} (${bug.difficulty})"
        binding.tvBugDesc.text = "${bug.description} • Expected Output: ${bug.expectedOutput}"
        binding.etBugCode.setText(bug.buggyCode)
        binding.tvBugStatus.text = "Fix the bug and tap Verify Fix"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
