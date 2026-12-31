package com.edusync.feature.student.home

import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.GradientDrawable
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
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.StudentAcademicsRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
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
import com.edusync.feature.student.classrooms.PendingClassworkFragment
import com.edusync.feature.student.classrooms.StudentAnnouncementsFragment
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentStudentHomeBinding
import com.edusync.feature.student.databinding.LayoutStudentHomeBelowFoldBinding
import com.edusync.feature.student.profile.StudentAcademicsBottomSheet
import com.edusync.feature.student.stages.LearningPathFragment
import com.edusync.feature.student.stages.StagesFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Calendar

class StudentHomeFragment : Fragment() {

    private var _binding: FragmentStudentHomeBinding? = null
    private val binding get() = _binding!!
    private var _belowFoldBinding: LayoutStudentHomeBelowFoldBinding? = null

    private var latestXp = 0
    private var latestStreak = 0
    private var latestDailyDone = 0
    private var renderedMomentumKey = ""
    private var savedHomeScrollY = 0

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
        val density = resources.displayMetrics.density

        // All-3-theme hero pedestal tuning (Liquid Glass, Pure Black OLED, Obsidian Dark Neu, Ceramic Light Neu)
        when {
            ThemeManager.isPureBlackLiquidGlass(ctx) -> {
                binding.heroGlassCard.setTint(0x6608090C)
                binding.heroAuraOverlay.alpha = 0.25f
            }
            ThemeManager.isNeumorphism2Dark(ctx) -> {
                binding.heroAuraOverlay.visibility = View.GONE
            }
            ThemeManager.isLightNeumorphism(ctx) -> {
                binding.heroAuraOverlay.alpha = 0.20f
            }
        }

        // Crisp rounded-square framing for Nano Banana 3D icons across ALL 3 themes
        val isLight = ThemeManager.isLightNeumorphism(ctx)
        val strokeColor = if (isLight) 0x240B1220 else 0x26FFFFFF
        applyRoundedIconFrame(binding.ivAttendanceIcon, 10f * density, density, strokeColor)
        applyRoundedIconFrame(binding.ivDeadlineIcon, 10f * density, density, strokeColor)
        // Quick-action 3D icons sit directly on the glass tile surface (soft corner clip only on opaque JPEG `ic_home_voice_3d`, zero box/stroke).
        clipRoundedIconOnly(binding.ivQaVoice, 12f * density)

        // Hero telemetry icon blending (Liquid Glass vs Neumorphism safe)
        if (ThemeManager.isLiquidGlass(ctx)) {
            val screenPaint = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            LowRamRenderGuard.applySafeScreenBlend(binding.ivXpCrystal, screenPaint)
            LowRamRenderGuard.applySafeScreenBlend(binding.ivPointsCoin, screenPaint)
        } else {
            applyRoundedIconFrame(binding.ivXpCrystal, 7f * density, density, strokeColor)
            applyRoundedIconFrame(binding.ivPointsCoin, 7f * density, density, strokeColor)
        }

        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollHome,
            minTopPad = (104 * density).toInt(),
            minBottomPad = (24 * density).toInt()
        )
        binding.ptrHome.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                MailAndNotifRepository.refreshUnreadCount()
                ClassroomRepository.refreshAnnouncements()
                refreshAttendanceSummary()
                if (_binding != null && isAdded) {
                    binding.ptrHome.finishRefreshing()
                    GlassToast.show(ctx, "Home refreshed")
                }
            }
        }

        LiquidGlassShaderKit.attachGelPressAndSpecular(binding.heroGlassCard) { x, y, strength ->
            binding.heroGlassCard.setTouchSpecular(x, y, strength)
        }

        // Tactile spring press on every interactive tile & quest row
        listOf(
            binding.btnContinueHero,
            binding.heroPathStat,
            binding.bentoAttendance,
            binding.bentoDeadline,
            binding.qaAnnouncements,
            binding.qaAiVoice,
            binding.qaGrades,
            binding.qaLeaveOd,
            binding.challengeEasyRow,
            binding.challengeMediumRow,
            binding.challengeHardRow
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        val navigate: (Fragment, String) -> Unit = { target, tag ->
            savedHomeScrollY = _binding?.scrollHome?.scrollY ?: savedHomeScrollY
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        val openAcademics: (Int) -> Unit = { tabIdx ->
            if (parentFragmentManager.findFragmentByTag("student_academics") == null) {
                StudentAcademicsBottomSheet.newInstance(tabIdx)
                    .show(parentFragmentManager, "student_academics")
            }
        }

        val openCommunitySheet: () -> Unit = {
            if (parentFragmentManager.findFragmentByTag("home_community") == null) {
                HomeCommunityBottomSheet().show(parentFragmentManager, "home_community")
            }
        }

        // Deferred below-the-fold inflation after first frame (Leaderboard + Spotlight)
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

        // Primary & Quick Action click listeners
        binding.btnContinueHero.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(StagesFragment(), "stages")
        }
        binding.heroPathStat.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(LearningPathFragment(), "path")
        }
        binding.bentoAttendance.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openAcademics(0)
        }
        binding.bentoDeadline.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(PendingClassworkFragment(), "pending_classwork")
        }
        binding.qaAnnouncements.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(StudentAnnouncementsFragment(), "announcements")
        }
        binding.qaAiVoice.setOnClickListener {
            Haptics.nav(it, dragging = false)
            parentFragmentManager.setFragmentResult("edusync_open_live_voice", Bundle.EMPTY)
        }
        binding.qaGrades.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openAcademics(1)
        }
        binding.qaLeaveOd.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openAcademics(2)
        }

        // Interactive Daily Quests
        binding.challengeEasyRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("easy")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Vocabulary Cards completed! +10 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }
        binding.challengeMediumRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("medium")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Daily Code Challenge completed! +30 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }
        binding.challengeHardRow.setOnClickListener {
            if (StudentRepository.completeDailyChallenge("hard")) {
                Haptics.confirm(it)
                ConfettiBurstView.trigger(it)
                UiMotionKit.animateBadgePop(it)
                GlassToast.show(ctx, "Mock Interview Q's completed! +50 pts")
            } else {
                GlassToast.show(ctx, "Already completed today ✓")
            }
        }

        val dayPills = listOf(
            binding.dayPill0, binding.dayPill1, binding.dayPill2,
            binding.dayPill3, binding.dayPill4, binding.dayPill5, binding.dayPill6
        )
        val dayLabels = listOf(
            binding.tvDayLabel0, binding.tvDayLabel1, binding.tvDayLabel2,
            binding.tvDayLabel3, binding.tvDayLabel4, binding.tvDayLabel5, binding.tvDayLabel6
        )

        // Initial real-time attendance fetch
        refreshAttendanceSummary()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 1. Live Session -> Greeting, Streak, Hero Pedestal, XP Ring, Weekly Momentum
                launch {
                    SessionRepository.session.collect { session ->
                        if (session != null) {
                            val firstName = session.name.substringBefore(" ").ifBlank { session.name }
                            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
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

                            latestXp = session.xp
                            latestStreak = session.currentStreak
                            updateWeeklyMomentum(dayPills, dayLabels)
                        }
                    }
                }

                // 2. Live Learning Path % inside Hero Strip
                launch {
                    StudentRepository.learningTasks.collect { tasks ->
                        val total = tasks.size.coerceAtLeast(1)
                        val done = tasks.count { it.completed }
                        val pct = (done * 100) / total
                        binding.tvHeroPathPct.text = "$pct%"
                    }
                }

                // 3. Live Classroom count + Announcements summary + Next Deadline bento card
                launch {
                    ClassroomRepository.classrooms.collect { classes ->
                        binding.tvBentoClassesSub.text = "${classes.size} active classroom${if (classes.size == 1) "" else "s"}"
                    }
                }

                launch {
                    combine(
                        ClassroomRepository.announcements,
                        ClassroomRepository.seenAnnouncementIds
                    ) { list, seen ->
                        val unread = list.count { it.id !in seen }
                        list.size to unread
                    }.collect { (_, unread) ->
                        val b = _binding ?: return@collect
                        b.dotQaAnnouncements.visibility = if (unread > 0) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    ClassroomRepository.assignments.collect { assignments ->
                        val pendingList = assignments.filter { it.submission == null }
                        binding.tvDeadlineCountPill.text = "${pendingList.size} left"
                        val next = pendingList.firstOrNull()
                        if (next != null) {
                            binding.tvDeadlineTitle.text = next.dueDate.ifBlank { "Upcoming" }
                            binding.tvDeadlineMeta.text = next.title
                        } else {
                            binding.tvDeadlineTitle.text = "All Clear ✓"
                            binding.tvDeadlineMeta.text = "No pending tasks"
                        }
                    }
                }

                // 4. Live Daily Quests
                launch {
                    StudentRepository.dailyChallenges.collect { status ->
                        val done = status.doneCount
                        latestDailyDone = done
                        binding.tvChallengeProgress.text =
                            if (status.allComplete) "+${status.xpAwarded} XP!" else "$done/3 done"
                        binding.tvEasyStatus.text = if (status.easy.isDone) "Done ✓" else "+10 pts"
                        binding.tvMediumStatus.text = if (status.medium.isDone) "Done ✓" else "+30 pts"
                        binding.tvHardStatus.text = if (status.hard.isDone) "Done ✓" else "+50 pts"
                        binding.challengeEasyRow.alpha = if (status.easy.isDone) 0.62f else 1f
                        binding.challengeMediumRow.alpha = if (status.medium.isDone) 0.62f else 1f
                        binding.challengeHardRow.alpha = if (status.hard.isDone) 0.62f else 1f
                        updateWeeklyMomentum(dayPills, dayLabels)
                    }
                }

                // 5. Real-time WS Attendance refresh
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (eventType == "ATTENDANCE_MARKED") {
                            refreshAttendanceSummary()
                        }
                    }
                }
            }
        }
    }

    private fun refreshAttendanceSummary() {
        viewLifecycleOwner.lifecycleScope.launch {
            val res = StudentAcademicsRemoteApi.fetchAttendance()
            val b = _binding ?: return@launch
            val ctx = context ?: return@launch
            res.onSuccess { summary ->
                if (summary.overallTotal <= 0) {
                    b.tvAttendanceBadge.text = "--%"
                    b.tvAttendanceMeta.text = "No records yet"
                    b.pbAttendance.progress = 0
                    return@onSuccess
                }
                val pct = summary.overallPercent.toInt().coerceIn(0, 100)
                val colorRes = if (pct >= 75) DesignR.color.stage_3_color else DesignR.color.streak_flame
                val color = ContextCompat.getColor(ctx, colorRes)
                b.tvAttendanceBadge.text = "$pct%"
                b.tvAttendanceBadge.setTextColor(color)
                b.tvAttendanceMeta.text = if (pct >= 75) {
                    "Safe zone • ${summary.overallAttended}/${summary.overallTotal}"
                } else {
                    "Low • ${summary.overallAttended}/${summary.overallTotal}"
                }
                b.pbAttendance.progressTintList = ColorStateList.valueOf(color)
                PageMotionBlueprint.animateProgressFill(b.pbAttendance, pct)
            }
        }
    }

    private fun clipRoundedIconOnly(view: View, radiusPx: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    private fun applyRoundedIconFrame(view: View, radiusPx: Float, density: Float, strokeColor: Int) {
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
        view.foreground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(0x00000000)
            setStroke((0.85f * density).toInt().coerceAtLeast(1), strokeColor)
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
        val cal = Calendar.getInstance()
        val todayIdx = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val key = "$weekly|$effectiveStreak|$todayIdx"
        if (key == renderedMomentumKey) return
        renderedMomentumKey = key

        b.tvWeeklyGoalValue.text = "${nf.format(weekly)} / 1,000 XP this week"
        PageMotionBlueprint.animateProgressFill(b.pbWeeklyGoal, (weekly * 100) / 1000)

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
            dayLabels.getOrNull(idx)?.setTextColor(
                if (active || idx == todayIdx) activeTextColor else mutedTextColor
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedHomeScrollY
        if (restoreY > 0) {
            _binding?.scrollHome?.post { _binding?.scrollHome?.scrollTo(0, restoreY) }
        }
        if (isAdded) {
            viewLifecycleOwner.lifecycleScope.launch {
                MailAndNotifRepository.refreshUnreadCount()
                ClassroomRepository.refreshAnnouncements()
            }
            refreshAttendanceSummary()
        }
    }

    override fun onDestroyView() {
        savedHomeScrollY = _binding?.scrollHome?.scrollY ?: savedHomeScrollY
        renderedMomentumKey = ""
        super.onDestroyView()
        _belowFoldBinding = null
        _binding = null
    }
}
