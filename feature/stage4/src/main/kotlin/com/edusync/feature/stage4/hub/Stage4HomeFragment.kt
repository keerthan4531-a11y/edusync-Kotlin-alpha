package com.edusync.feature.stage4.hub

import android.graphics.Outline
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.feature.stage4.alumni.AlumniNetworkFragment
import com.edusync.feature.stage4.aptitude.AptitudeTestsFragment
import com.edusync.feature.stage4.databinding.FragmentStage4HomeBinding
import com.edusync.feature.stage4.interview.MockInterviewFragment
import com.edusync.feature.stage4.jobs.JobPortalFragment
import com.edusync.feature.stage4.leaderboard.HiringLeaderboardFragment
import com.edusync.feature.stage4.linkedin.LinkedInChecklistFragment
import com.edusync.feature.stage4.matcher.JobMatcherFragment
import com.edusync.feature.stage4.portfolio.PortfolioFragment
import com.edusync.feature.stage4.resume.ResumeBuilderFragment
import com.edusync.feature.stage4.scorer.ResumeScorerFragment
import kotlinx.coroutines.launch

class Stage4HomeFragment : Fragment() {

    private var _binding: FragmentStage4HomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage4HomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Animate placement readiness circular gauge
        binding.stage4ReadinessRing.setStrokeWidthDp(6f)
        binding.stage4ReadinessRing.setProgressPercent(78, animate = true)

        // Apply crisp rounded editorial clipping to Stage 4 photography banners & thumbnails
        clipRounded(binding.cardJobPortal, 20f)
        clipRounded(binding.ivStage4Interview, 14f)
        clipRounded(binding.ivStage4Portfolio, 14f)
        clipRounded(binding.ivStage4Resume, 10f)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackFromStage4)
        binding.cardJobPortal.setOnClickListener { openModule(JobPortalFragment()) }
        binding.cardMockInterview.setOnClickListener { openModule(MockInterviewFragment()) }
        binding.cardPortfolio.setOnClickListener { openModule(PortfolioFragment()) }
        binding.cardJobMatcher.setOnClickListener { openModule(JobMatcherFragment()) }
        binding.cardLinkedIn.setOnClickListener { openModule(LinkedInChecklistFragment()) }
        binding.cardHiringBoard.setOnClickListener { openModule(HiringLeaderboardFragment()) }
        binding.cardResumeBuilder.setOnClickListener { openModule(ResumeBuilderFragment()) }
        binding.cardAlumni.setOnClickListener { openModule(AlumniNetworkFragment()) }
        binding.cardAptitude.setOnClickListener { openModule(AptitudeTestsFragment()) }
        binding.cardResumeScorer.setOnClickListener { openModule(ResumeScorerFragment()) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage4Repository.jobs.collect { list ->
                    binding.tvCareerAppsCount.text = list.count { it.applied }.toString()
                }
            }
        }
    }

    private fun clipRounded(target: View, radiusDp: Float) {
        val radiusPx = radiusDp * resources.displayMetrics.density
        target.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        target.clipToOutline = true
    }

    private fun openModule(fragment: Fragment) {
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
