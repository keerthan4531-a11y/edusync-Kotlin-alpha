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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.UIengine.LiquidGlassShaderKit
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SurfaceDrawable
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentStudentHomeBinding
import com.edusync.feature.student.databinding.LayoutStudentHomeBelowFoldBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.stages.LearningPathFragment
import com.edusync.feature.student.stages.StagesFragment
import kotlinx.coroutines.launch
import java.text.NumberFormat

class StudentHomeFragment : Fragment() {

    private var _binding: FragmentStudentHomeBinding? = null
    private val binding get() = _binding!!
    private var _belowFoldBinding: LayoutStudentHomeBelowFoldBinding? = null

    private val badgesAdapter = BadgesAdapter()
    private var latestBadgeCount = 0
    private var latestLeaderboard: List<LeaderboardEntry> = emptyList()
    private var renderedActiveDays = -1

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
        val ctx = requireContext()

        // Pure Black OLED Liquid Glass & Dark Neumorphism 2.0 tuning for Hero Pedestal
        if (ThemeManager.isPureBlackLiquidGlass(ctx)) {
            binding.heroGlassCard.setTint(0x6608090C)
            binding.heroAuraOverlay.alpha = 0.25f
        } else if (ThemeManager.isNeumorphism2Dark(ctx)) {
            binding.heroAuraOverlay.visibility = View.GONE
        }

        // Compact Voice Assistant notification banner (shown until dismissed)
        if (!VoicePreferences.isVoicePromoDismissed(ctx)) {
            binding.cardVoiceAssistantPromo.visibility = View.VISIBLE
            binding.cardVoiceAssistantPromo.alpha = 0f
            binding.cardVoiceAssistantPromo.animate()
                .alpha(1f)
                .setDuration(260L)
                .start()
        }
        binding.btnVoicePromoTryNow.setOnClickListener {
            parentFragmentManager.setFragmentResult("edusync_open_live_voice", Bundle.EMPTY)
        }
        binding.btnVoicePromoDecline.setOnClickListener {
            VoicePreferences.setVoicePromoDismissed(ctx, true)
            binding.cardVoiceAssistantPromo.animate()
                .alpha(0f)
                .setDuration(180L)
                .withEndAction {
                    _binding?.cardVoiceAssistantPromo?.visibility = View.GONE
                }
                .start()
        }

        // Crystal telemetry icon blending (Liquid Glass vs Neumorphism safe)
        if (ThemeManager.isLiquidGlass(ctx)) {
            val screenPaint = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            LowRamRenderGuard.applySafeScreenBlend(binding.ivXpCrystal, screenPaint)
            LowRamRenderGuard.applySafeScreenBlend(binding.ivPointsCoin, screenPaint)
        } else {
            val density = resources.displayMetrics.density
            val radius = 8f * density
            val isLight = ThemeManager.isLightNeumorphism(ctx)
            listOf(binding.ivXpCrystal, binding.ivPointsCoin).forEach { iv ->
                iv.setLayerType(View.LAYER_TYPE_NONE, null)
                iv.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, outline: Outline) {
                        outline.setRoundRect(0, 0, v.width, v.height, radius)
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

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollHome,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (116 * density).toInt()
        )
        binding.ptrHome.setOnRefreshListener {
            binding.ptrHome.postDelayed({
                if (_binding != null && isAdded) {
                    updateCommunityPreview()
                    binding.ptrHome.finishRefreshing()
                    GlassToast.show(ctx, "Home telemetry refreshed")
                }
            }, 340L)
        }

        // Apple iOS 26 touch-reactive specular gloss + spring gel-press on Hero Glass Pedestal
        LiquidGlassShaderKit.attachGelPressAndSpecular(binding.heroGlassCard) { x, y, strength ->
            binding.heroGlassCard.setTouchSpecular(x, y, strength)
        }

        // Crisp tactile press feedback across interactive widgets & rows
        listOf(
            binding.btnContinueHero,
            binding.bentoLearningPath,
            binding.bentoAlerts,
            binding.focusTaskAssignment,
            binding.challengeEasyRow,
            binding.challengeMediumRow,
            binding.challengeHardRow
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        val navigate: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        val openCommunitySheet: () -> Unit = {
            if (parentFragmentManager.findFragmentByTag("home_community") == null) {
                HomeCommunityBottomSheet().show(parentFragmentManager, "home_community")
            }
        }

        // Deferred below-the-fold inflation after first frame (Campus Standings, Badges carousel, Spotlight)
        LazySectionInflator.inflateAfterFirstFrame(binding.root, binding.stubHomeBelowFold) { inflated ->
            if (_binding == null || !isAdded) return@inflateAfterFirstFrame
            val below = LayoutStudentHomeBelowFoldBinding.bind(inflated)
            _belowFoldBinding = below

            PageMotionBlueprint.attachTactileScalePress(below.cardCommunityTeaser)
            below.cardCommunityTeaser.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openCommunitySheet()
            }
            below.btnSeeAllBadges.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openCommunitySheet()
            }

            below.rvHomeBadges.apply {
                layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                adapter = badgesAdapter
            }

            below.rvPromoSlider.apply {
                layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                adapter = PromoSliderAdapter(StudentRepository.promoSlides) {
                    Haptics.nav(this, dragging = false)
                    navigate(StagesFragment(), "stages")
                }
                onFlingListener = null
                PagerSnapHelper().attachToRecyclerView(this)
            }
            below.promoPageIndicator.attachToRecyclerView(
                below.rvPromoSlider,
                StudentRepository.promoSlides.size
            )
            PageMotionBlueprint.attachPromoScaleFocus(below.rvPromoSlider)
            updateCommunityPreview()
        }

        // Interactive Daily Challenges (confetti burst + spring pop + XP/Coins reward)
        binding.challengeEasyRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("easy")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Warmup completed! +10 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }
        binding.challengeMediumRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("medium")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Core Practice completed! +30 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }
        binding.challengeHardRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("hard")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Deep Focus completed! +50 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }

        binding.btnContinueHero.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(StagesFragment(), "stages")
        }
        binding.bentoLearningPath.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(LearningPathFragment(), "path")
        }
        binding.bentoAlerts.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(com.edusync.feature.student.mail.MailFragment.newInstance(showAlerts = true), "alerts")
        }
        binding.focusTaskAssignment.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(ClassroomsFragment(), "classes")
        }

        val dayPills = listOf(
            binding.dayPill0,
            binding.dayPill1,
            binding.dayPill2,
            binding.dayPill3,
            binding.dayPill4,
            binding.dayPill5,
            binding.dayPill6
        )

        // Lifecycle-aware live collectors: automatically pause when fragment moves to backstack
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 1. Live Session telemetry -> Header + Hero Glass Pedestal + Weekly Momentum + Teaser sync
                launch {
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
                            binding.tvHeaderStreakPill.text = "${session.currentStreak}d"

                            val progress = StudentUiLogic.computeLevelProgress(session.xp, minPercent = 8)

                            binding.tvRingLevel.text = "LV ${progress.level}"
                            binding.tvRingPercent.text = "${progress.percent}% XP"
                            binding.xpRingHome.setProgressPercent(progress.percent, animate = true)

                            val activeStage = LearningStage.entries.lastOrNull { session.xp >= it.unlockXp }
                                ?: LearningStage.entries.first()
                            binding.tvHeroStageBadge.text = "STAGE ${activeStage.number}  •  CONTINUE"
                            binding.tvHeroTitle.text = activeStage.title
                            binding.tvHeroSubtitle.text = "${activeStage.subtitle}  •  +50 XP"

                            UiMotionKit.animateNumberCountUp(binding.tvXpValue, session.xp)
                            UiMotionKit.animateNumberCountUp(binding.tvCoinsValue, session.coins)
                            UiMotionKit.animateNumberCountUp(
                                binding.tvHeroStreak,
                                session.currentStreak,
                                suffix = "d",
                                useGrouping = false
                            )

                            // Weekly Momentum progress & 7-day capsule strip
                            val weekly = (session.xp % 1000).coerceAtLeast(250)
                            binding.tvWeeklyGoalValue.text = "${nf.format(weekly)} / 1,000 XP"
                            PageMotionBlueprint.animateProgressFill(binding.pbWeeklyGoal, (weekly * 100) / 1000)

                            binding.tvStreakStatusPill.text = when {
                                session.currentStreak >= 7 -> "Perfect Week"
                                session.currentStreak >= 3 -> "On Fire"
                                session.currentStreak > 0 -> "Active"
                                else -> "Start Today"
                            }
                            val activeDays = session.currentStreak.coerceIn(0, 7)
                            if (activeDays != renderedActiveDays) {
                                renderedActiveDays = activeDays
                                val isNeu2 = ThemeManager.isNeumorphism2Dark(ctx)
                                val density = resources.displayMetrics.density
                                dayPills.forEachIndexed { idx, pill ->
                                    val active = idx < activeDays
                                    if (isNeu2) {
                                        pill.background = Neumorph2SurfaceDrawable(
                                            if (active) Neumorph2SurfaceDrawable.Style.NEON_ORB else Neumorph2SurfaceDrawable.Style.RECESSED,
                                            999f * density,
                                            density
                                        )
                                        pill.alpha = 1f
                                    } else {
                                        pill.setBackgroundResource(
                                            if (active) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_neu_inset
                                        )
                                        pill.alpha = if (active) 1f else 0.45f
                                    }
                                }
                            }

                            updateCommunityPreview()
                        }
                    }
                }

                // 2. Live Bento Widgets: Learning Path + Campus Alerts + Active Classes
                launch {
                    StudentRepository.learningTasks.collect { tasks ->
                        val total = tasks.size.coerceAtLeast(1)
                        val done = tasks.count { it.completed }
                        val pending = (tasks.size - done).coerceAtLeast(0)
                        val pct = (done * 100) / total
                        binding.tvBentoPathBadge.text = "$pct%"
                        binding.tvBentoPathMeta.text = if (pending > 0) "$pending tasks pending" else "All milestones done ✓"
                        PageMotionBlueprint.animateProgressFill(binding.pbBentoPath, pct)
                    }
                }

                launch {
                    MailAndNotifRepository.notifications.collect { items ->
                        val unread = items.count { it.isNew }
                        binding.dotAlertsUnread.visibility = if (unread > 0) View.VISIBLE else View.INVISIBLE
                        binding.tvBentoAlertsMeta.text = if (unread > 0) "$unread unread updates" else "All caught up ✓"
                        binding.tvBentoAlertsMeta.setTextColor(
                            ContextCompat.getColor(
                                requireContext(),
                                if (unread > 0) DesignR.color.xp_gold else DesignR.color.mobile_color_on_surface_secondary
                            )
                        )
                    }
                }

                launch {
                    ClassroomRepository.classrooms.collect { classes ->
                        binding.tvBentoClassesSub.text = "${classes.size} active classrooms"
                    }
                }

                // 3. Live Next Pending Classroom Assignment
                launch {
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

                // 4. Live Daily Challenges
                launch {
                    StudentRepository.dailyChallenges.collect { status ->
                        val done = status.doneCount
                        binding.tvChallengeProgress.text =
                            if (status.allComplete) "+${status.xpAwarded} XP!" else "$done/3 done"
                        PageMotionBlueprint.animateProgressFill(binding.pbChallenges, (done * 100) / 3)
                        binding.tvEasyStatus.text = if (status.easy.isDone) "Done ✓" else "+10 pts"
                        binding.tvMediumStatus.text = if (status.medium.isDone) "Done ✓" else "+30 pts"
                        binding.tvHardStatus.text = if (status.hard.isDone) "Done ✓" else "+50 pts"
                        binding.challengeEasyRow.alpha = if (status.easy.isDone) 0.62f else 1f
                        binding.challengeMediumRow.alpha = if (status.medium.isDone) 0.62f else 1f
                        binding.challengeHardRow.alpha = if (status.hard.isDone) 0.62f else 1f
                    }
                }

                // 5. Live Recent Badges Carousel + Standings Preview
                launch {
                    StudentRepository.badges.collect { list ->
                        latestBadgeCount = list.count { it.earned }.takeIf { it > 0 } ?: list.size
                        badgesAdapter.submitList(list)
                        updateCommunityPreview()
                    }
                }

                launch {
                    StudentRepository.leaderboard.collect { list ->
                        latestLeaderboard = list
                        updateCommunityPreview()
                    }
                }
            }
        }
    }

    private fun updateCommunityPreview() {
        val b = _belowFoldBinding ?: return
        val session = SessionRepository.session.value
        val synced = if (session != null) {
            latestLeaderboard.map { entry ->
                if (entry.id == session.id) {
                    entry.copy(xp = session.xp, level = SessionRepository.levelForXp(session.xp))
                } else {
                    entry
                }
            }
        } else {
            latestLeaderboard
        }.sortedByDescending { it.xp }.mapIndexed { idx, entry -> entry.copy(rank = idx + 1) }

        val myId = session?.id ?: "stu-1"
        val myEntry = synced.find { it.id == myId }
        val nf = NumberFormat.getInstance()

        val badgeLabel = if (latestBadgeCount > 0) "$latestBadgeCount Badges" else "Badges"
        if (myEntry != null) {
            b.tvTeaserRankBadge.text = "#${myEntry.rank}"
            val deltaText = when {
                myEntry.rank == 1 -> "Leading #1 🏆"
                myEntry.rank <= 3 -> {
                    val above = synced[myEntry.rank - 2]
                    val gap = (above.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to #${myEntry.rank - 1}"
                }
                synced.size >= 3 -> {
                    val third = synced[2]
                    val gap = (third.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to Top 3"
                }
                else -> "${nf.format(myEntry.xp)} XP"
            }
            b.tvTeaserRankSub.text = "$badgeLabel  •  $deltaText"
        } else {
            b.tvTeaserRankBadge.text = "🏆"
            b.tvTeaserRankSub.text = "$badgeLabel  •  Tap to view campus standings"
        }

        if (synced.size >= 3) {
            b.miniPodiumRow.visibility = View.VISIBLE
            val first = synced[0]
            val second = synced[1]
            val third = synced[2]

            b.tvMiniLeader1Avatar.text = first.name.firstOrNull()?.uppercase() ?: "1"
            b.tvMiniLeader1Name.text = "#1 ${first.name.substringBefore(" ")}"
            b.tvMiniLeader1Xp.text = "${nf.format(first.xp)} XP"

            b.tvMiniLeader2Avatar.text = second.name.firstOrNull()?.uppercase() ?: "2"
            b.tvMiniLeader2Name.text = "#2 ${second.name.substringBefore(" ")}"
            b.tvMiniLeader2Xp.text = "${nf.format(second.xp)} XP"

            b.tvMiniLeader3Avatar.text = third.name.firstOrNull()?.uppercase() ?: "3"
            b.tvMiniLeader3Name.text = "#3 ${third.name.substringBefore(" ")}"
            b.tvMiniLeader3Xp.text = "${nf.format(third.xp)} XP"
        } else {
            b.miniPodiumRow.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        renderedActiveDays = -1
        super.onDestroyView()
        _belowFoldBinding = null
        _binding = null
    }
}
