package com.edusync.feature.student.home

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.databinding.FragmentStudentHomeBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.stages.LearningPathFragment
import com.edusync.feature.student.stages.StagesFragment
import kotlinx.coroutines.launch

class StudentHomeFragment : Fragment() {

    private var _binding: FragmentStudentHomeBinding? = null
    private val binding get() = _binding!!

    private val badgesAdapter = BadgesAdapter()
    private val leaderboardAdapter = LeaderboardAdapter()
    private var sortByXpDesc = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStudentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (com.edusync.core.designsystem.ThemeManager.isDarkMode(requireContext())) {
            val screenPaint = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            binding.ivXpCrystal.setLayerType(View.LAYER_TYPE_HARDWARE, screenPaint)
            binding.ivPointsCoin.setLayerType(View.LAYER_TYPE_HARDWARE, screenPaint)
        } else {
            val radius = 12f * resources.displayMetrics.density
            listOf(binding.ivXpCrystal, binding.ivPointsCoin).forEach { iv ->
                iv.setLayerType(View.LAYER_TYPE_NONE, null)
                iv.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
                iv.clipToOutline = true
            }
        }

        binding.rvPromoSlider.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = PromoSliderAdapter(StudentRepository.promoSlides)
            onFlingListener = null
            PagerSnapHelper().attachToRecyclerView(this)
        }
        binding.rvBadges.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = badgesAdapter
        }
        binding.rvLeaderboard.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = leaderboardAdapter
        }

        binding.challengeEasyRow.setOnClickListener {
            StudentRepository.completeDailyChallenge("easy")
            GlassToast.show(requireContext(), "Easy Challenge completed! +10 pts")
        }
        binding.challengeMediumRow.setOnClickListener {
            StudentRepository.completeDailyChallenge("medium")
            GlassToast.show(requireContext(), "Medium Challenge completed! +30 pts")
        }
        binding.challengeHardRow.setOnClickListener {
            StudentRepository.completeDailyChallenge("hard")
            GlassToast.show(requireContext(), "Hard Challenge completed! +50 pts")
        }

        binding.btnSortLeaderboard.setOnClickListener {
            sortByXpDesc = !sortByXpDesc
            binding.btnSortLeaderboard.text = if (sortByXpDesc) "Sort: XP" else "Sort: Level"
            val list = StudentRepository.leaderboard.value
            val sorted = if (sortByXpDesc) list.sortedByDescending { it.xp } else list.sortedByDescending { it.level }
            leaderboardAdapter.submitList(sorted)
        }

        val navigate: (Fragment, String) -> Unit = { target, tag ->
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }
        binding.quickStages.setOnClickListener { navigate(StagesFragment(), "stages") }
        binding.quickClasses.setOnClickListener { navigate(ClassroomsFragment(), "classes") }
        binding.quickPath.setOnClickListener { navigate(LearningPathFragment(), "path") }
        binding.quickAlerts.setOnClickListener { navigate(NotificationsFragment(), "alerts") }
        binding.focusTaskAssignment.setOnClickListener { navigate(ClassroomsFragment(), "classes") }
        binding.focusTaskSprint.setOnClickListener { navigate(StagesFragment(), "stages") }

        viewLifecycleOwner.lifecycleScope.launch {
            SessionRepository.session.collect { session ->
                if (session != null) {
                    val firstName = session.name.substringBefore(" ").ifBlank { session.name }
                    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                    val greeting = when {
                        hour < 12 -> "Good morning"
                        hour < 17 -> "Good afternoon"
                        else -> "Good evening"
                    }
                    binding.tvHomeGreeting.text = "$greeting, $firstName"
                    binding.tvHomeSubGreeting.text = "${session.departmentName} • Ready to level up today"
                    val level = (session.xp / 500) + 1
                    binding.tvHomeLevelBadge.text = "LV $level"
                    binding.tvXpValue.text = "${session.xp}"
                    binding.tvCoinsValue.text = "${session.coins} • ${session.currentStreak}d"
                    val weekly = (session.xp % 1000).coerceAtLeast(250)
                    binding.tvWeeklyGoalValue.text = "$weekly / 1000 XP"
                    binding.pbWeeklyGoal.progress = (weekly * 100) / 1000
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.dailyChallenges.collect { status ->
                val done = status.doneCount
                binding.tvChallengeProgress.text = if (status.allComplete) "+${status.xpAwarded} XP!" else "$done/3 done"
                binding.pbChallenges.progress = (done * 100) / 3
                binding.tvEasyStatus.text = if (status.easy.isDone) "Done " else "+10 pts"
                binding.tvMediumStatus.text = if (status.medium.isDone) "Done " else "+30 pts"
                binding.tvHardStatus.text = if (status.hard.isDone) "Done " else "+50 pts"
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.badges.collect { badgesAdapter.submitList(it) }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.leaderboard.collect { leaderboardAdapter.submitList(it) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
