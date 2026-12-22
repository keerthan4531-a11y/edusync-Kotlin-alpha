package com.edusync.feature.student.stages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.LearningTask
import com.edusync.core.model.UserRole
import com.edusync.feature.student.databinding.FragmentLearningPathBinding
import com.edusync.feature.student.databinding.ItemLearningTaskBinding
import kotlinx.coroutines.launch

class LearningPathFragment : Fragment() {

    private var _binding: FragmentLearningPathBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLearningPathBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackStages.visibility = View.GONE
        } else {
            binding.btnBackStages.setOnClickListener {
                parentFragmentManager.popBackStack()
            }
        }

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        var isGenerating = false
        binding.btnGeneratePath.setOnClickListener {
            if (isGenerating) return@setOnClickListener
            val goals = binding.etPathGoals.text?.toString()?.trim().orEmpty().ifEmpty { "General career growth" }
            isGenerating = true
            binding.btnGeneratePath.isEnabled = false
            binding.btnGeneratePath.text = "Generating Roadmap..."
            binding.tvAiPathResult.text = "AI Status: Building personalized weekly roadmap..."
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest(
                            stage = "general",
                            feature = AiFeature.CHAT,
                            role = UserRole.STUDENT,
                            prompt = "Generate custom learning path for: $goals"
                        )
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isGenerating = false
                binding.btnGeneratePath.isEnabled = true
                binding.btnGeneratePath.text = "Generate AI Path"
                result.onSuccess { response ->
                    binding.tvAiPathResult.text = MarkdownFormatter.format(response.message, accentColor)
                }.onFailure { err ->
                    binding.tvAiPathResult.text = "AI Status: Unable to generate path (${err.message ?: "try again"})"
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                StudentRepository.learningTasks.collect { renderTasks(it) }
            }
        }
    }

    private fun renderTasks(items: List<LearningTask>) {
        val b = _binding ?: return
        val ctx = context ?: return
        val container = b.learningTasksContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        items.forEach { item ->
            val cardBinding = ItemLearningTaskBinding.inflate(inflater, container, false)
            cardBinding.tvTaskTitle.text = item.title
            cardBinding.tvTaskDesc.text = item.description
            cardBinding.tvTaskMeta.text = "${item.category}  •  ${item.difficulty}  •  ${item.timeEstimateMin} min  •  +${item.coinsReward} pts"
            cardBinding.tvTaskStatus.text = if (item.completed) "Done ✓" else "+${item.xpReward} XP"
            val color = if (item.completed) {
                ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
            } else {
                ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
            }
            cardBinding.tvTaskStatus.setTextColor(color)
            cardBinding.root.alpha = if (item.completed) 0.72f else 1f
            cardBinding.root.setOnClickListener {
                PageMotionBlueprint.animateCheckboxBounce(cardBinding.tvTaskStatus)
                StudentRepository.toggleTaskCompleted(item.id)
                GlassToast.show(ctx, if (!item.completed) "+${item.xpReward} XP earned!" else "Task unmarked")
            }
            container.addView(cardBinding.root)
        }
        container.post {
            if (_binding != null && isAdded) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
