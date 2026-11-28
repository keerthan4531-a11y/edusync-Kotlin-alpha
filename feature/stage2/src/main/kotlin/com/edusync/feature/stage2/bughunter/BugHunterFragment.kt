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

        binding.btnBackBug.setOnClickListener { parentFragmentManager.popBackStack() }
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
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                binding.tvBugStatus.text = "Verification: ${res.statusText}"
            }
        }

        binding.btnBugAiNext.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Generate ${difficulties[diffIdx]} bug challenge")
                )
                binding.tvBugStatus.text = "AI Next Bug: ${res.message}"
            }
        }

        binding.btnBugEfficiency.setOnClickListener {
            val code = binding.etBugCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Analyze efficiency:\n$code")
                )
                binding.tvBugStatus.text = "Efficiency Report: ${res.message}"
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
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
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
