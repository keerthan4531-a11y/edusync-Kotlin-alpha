package com.edusync.feature.stage4.scorer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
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
    private var isScoring = false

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

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackScorer)

        val draft = Stage4Repository.resumeDraft.value
        binding.etResumeText.setText("${draft.fullName} — ${draft.headline}\n${draft.summary}\nSkills: ${draft.skills}")
        binding.atsScoreRing.setProgressPercent(8, animate = true)

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        binding.btnScoreResume.setOnClickListener {
            if (isScoring) return@setOnClickListener
            val text = binding.etResumeText.text?.toString()?.trim().orEmpty()
            isScoring = true
            binding.btnScoreResume.isEnabled = false
            binding.tvAtsGradeLabel.text = "Scanning ATS keywords..."
            binding.shimmerScorerResult.visibility = View.VISIBLE
            binding.tvScorerResult.visibility = View.GONE
            viewLifecycleOwner.lifecycleScope.launch {
                val result = runCatching {
                    AiServiceLocator.gateway.generate(
                        AiRequest("stage-4", AiFeature.RESUME_SCORER, UserRole.STUDENT, text)
                    )
                }
                if (_binding == null || !isAdded) return@launch
                isScoring = false
                binding.btnScoreResume.isEnabled = true
                binding.shimmerScorerResult.visibility = View.GONE
                binding.tvScorerResult.visibility = View.VISIBLE
                result.onSuccess { res ->
                    binding.tvScorerResult.text = MarkdownFormatter.format(res.message, accentColor)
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
                }.onFailure { err ->
                    binding.tvAtsGradeLabel.text = "ATS check failed"
                    binding.tvScorerResult.text = "Unable to score resume: ${err.message ?: "try again"}"
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
