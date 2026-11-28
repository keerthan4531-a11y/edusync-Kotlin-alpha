package com.edusync.feature.student.stages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.student.databinding.FragmentLearningPathBinding
import kotlinx.coroutines.launch

class LearningPathFragment : Fragment() {

    private var _binding: FragmentLearningPathBinding? = null
    private val binding get() = _binding!!

    private val taskAdapter = LearningTaskAdapter { task ->
        StudentRepository.toggleTaskCompleted(task.id)
        GlassToast.show(requireContext(), if (!task.completed) "+${task.xpReward} XP earned!" else "Task unmarked")
    }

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

        binding.btnBackStages.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.rvLearningTasks.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = taskAdapter
        }

        binding.btnGeneratePath.setOnClickListener {
            val goals = binding.etPathGoals.text?.toString()?.trim().orEmpty().ifEmpty { "General career growth" }
            viewLifecycleOwner.lifecycleScope.launch {
                val response = AiServiceLocator.gateway.generate(
                    AiRequest(
                        stage = "general",
                        feature = AiFeature.CHAT,
                        role = UserRole.STUDENT,
                        prompt = "Generate custom learning path for: $goals"
                    )
                )
                binding.tvAiPathResult.text = "AI Status: ${response.message}"
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.learningTasks.collect { taskAdapter.submitList(it) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
