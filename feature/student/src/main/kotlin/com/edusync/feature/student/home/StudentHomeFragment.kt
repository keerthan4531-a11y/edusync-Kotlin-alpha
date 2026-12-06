package com.edusync.feature.student.home

import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.BadgeItem
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.databinding.FragmentStudentHomeBinding
import com.edusync.feature.student.databinding.LayoutHomeCommunitySectionBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.stages.LearningPathFragment
import com.edusync.feature.student.stages.StagesFragment
import kotlinx.coroutines.launch
import java.text.NumberFormat

class StudentHomeFragment : Fragment() {

    private var _binding: FragmentStudentHomeBinding? = null
    private val binding get() = _binding!!
    private var communityBinding: LayoutHomeCommunitySectionBinding? = null

    private val badgesAdapter = BadgesAdapter()
    private val leaderboardAdapter = LeaderboardAdapter()
    private var sortByXpDesc = true
    private var latestBadges: List<BadgeItem> = emptyList()
    private var latestLeaderboard: List<LeaderboardEntry> = emptyList()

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

        if (ThemeManager.isLiquidGlass(requireContext())) {
            val screenPaint = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            LowRamRenderGuard.applySafeScreenBlend(binding.ivXpCrystal, screenPaint)
            LowRamRenderGuard.applySafeScreenBlend(binding.ivPointsCoin, screenPaint)
        } else {
            val density = resources.displayMetrics.density
            val radius = 8f * density
            val isLight = ThemeManager.isLightNeumorphism(requireContext())
            listOf(binding.ivXpCrystal, binding.ivPointsCoin).forEach { iv ->
                iv.setLayerType(View.LAYER_TYPE_NONE, null)
                iv.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
                iv.clipToOutline = true
                iv.foreground = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = radius
                    setColor(0x00000000)
                    setStroke(
                        (0.85f * density).toInt().coerceAtLeast(1),
                        if (isLight) 0x220B1220 else 0x20FFFFFF
                    )
                }
            }
        }

        val navigate: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        binding.rvPromoSlider.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = PromoSliderAdapter(StudentRepository.promoSlides) {
                Haptics.nav(this, dragging = false)
                navigate(StagesFragment(), "stages")
            }
            onFlingListener = null
            PagerSnapHelper().attachToRecyclerView(this)
        }
        binding.promoPageIndicator.attachToRecyclerView(
            binding.rvPromoSlider,
            StudentRepository.promoSlides.size
        )
        PageMotionBlueprint.attachPromoScaleFocus(binding.rvPromoSlider)

        // Lazily inflate below-the-fold Badges & College Leaderboard after frame 1 for fast 2GB RAM startup
        LazySectionInflator.inflateAfterFirstFrame(binding.root, binding.stubHomeCommunity) { inflated ->
            if (_binding == null || !isAdded) return@inflateAfterFirstFrame
            val cb = LayoutHomeCommunitySectionBinding.bind(inflated)
            communityBinding = cb
            cb.rvBadges.apply {
                layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
                adapter = badgesAdapter
            }
            cb.rvLeaderboard.apply {
                layoutManager = LinearLayoutManager(requireContext())
                adapter = leaderboardAdapter
            }
            cb.btnSortLeaderboard.setOnClickListener {
                Haptics.nav(it, dragging = false)
                sortByXpDesc = !sortByXpDesc
                cb.btnSortLeaderboard.text = if (sortByXpDesc) "Sort: XP" else "Sort: Level"
                renderLeaderboard(latestLeaderboard)
            }
            if (latestBadges.isNotEmpty()) {
                badgesAdapter.submitList(latestBadges)
            }
            if (latestLeaderboard.isNotEmpty()) {
                renderLeaderboard(latestLeaderboard)
            }
        }

        binding.challengeEasyRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("easy")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(requireContext(), "Warmup completed! +10 pts")
            } else {
                GlassToast.show(requireContext(), "Already completed today ✓")
            }
        }
        binding.challengeMediumRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("medium")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(requireContext(), "Core Practice completed! +30 pts")
            } else {
                GlassToast.show(requireContext(), "Already completed today ✓")
            }
        }
        binding.challengeHardRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("hard")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(requireContext(), "Deep Focus completed! +50 pts")
            } else {
                GlassToast.show(requireContext(), "Already completed today ✓")
            }
        }

        binding.btnContinueHero.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(StagesFragment(), "stages")
        }
        binding.quickStages.setOnClickListener { navigate(StagesFragment(), "stages") }
        binding.quickClasses.setOnClickListener { navigate(ClassroomsFragment(), "classes") }
        binding.quickPath.setOnClickListener { navigate(LearningPathFragment(), "path") }
        binding.quickAlerts.setOnClickListener { navigate(NotificationsFragment(), "alerts") }
        binding.focusTaskAssignment.setOnClickListener { navigate(ClassroomsFragment(), "classes") }

        val streakDots = listOf(
            binding.streakDot0,
            binding.streakDot1,
            binding.streakDot2,
            binding.streakDot3,
            binding.streakDot4,
            binding.streakDot5,
            binding.streakDot6
        )

        // 1. Live Session telemetry + Hero + Streak + Stages count + Leaderboard rank sync
        viewLifecycleOwner.lifecycleScope.launch {
            SessionRepository.session.collect { session ->
                if (session != null) {
                    val nf = NumberFormat.getInstance()
                    val firstName = session.name.substringBefore(" ").ifBlank { session.name }
                    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                    val greeting = when {
                        hour < 12 -> "Good morning"
                        hour < 17 -> "Good afternoon"
                        else -> "Good evening"
                    }
                    binding.tvHomeGreeting.text = "$greeting, $firstName"
                    binding.tvHomeSubGreeting.text = "TODAY  •  ${session.departmentName.uppercase()}"

                    val level = (session.xp / 500) + 1
                    val intoLevel = session.xp % 500
                    val ringPercent = ((intoLevel * 100) / 500).coerceIn(8, 100)

                    binding.tvHomeLevelBadge.text = "LV $level"
                    binding.tvRingLevel.text = "LV $level"
                    binding.tvRingPercent.text = "$ringPercent% XP"
                    binding.xpRingHome.setProgressPercent(ringPercent, animate = true)

                    UiMotionKit.animateNumberCountUp(binding.tvXpValue, session.xp)
                    UiMotionKit.animateNumberCountUp(binding.tvCoinsValue, session.coins)
                    UiMotionKit.animateNumberCountUp(binding.tvHeroStreak, session.currentStreak, suffix = "d", useGrouping = false)

                    val unlockedStages = LearningStage.entries.count { session.xp >= it.unlockXp }
                    binding.tvQuickStagesMeta.text = "$unlockedStages/4 unlocked"

                    val activeDays = session.currentStreak.coerceIn(0, 7)
                    binding.tvStreakTitle.text = "${session.currentStreak}-Day Streak"
                    binding.tvStreakBadge.text = when {
                        session.currentStreak >= 7 -> "Perfect Week"
                        session.currentStreak >= 3 -> "On Fire"
                        session.currentStreak > 0 -> "Active today"
                        else -> "Start today"
                    }
                    val isDarkNeu = com.edusync.core.designsystem.ThemeManager.isDarkNeumorphism(requireContext())
                    val density = resources.displayMetrics.density
                    streakDots.forEachIndexed { idx, dotView ->
                        val isActive = idx < activeDays
                        if (isDarkNeu) {
                            (dotView.parent as? ViewGroup)?.apply {
                                clipChildren = false
                                clipToPadding = false
                            }
                            dotView.background = if (isActive) {
                                com.edusync.core.designsystem.glass.LuminousGlowDrawable(
                                    com.edusync.core.designsystem.glass.LuminousGlowDrawable.Style.STREAK_DOT,
                                    density
                                )
                            } else {
                                com.edusync.core.designsystem.glass.DarkNeumorphicDrawable(
                                    com.edusync.core.designsystem.glass.DarkNeumorphicDrawable.Style.PRESSED,
                                    999f * density,
                                    density
                                )
                            }
                        } else {
                            dotView.setBackgroundResource(
                                if (isActive) DesignR.drawable.bg_streak_dot_active
                                else DesignR.drawable.bg_streak_dot_inactive
                            )
                        }
                        dotView.text = if (isActive) "✓" else ""
                    }

                    val weekly = (session.xp % 1000).coerceAtLeast(250)
                    binding.tvWeeklyGoalValue.text = "$weekly / 1000 XP"
                    binding.pbWeeklyGoal.progress = (weekly * 100) / 1000

                    if (latestLeaderboard.isNotEmpty()) {
                        renderLeaderboard(latestLeaderboard)
                    }
                }
            }
        }

        // 2. Live 2x2 Quick Bento mini counts + Due Today assignment spotlight
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomRepository.classrooms.collect { classes ->
                binding.tvQuickClassesMeta.text = "${classes.size} active"
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomRepository.assignments.collect { assignments ->
                val pending = assignments.firstOrNull { it.submission == null }
                if (pending != null) {
                    binding.tvFocusAssignmentTitle.text = pending.title
                    binding.tvFocusAssignmentMeta.text = "${pending.dueDate}  •  Classroom  •  +${pending.xpReward} XP"
                } else {
                    binding.tvFocusAssignmentTitle.text = "All Classroom Tasks Submitted ✓"
                    binding.tvFocusAssignmentMeta.text = "Check grades & announcements"
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.learningTasks.collect { tasks ->
                val pendingCount = tasks.count { !it.completed }
                binding.tvQuickPathMeta.text = if (pendingCount > 0) "$pendingCount pending" else "All done ✓"
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            MailAndNotifRepository.notifications.collect { items ->
                val unread = items.count { it.isNew }
                binding.tvQuickAlertsMeta.text = if (unread > 0) "$unread new" else "All caught up"
                binding.tvQuickAlertsMeta.setTextColor(
                    ContextCompat.getColor(
                        requireContext(),
                        if (unread > 0) DesignR.color.xp_gold else DesignR.color.mobile_color_on_surface_secondary
                    )
                )
            }
        }

        // 3. Daily Challenges inside unified Today's Plan
        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.dailyChallenges.collect { status ->
                val done = status.doneCount
                binding.tvChallengeProgress.text = if (status.allComplete) "+${status.xpAwarded} XP!" else "$done/3 done"
                binding.pbChallenges.progress = (done * 100) / 3
                binding.tvEasyStatus.text = if (status.easy.isDone) "Done ✓" else "+10 pts"
                binding.tvMediumStatus.text = if (status.medium.isDone) "Done ✓" else "+30 pts"
                binding.tvHardStatus.text = if (status.hard.isDone) "Done ✓" else "+50 pts"
                binding.challengeEasyRow.alpha = if (status.easy.isDone) 0.65f else 1f
                binding.challengeMediumRow.alpha = if (status.medium.isDone) 0.65f else 1f
                binding.challengeHardRow.alpha = if (status.hard.isDone) 0.65f else 1f
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.badges.collect { list ->
                latestBadges = list
                badgesAdapter.submitList(list)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.leaderboard.collect { list ->
                latestLeaderboard = list
                renderLeaderboard(list)
            }
        }
    }

    private fun renderLeaderboard(list: List<LeaderboardEntry>) {
        val cb = communityBinding ?: return
        val currentSession = SessionRepository.session.value
        val syncedList = if (currentSession != null) {
            list.map { entry ->
                if (entry.id == currentSession.id) {
                    val liveLevel = (currentSession.xp / 500) + 1
                    entry.copy(xp = currentSession.xp, level = liveLevel)
                } else {
                    entry
                }
            }
        } else {
            list
        }

        val sorted = if (sortByXpDesc) {
            syncedList.sortedByDescending { it.xp }
        } else {
            syncedList.sortedByDescending { it.level }
        }.mapIndexed { idx, entry -> entry.copy(rank = idx + 1) }

        val nf = NumberFormat.getInstance()

        // Personal Rank Strip above Top-3 Podium
        val myId = currentSession?.id ?: "stu-1"
        val myEntry = sorted.find { it.id == myId }
        if (myEntry != null) {
            cb.myRankStripCard.visibility = View.VISIBLE
            cb.tvMyRankBadge.text = "#${myEntry.rank}"
            cb.tvMyRankTitle.text = "Your Rank: #${myEntry.rank}"
            cb.tvMyRankDelta.text = when {
                myEntry.rank == 1 -> "Leading #1 🏆"
                myEntry.rank <= 3 -> {
                    val above = sorted[myEntry.rank - 2]
                    val gap = (above.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to #${myEntry.rank - 1}"
                }
                sorted.size >= 3 -> {
                    val third = sorted[2]
                    val gap = (third.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to Top 3"
                }
                else -> "${nf.format(myEntry.xp)} XP"
            }
        } else {
            cb.myRankStripCard.visibility = View.GONE
        }

        if (sorted.size >= 3) {
            cb.podiumCard.visibility = View.VISIBLE
            val first = sorted[0]
            val second = sorted[1]
            val third = sorted[2]

            cb.tvPodium1Avatar.text = first.name.firstOrNull()?.uppercase() ?: "1"
            cb.tvPodium1Name.text = first.name.substringBefore(" ")
            cb.tvPodium1Xp.text = "${nf.format(first.xp)} XP"
            cb.tvPodium1Meta.text = "${first.department} • Lv ${first.level}"

            cb.tvPodium2Avatar.text = second.name.firstOrNull()?.uppercase() ?: "2"
            cb.tvPodium2Name.text = second.name.substringBefore(" ")
            cb.tvPodium2Xp.text = "${nf.format(second.xp)} XP"
            cb.tvPodium2Meta.text = "${second.department} • Lv ${second.level}"

            cb.tvPodium3Avatar.text = third.name.firstOrNull()?.uppercase() ?: "3"
            cb.tvPodium3Name.text = third.name.substringBefore(" ")
            cb.tvPodium3Xp.text = "${nf.format(third.xp)} XP"
            cb.tvPodium3Meta.text = "${third.department} • Lv ${third.level}"

            val rest = sorted.drop(3)
            cb.leaderboardListCard.visibility = if (rest.isNotEmpty()) View.VISIBLE else View.GONE
            leaderboardAdapter.submitList(rest)
        } else {
            cb.podiumCard.visibility = View.GONE
            cb.leaderboardListCard.visibility = if (sorted.isNotEmpty()) View.VISIBLE else View.GONE
            leaderboardAdapter.submitList(sorted)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        communityBinding = null
        _binding = null
    }
}
