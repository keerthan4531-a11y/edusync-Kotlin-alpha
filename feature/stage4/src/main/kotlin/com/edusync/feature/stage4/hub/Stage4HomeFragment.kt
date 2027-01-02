package com.edusync.feature.stage4.hub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AlumniMember
import com.edusync.core.model.JobOpeningItem
import com.edusync.core.model.LinkedInChecklistItem
import com.edusync.core.model.ResumeDraft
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Polished Stage 4 ("Career & Placement") Hub matching Stage 1, Stage 2, and Stage 3.
 *
 * - Top bar shows `< | Stage 4`; body renders one bold heading (`Career & Placement`), zero eyebrow/subtitle/dots.
 * - Readiness card displays REAL computed progress from `Stage4Repository` (zero hardcoded `78%` or `unlock 90%`).
 * - Hero `Job Portal` card uses translucent dark-glass + floating untinted 76dp 3D briefcase + divider + `Browse ›`.
 * - Uniform 152dp 2-column grids (6 cards, Logo + Heading ONLY) and 70dp grouped rows (3 rows, zero descriptions).
 * - All 10 tools wired to cohesive transparent frosted ice-blue & brushed silver 3D PNGs (untinted).
 */
class Stage4HomeFragment : Fragment() {

    private var _binding: FragmentStage4HomeBinding? = null
    private val binding get() = _binding!!

    private var savedScrollY = 0
    private var animatedRingOnce = false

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

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackFromStage4,
            minTopDp = 104,
            minBottomDp = 148
        )

        binding.stage4ReadinessRing.setStrokeWidthDp(6f)
        binding.tvCareerToolsCount.text = TOTAL_STAGE4_TOOLS.toString()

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
        binding.ptrStage4Home.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                if (EduSyncApiClient.hasToken()) {
                    runCatching { Stage4Repository.syncFromBackend() }
                }
                _binding?.ptrStage4Home?.finishRefreshing()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage4Repository.jobs,
                    Stage4Repository.linkedInItems,
                    Stage4Repository.resumeDraft,
                    Stage4Repository.alumni
                ) { jobs, linkedIn, resume, alumni ->
                    ReadinessSnapshot(jobs, linkedIn, resume, alumni)
                }.collect { snap ->
                    if (_binding == null) return@collect
                    bindReadiness(snap)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollStage4Home?.post { _binding?.scrollStage4Home?.scrollTo(0, restoreY) }
        }
    }

    private fun bindReadiness(snap: ReadinessSnapshot) {
        val b = _binding ?: return
        val appliedCount = snap.jobs.count { it.applied }
        val openCount = snap.jobs.count { !it.applied }

        b.tvCareerAppsCount.text = appliedCount.toString()
        if (openCount > 0) {
            b.tvStage4JobsOpen.text = "$openCount OPEN"
            b.tvStage4JobsOpen.visibility = View.VISIBLE
        } else {
            b.tvStage4JobsOpen.visibility = View.GONE
        }

        val liRatio = if (snap.linkedIn.isEmpty()) 0f else snap.linkedIn.count { it.checked }.toFloat() / snap.linkedIn.size
        val resumeFields = listOf(
            snap.resume.fullName,
            snap.resume.headline,
            snap.resume.skills,
            snap.resume.projects,
            snap.resume.summary
        )
        val resumeRatio = resumeFields.count { it.isNotBlank() }.toFloat() / resumeFields.size
        val appliedScore = when {
            appliedCount >= 2 -> 25
            appliedCount == 1 -> 12
            else -> 0
        }
        val alumniScore = if (snap.alumni.any { it.connected }) 15 else 0
        val pct = (liRatio * 30f + resumeRatio * 30f + appliedScore + alumniScore).toInt().coerceIn(0, 100)

        b.tvReadinessPercent.text = "$pct%"
        b.stage4ReadinessRing.setProgressPercent(pct, animate = !animatedRingOnce)
        animatedRingOnce = true

        b.tvReadinessSubtitle.text = when {
            pct == 0 -> "Complete a checklist or apply to build readiness"
            pct < 50 -> "Keep completing career tools to raise readiness"
            pct < 90 -> "Strong progress toward campus placement drives"
            else -> "Ready for campus placement drives"
        }
    }

    private fun openModule(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollStage4Home?.scrollY ?: savedScrollY
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollStage4Home?.scrollY ?: savedScrollY
        super.onDestroyView()
        _binding = null
    }

    private data class ReadinessSnapshot(
        val jobs: List<JobOpeningItem>,
        val linkedIn: List<LinkedInChecklistItem>,
        val resume: ResumeDraft,
        val alumni: List<AlumniMember>
    )

    companion object {
        private const val TOTAL_STAGE4_TOOLS = 10
    }
}
