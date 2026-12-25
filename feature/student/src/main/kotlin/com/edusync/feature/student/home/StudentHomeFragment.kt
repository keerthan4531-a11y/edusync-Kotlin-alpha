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
import com.edusync.core.designsystem.UIengine.ElasticOverscrollHelper
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.UIengine.LiquidGlassShaderKit
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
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

    private var renderedActiveDays = -1
    private var latestXp = 0
    private var latestStreak = 0
    private var latestDailyDone = 0
    private var renderedMomentumKey = ""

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

        // Crystal telemetry icon blending (Liquid Glass vs Neumorphism safe).
        // Note: ivMyCoursesIcon and ivNoticesIcon are true-alpha transparent WebPs — zero blend layer needed.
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
            minBottomPad = (16 * density).toInt()
        )
        binding.ptrHome.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                MailAndNotifRepository.refreshUnreadCount()
                if (_binding != null && isAdded) {
                    binding.ptrHome.finishRefreshing()
                    GlassToast.show(ctx, "Home telemetry refreshed")
                }
            }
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

        // Deferred below-the-fold inflation after first frame (Leaderboard card, Spotlight)
        LazySectionInflator.inflateAfterFirstFrame(binding.root, binding.stubHomeBelowFold) { inflated ->
            if (_binding == null || !isAdded) return@inflateAfterFirstFrame
            val below = LayoutStudentHomeBelowFoldBinding.bind(inflated)
            _belowFoldBinding = below

            PageMotionBlueprint.attachTactileScalePress(below.cardCommunityTeaser)
            below.cardCommunityTeaser.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openCommunitySheet()
            }

            below.rvPromoSlider.apply {
                layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                adapter = PromoSliderAdapter(StudentRepository.promoSlides) {
                    Haptics.nav(this, dragging = false)
                    navigate(StagesFragment(), "stages")
                }
                onFlingListener = null
                PagerSnapHelper().attachToRecyclerView(this)
                ElasticOverscrollHelper.attach(this)
            }
            below.promoPageIndicator.attachToRecyclerView(
                below.rvPromoSlider,
                StudentRepository.promoSlides.size
            )
            PageMotionBlueprint.attachPromoScaleFocus(below.rvPromoSlider)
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
            navigate(com.edusync.feature.student.classrooms.PendingClassworkFragment(), "pending_classwork")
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
        val dayLabels = listOf(
            binding.tvDayLabel0,
            binding.tvDayLabel1,
            binding.tvDayLabel2,
            binding.tvDayLabel3,
            binding.tvDayLabel4,
            binding.tvDayLabel5,
            binding.tvDayLabel6
        )

        // Lifecycle-aware live collectors: automatically pause when fragment moves to backstack
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 1. Live Session telemetry -> Header + Hero Glass Pedestal + Weekly Momentum + Teaser sync
                launch {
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

                            latestXp = session.xp
                            latestStreak = session.currentStreak
                            updateWeeklyMomentum(dayPills, dayLabels)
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
                    MailAndNotifRepository.notifications.collect {
                        binding.dotAlertsUnread.visibility = View.GONE
                        binding.tvBentoAlertsMeta.text = "All caught up ✓"
                        binding.tvBentoAlertsMeta.setTextColor(
                            ContextCompat.getColor(
                                requireContext(),
                                DesignR.color.mobile_color_on_surface_secondary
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
                            binding.tvFocusAssignmentMeta.visibility = View.VISIBLE
                        } else {
                            binding.tvFocusAssignmentTitle.text = "All Classroom Tasks"
                            binding.tvFocusAssignmentMeta.visibility = View.GONE
                        }
                    }
                }

                // 4. Live Daily Challenges
                launch {
                    StudentRepository.dailyChallenges.collect { status ->
                        val done = status.doneCount
                        latestDailyDone = done
                        binding.tvChallengeProgress.text =
                            if (status.allComplete) "+${status.xpAwarded} XP!" else "$done/3 done"
                        PageMotionBlueprint.animateProgressFill(binding.pbChallenges, (done * 100) / 3)
                        binding.tvEasyStatus.text = if (status.easy.isDone) "Done ✓" else "+10 points"
                        binding.tvMediumStatus.text = if (status.medium.isDone) "Done ✓" else "+30 points"
                        binding.tvHardStatus.text = if (status.hard.isDone) "Done ✓" else "+50 points"
                        binding.challengeEasyRow.alpha = if (status.easy.isDone) 0.62f else 1f
                        binding.challengeMediumRow.alpha = if (status.medium.isDone) 0.62f else 1f
                        binding.challengeHardRow.alpha = if (status.hard.isDone) 0.62f else 1f
                        updateWeeklyMomentum(dayPills, dayLabels)
                    }
                }
            }
        }
    }

    private fun updateWeeklyMomentum(dayPills: List<View>, dayLabels: List<android.widget.TextView>) {
        val b = _binding ?: return
        val ctx = context ?: return
        val nf = NumberFormat.getInstance()

        val weekly = when {
            latestXp <= 0 -> 0
            latestXp % 1000 == 0 -> 1000
            else -> latestXp % 1000
        }
        val effectiveStreak = if (latestStreak > 0) latestStreak else if (latestDailyDone > 0) 1 else 0
        val cal = java.util.Calendar.getInstance()
        val todayIdx = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0 .. Sun=6
        val key = "$weekly|$effectiveStreak|$todayIdx"
        if (key == renderedMomentumKey) return
        renderedMomentumKey = key

        b.tvWeeklyGoalValue.text = "${nf.format(weekly)} / 1,000 XP"
        PageMotionBlueprint.animateProgressFill(b.pbWeeklyGoal, (weekly * 100) / 1000)

        val (pillLabel, pillColorRes) = when {
            effectiveStreak >= 7 -> "Perfect Week" to DesignR.color.stage_3_color
            effectiveStreak >= 3 -> "On Fire" to DesignR.color.streak_flame
            effectiveStreak == 1 -> "Active Today" to DesignR.color.edusync_accent
            effectiveStreak > 1 -> "${effectiveStreak}d Streak" to DesignR.color.edusync_accent
            else -> "Start Today" to DesignR.color.mobile_color_on_surface_secondary
        }
        b.tvStreakStatusPill.text = pillLabel
        b.tvStreakStatusPill.setTextColor(ContextCompat.getColor(ctx, pillColorRes))

        val activeCount = effectiveStreak.coerceIn(0, 7)
        val startIdx = if (activeCount in 1..6) {
            if (todayIdx + 1 >= activeCount) todayIdx - activeCount + 1 else 0
        } else 0
        val endIdx = if (activeCount in 1..6) startIdx + activeCount - 1 else -1

        val activeTextColor = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val mutedTextColor = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        dayPills.forEachIndexed { idx, pill ->
            val active = activeCount >= 7 || (activeCount in 1..6 && idx in startIdx..endIdx)
            pill.setBackgroundResource(
                if (active) DesignR.drawable.bg_day_pill_complete
                else DesignR.drawable.bg_day_pill_incomplete
            )
            pill.alpha = 1f
            dayLabels.getOrNull(idx)?.setTextColor(
                if (active || idx == todayIdx) activeTextColor else mutedTextColor
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (isAdded) {
            viewLifecycleOwner.lifecycleScope.launch {
                MailAndNotifRepository.refreshUnreadCount()
            }
        }
    }

    override fun onDestroyView() {
        renderedMomentumKey = ""
        renderedActiveDays = -1
        super.onDestroyView()
        _belowFoldBinding = null
        _binding = null
    }
}
