package com.edusync.feature.stage4.scorer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage4.databinding.FragmentResumeScorerBinding
import kotlinx.coroutines.launch

class ResumeScorerFragment : Fragment() {

    private var _binding: FragmentResumeScorerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentResumeScorerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackScorer.setOnClickListener { parentFragmentManager.popBackStack() }

        val draft = Stage4Repository.resumeDraft.value
        binding.etResumeText.setText("${draft.fullName} — ${draft.headline}\n${draft.summary}\nSkills: ${draft.skills}")

        binding.btnScoreResume.setOnClickListener {
            val text = binding.etResumeText.text?.toString()?.trim().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-4", AiFeature.RESUME_SCORER, UserRole.STUDENT, text)
                )
                binding.tvScorerResult.text = "ATS Score: ${res.message}"
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
