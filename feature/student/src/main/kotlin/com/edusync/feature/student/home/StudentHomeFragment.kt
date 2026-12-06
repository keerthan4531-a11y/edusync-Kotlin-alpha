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
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.LiquidGlassShaderKit
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.databinding.FragmentStudentHomeBinding
import com.edusync.feature.student.stages.StagesFragment
import kotlinx.coroutines.launch
import java.text.NumberFormat

class StudentHomeFragment : Fragment() {

    private var _binding: FragmentStudentHomeBinding? = null
    private val binding get() = _binding!!

    private var latestBadgeCount = 0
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

        // Crystal telemetry icon blending (Liquid Glass vs Neumorphism safe)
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

        // Apple iOS 26 touch-reactive specular gloss + spring gel-press on Hero Glass Pedestal
        LiquidGlassShaderKit.attachGelPressAndSpecular(binding.heroGlassCard) { x, y, strength ->
            binding.heroGlassCard.setTouchSpecular(x, y, strength)
        }

        // Crisp tactile press feedback across interactive elements
        PageMotionBlueprint.attachTactileScalePress(binding.btnContinueHero)
        PageMotionBlueprint.attachTactileScalePress(binding.focusTaskAssignment)
        PageMotionBlueprint.attachTactileScalePress(binding.cardCommunityTeaser)
        PageMotionBlueprint.attachTactileScalePress(binding.challengeEasyRow)
        PageMotionBlueprint.attachTactileScalePress(binding.challengeMediumRow)
        PageMotionBlueprint.attachTactileScalePress(binding.challengeHardRow)

        val navigate: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        // Compact Spotlight Horizontal Slider with smooth scale-focus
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

        // Interactive Daily Challenges (confetti burst + spring pop + XP/Coins reward)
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

        binding.focusTaskAssignment.setOnClickListener {
            Haptics.nav(it, dragging = false)
            navigate(ClassroomsFragment(), "classes")
        }

        // Tap-through to full Badges + Personal Rank + Top-3 Podium + College Leaderboard sheet
        binding.cardCommunityTeaser.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (parentFragmentManager.findFragmentByTag("home_community") == null) {
                HomeCommunityBottomSheet().show(parentFragmentManager, "home_community")
            }
        }

        // 1. Live Session telemetry -> Header + Hero Glass Pedestal + Teaser sync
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
                    binding.tvHomeSubGreeting.text = "TODAY  •  ${session.departmentName.uppercase()}"
                    binding.tvHeaderStreakPill.text = "${session.currentStreak}d"

                    val level = (session.xp / 500) + 1
                    val intoLevel = session.xp % 500
                    val ringPercent = ((intoLevel * 100) / 500).coerceIn(8, 100)

                    binding.tvRingLevel.text = "LV $level"
                    binding.tvRingPercent.text = "$ringPercent% XP"
                    binding.xpRingHome.setProgressPercent(ringPercent, animate = true)

                    // Update active stage title/subtitle dynamically from highest unlocked stage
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

                    updateCommunityTeaser()
                }
            }
        }

        // 2. Live Next Pending Classroom Assignment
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

        // 3. Live Daily Challenges inside Today's Quests card
        viewLifecycleOwner.lifecycleScope.launch {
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

        // 4. Live Badge count & Leaderboard rank summary on Teaser Card
        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.badges.collect { list ->
                latestBadgeCount = list.count { it.earned }.takeIf { it > 0 } ?: list.size
                updateCommunityTeaser()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            StudentRepository.leaderboard.collect { list ->
                latestLeaderboard = list
                updateCommunityTeaser()
            }
        }
    }

    private fun updateCommunityTeaser() {
        val b = _binding ?: return
        val session = SessionRepository.session.value
        val synced = if (session != null) {
            latestLeaderboard.map { entry ->
                if (entry.id == session.id) {
                    entry.copy(xp = session.xp, level = (session.xp / 500) + 1)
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
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
