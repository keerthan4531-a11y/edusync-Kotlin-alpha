package com.edusync.feature.stage4.scorer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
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
        binding.atsScoreRing.setProgressPercent(8, animate = true)

        binding.btnScoreResume.setOnClickListener {
            val text = binding.etResumeText.text?.toString()?.trim().orEmpty()
            binding.tvAtsGradeLabel.text = "Scanning ATS keywords..."
            binding.shimmerScorerResult.visibility = View.VISIBLE
            binding.tvScorerResult.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-4", AiFeature.RESUME_SCORER, UserRole.STUDENT, text)
                )
                if (_binding == null) return@launch
                binding.shimmerScorerResult.visibility = View.GONE
                binding.tvScorerResult.visibility = View.VISIBLE
                binding.tvScorerResult.text = "ATS Score: ${res.message}"
                val parsedScore = Regex("\\b(100|[1-9]\\d)\\s*(?:/100|%|pts|points)?")
                    .find(res.message)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: (74 + (text.length.coerceAtMost(240) / 12)).coerceAtMost(94)
                UiMotionKit.animateNumberCountUp(
                    binding.tvAtsRingPercent,
                    parsedScore,
                    suffix = "%",
                    useGrouping = false
                )
                binding.tvAtsGradeLabel.text = when {
                    parsedScore >= 85 -> "Strong ATS Match"
                    parsedScore >= 70 -> "Good — Polish Impact"
                    else -> "Needs Keyword Boost"
                }
                binding.atsScoreRing.setProgressPercent(parsedScore.coerceIn(10, 100), animate = true)
                UiMotionKit.animateBadgePop(binding.atsScoreRing)
                if (parsedScore >= 75) {
                    Haptics.confirm(binding.atsScoreRing)
                    ConfettiBurstView.trigger(binding.atsScoreRing)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
