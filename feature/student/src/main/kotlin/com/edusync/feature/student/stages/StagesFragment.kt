package com.edusync.feature.student.stages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LearningStage
import com.edusync.core.model.LearningTask
import com.edusync.feature.student.R
import com.edusync.feature.student.databinding.FragmentStagesBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Executive Dark Glassmorphism Stages Timeline Screen.
 *
 * - Single clean header: `Stages` (left) + frosted dark-glass `My Path ›` pill (right).
 * - Elevated cyan-washed Summary Card with labeled milestone pips (`S1`–`S4`), real XP pill,
 *   cohesive sky-cyan gradient progress bar, and explicit unlock/progress metrics.
 * - Four identically sized Stage containers (`CARD_HEIGHT_DP = 204dp`, scaled cleanly for
 *   accessibility font sizes) with centered vertical timeline nodes and even connector spacing.
 * - Exact previous logo for each stage framed uniformly inside a `62dp × 62dp` rounded dark
 *   frosted glass squircle (`16dp` corner radius) with a hairline rim overlay — zero harsh white
 *   or pitch-black sticker cutouts.
 * - Non-clipping `HorizontalScrollView` chip strips, real Stage 1 / locked XP progress bars,
 *   and zero fake percentages on Stages 2–4.
 * - Interactive dark-glass Preview Bottom Sheet on locked stage taps.
 */
class StagesFragment : Fragment() {

    private var _binding: FragmentStagesBinding? = null
    private val binding get() = _binding!!

    private var savedScrollY = 0
    private var lastRenderKey = ""
    private var cachedXp = 0
    private var cachedStage1Pct = -1

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStagesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollStages,
            minTopPad = (104 * density).toInt(),
            minBottomPad = minBottomPx
        )
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollStages) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, minBottomPx + navBottom)
            insets
        }

        binding.stagesEmptyState.configure(
            badge = "",
            title = "No stages available",
            subtitle = "Check back later for your roadmap"
        )
        binding.btnRetryStages.setOnClickListener {
            renderState(cachedXp, cachedStage1Pct, force = true)
        }
        binding.ptrStages.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { SessionRepository.restoreRemoteSessionIfPresent() }
                runCatching { StudentRepository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    binding.ptrStages.finishRefreshing()
                    renderState(cachedXp, cachedStage1Pct, force = true)
                }
            }
        }

        binding.btnOpenLearningPath.setOnClickListener {
            Haptics.nav(it, dragging = false)
            savedScrollY = _binding?.scrollStages?.scrollY ?: savedScrollY
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, LearningPathFragment())
                .addToBackStack("learning_path")
                .commit()
        }

        val initialSession = SessionRepository.session.value
        val initialTasks = StudentRepository.learningTasks.value
        cachedXp = initialSession?.xp ?: 0
        cachedStage1Pct = computeStage1Percent(initialTasks)

        if (initialSession == null && initialTasks.isEmpty()) {
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.stagesSkeleton.root,
                emptyView = binding.stagesEmptyState,
                errorView = binding.stagesErrorCard,
                contentView = binding.stagesContentContainer
            )
        } else {
            renderState(cachedXp, cachedStage1Pct, force = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    SessionRepository.session,
                    StudentRepository.learningTasks
                ) { session, tasks ->
                    val xp = session?.xp ?: 0
                    val pct = computeStage1Percent(tasks)
                    xp to pct
                }
                    .distinctUntilChanged()
                    .collect { (xp, pct) ->
                        cachedXp = xp
                        cachedStage1Pct = pct
                        renderState(xp, pct, force = false)
                    }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollStages?.post { _binding?.scrollStages?.scrollTo(0, restoreY) }
        }
    }

    /** Exact same calculation as Student Home's `"PATH DONE"` metric. */
    private fun computeStage1Percent(tasks: List<LearningTask>): Int {
        if (tasks.isEmpty()) return -1
        val done = tasks.count { it.completed }
        return ((done * 100) / tasks.size).coerceIn(0, 100)
    }

    private fun renderState(userXp: Int, stage1Pct: Int, force: Boolean) {
        val b = _binding ?: return
        val key = "$userXp|$stage1Pct|${LearningStage.DEV_UNLOCK_ALL_STAGES}"
        if (!force && key == lastRenderKey) return
        lastRenderKey = key

        val stages = LearningStage.entries
        if (stages.isEmpty()) {
            ScreenStateRenderer.apply(
                state = ScreenUiState.Empty,
                loadingView = b.stagesSkeleton.root,
                emptyView = b.stagesEmptyState,
                errorView = b.stagesErrorCard,
                contentView = b.stagesContentContainer
            )
            return
        }

        ScreenStateRenderer.apply(
            state = ScreenUiState.Success(stages),
            loadingView = b.stagesSkeleton.root,
            emptyView = b.stagesEmptyState,
            errorView = b.stagesErrorCard,
            contentView = b.stagesContentContainer
        )

        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val cardHeightPx = (CARD_HEIGHT_DP * d * fontScale).roundToInt()
        val nf = NumberFormat.getNumberInstance(Locale.US)
        val unlockedCount = stages.count { LearningStage.isUnlocked(it, userXp) }
        val primaryActiveStage = if (unlockedCount == stages.size) {
            stages.first()
        } else {
            stages.lastOrNull { LearningStage.isUnlocked(it, userXp) } ?: stages.first()
        }
        val nextLockedStage = stages.firstOrNull { !LearningStage.isUnlocked(it, userXp) }

        // 1. Elevated Summary Card
        b.stagesSummaryHost.removeAllViews()
        b.stagesSummaryHost.addView(
            buildSummaryCard(ctx, d, nf, stages, userXp, unlockedCount, primaryActiveStage, nextLockedStage, stage1Pct)
        )

        // 2. Uniform Equal-Sized Stage Cards + Symmetrical Centered Timeline Nodes
        val container = b.stagesContainer
        container.removeAllViews()
        val nodeViews = ArrayList<View>(stages.size)
        val nodeUnlockedFlags = ArrayList<Boolean>(stages.size)

        stages.forEachIndexed { idx, stage ->
            val unlocked = LearningStage.isUnlocked(stage, userXp)
            val isCompleted = unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 100
            val isPrimaryActive = stage == primaryActiveStage && unlocked
            val isNextLocked = stage == nextLockedStage

            val rowWrap = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    cardHeightPx
                ).apply {
                    if (idx < stages.lastIndex) {
                        bottomMargin = (CARD_GAP_DP * d).roundToInt()
                    }
                }
            }

            // Sculpted timeline node centered evenly beside every equal-sized card
            val node = buildTimelineNode(ctx, d, stage, unlocked, isPrimaryActive, isCompleted, isNextLocked)
            node.layoutParams = LinearLayout.LayoutParams(
                (NODE_SIZE_DP * d).roundToInt(),
                (NODE_SIZE_DP * d).roundToInt()
            ).apply {
                marginEnd = (NODE_GAP_DP * d).roundToInt()
            }
            rowWrap.addView(node)
            nodeViews += node
            nodeUnlockedFlags += unlocked

            // Exact same card size (width weight 1f, height MATCH_PARENT = cardHeightPx) for ALL 4 stages
            val card = buildUniformStageCard(
                ctx = ctx,
                d = d,
                nf = nf,
                stage = stage,
                unlocked = unlocked,
                isPrimaryActive = isPrimaryActive,
                completed = isCompleted,
                stage1Pct = stage1Pct,
                userXp = userXp
            )
            card.layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                1f
            )
            rowWrap.addView(card)

            container.addView(rowWrap)
        }

        // Continuous subtle 1.6dp connector line centered behind nodes (even spacing across all 4 cards)
        b.stagesConnectorLine.visibility = View.VISIBLE
        b.stagesTimelineFrame.post {
            val frame = _binding?.stagesTimelineFrame ?: return@post
            val line = _binding?.stagesConnectorLine ?: return@post
            if (nodeViews.size < 2) {
                line.setSegments(0f, emptyList())
                return@post
            }
            val frameLoc = IntArray(2)
            frame.getLocationInWindow(frameLoc)
            val centersY = nodeViews.map { nv ->
                val loc = IntArray(2)
                nv.getLocationInWindow(loc)
                (loc[1] - frameLoc[1]) + (nv.height / 2f)
            }
            val firstLoc = IntArray(2)
            nodeViews[0].getLocationInWindow(firstLoc)
            val centerX = (firstLoc[0] - frameLoc[0]) + (nodeViews[0].width / 2f)

            val segments = (0 until centersY.lastIndex).map { i ->
                StagesTimelineConnectorView.Segment(
                    startY = centersY[i],
                    endY = centersY[i + 1],
                    solidUnlocked = nodeUnlockedFlags[i]
                )
            }
            line.setSegments(centerX, segments)
        }
    }

    private fun buildSummaryCard(
        ctx: Context,
        d: Float,
        nf: NumberFormat,
        stages: List<LearningStage>,
        userXp: Int,
        unlockedCount: Int,
        primaryActive: LearningStage,
        nextLocked: LearningStage?,
        stage1Pct: Int
    ): View {
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_stages_summary_card)
            setPadding((18f * d).toInt(), (16f * d).toInt(), (18f * d).toInt(), (16f * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Row 1: "{unlocked} / 4 Stages Unlocked" | sculpted cyan XP pill
        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row1.addView(TextView(ctx).apply {
            text = "$unlockedCount / ${stages.size} Stages Unlocked"
            textSize = 15.5f
            letterSpacing = -0.015f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row1.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} XP"
            textSize = 12f
            fontFeatureSettings = "tnum"
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#7DD3FC"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(Color.parseColor("#2938BDF8"))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#6638BDF8"))
            }
            setPadding((12f * d).toInt(), (5f * d).toInt(), (12f * d).toInt(), (5f * d).toInt())
        })
        card.addView(row1)

        // Row 2: Connected milestone pips with subtle S1..S4 labels underneath
        val pipTrackWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14f * d).toInt() }
        }
        val pipLabelsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (5f * d).toInt() }
        }
        val pipSz = (12f * d).toInt()
        val lineH = (2f * d).toInt().coerceAtLeast(2)

        stages.forEachIndexed { idx, stage ->
            val unlocked = LearningStage.isUnlocked(stage, userXp)
            val completed = unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 100
            val isActive = stage == primaryActive

            val pipOuterSz = if (isActive) (18f * d).toInt() else pipSz
            val pipFrame = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(pipOuterSz, pipOuterSz)
                if (isActive) {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#3338BDF8"))
                        setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#6638BDF8"))
                    }
                }
            }
            pipFrame.addView(View(ctx).apply {
                val innerSz = if (isActive) (9f * d).toInt() else pipSz
                layoutParams = FrameLayout.LayoutParams(innerSz, innerSz, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    when {
                        completed -> setColor(Color.parseColor("#22C55E"))
                        unlocked -> setColor(Color.parseColor("#38BDF8"))
                        else -> {
                            setColor(Color.TRANSPARENT)
                            setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#8C94A3B8"))
                        }
                    }
                }
            })
            pipTrackWrap.addView(pipFrame)

            pipLabelsRow.addView(TextView(ctx).apply {
                text = "S${stage.number}"
                textSize = 10f
                letterSpacing = 0.04f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    when {
                        isActive -> Color.parseColor("#38BDF8")
                        unlocked -> Color.parseColor("#CBD5E1")
                        else -> Color.parseColor("#64748B")
                    }
                )
                gravity = when (idx) {
                    0 -> Gravity.START
                    stages.lastIndex -> Gravity.END
                    else -> Gravity.CENTER
                }
                layoutParams = LinearLayout.LayoutParams(
                    if (idx == 0 || idx == stages.lastIndex) ViewGroup.LayoutParams.WRAP_CONTENT else 0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (idx == 0 || idx == stages.lastIndex) 0f else 1f
                )
            })

            if (idx < stages.lastIndex) {
                val nextUnlocked = LearningStage.isUnlocked(stages[idx + 1], userXp)
                pipTrackWrap.addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, lineH, 1f).apply {
                        marginStart = (4f * d).toInt()
                        marginEnd = (4f * d).toInt()
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 999f * d
                        setColor(
                            when {
                                completed && nextUnlocked -> Color.parseColor("#22C55E")
                                unlocked && nextUnlocked -> Color.parseColor("#7338BDF8")
                                else -> Color.parseColor("#21FFFFFF")
                            }
                        )
                    }
                })
            }
        }
        card.addView(pipTrackWrap)
        card.addView(pipLabelsRow)

        // Row 3: Cohesive Status / Next-Unlock Metric
        val row3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10f * d).toInt() }
        }
        val allUnlocked = nextLocked == null
        if (allUnlocked) {
            row3.addView(TextView(ctx).apply {
                text = "All stages unlocked"
                textSize = 12f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#38BDF8"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (stage1Pct >= 0) {
                row3.addView(TextView(ctx).apply {
                    text = "$stage1Pct% in Stage 1"
                    textSize = 12f
                    fontFeatureSettings = "tnum"
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                })
            }
        } else {
            val remaining = (nextLocked.unlockXp - userXp).coerceAtLeast(0)
            row3.addView(TextView(ctx).apply {
                text = "Next: Stage ${nextLocked.number}  ${nf.format(remaining)} XP left"
                textSize = 12f
                typeface = bodyFont ?: Typeface.DEFAULT
                setTextColor(Color.parseColor("#94A3B8"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row3.addView(TextView(ctx).apply {
                text = "${nf.format(userXp)} / ${nf.format(nextLocked.unlockXp)} XP"
                textSize = 12f
                fontFeatureSettings = "tnum"
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#E2E8F0"))
            })
        }
        card.addView(row3)

        // Row 4: Cohesive sky-cyan gradient bar
        val frac = if (allUnlocked) {
            1f
        } else {
            (userXp.toFloat() / nextLocked.unlockXp.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        }
        card.addView(buildGradientProgressBar(ctx, d, frac, heightDp = 5f, topMarginDp = 8f))
        return card
    }

    private fun buildTimelineNode(
        ctx: Context,
        d: Float,
        stage: LearningStage,
        unlocked: Boolean,
        isPrimaryActive: Boolean,
        completed: Boolean,
        isNextLocked: Boolean
    ): View {
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        return FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                when {
                    completed -> {
                        setColor(Color.parseColor("#22C55E"))
                        setStroke((3f * d).toInt().coerceAtLeast(2), Color.parseColor("#3322C55E"))
                    }
                    isPrimaryActive -> {
                        colors = intArrayOf(Color.parseColor("#7DD3FC"), Color.parseColor("#38BDF8"))
                        gradientType = GradientDrawable.LINEAR_GRADIENT
                        setStroke((3f * d).toInt().coerceAtLeast(2), Color.parseColor("#4038BDF8"))
                    }
                    unlocked -> {
                        setColor(Color.parseColor("#E6101B30"))
                        setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#7338BDF8"))
                    }
                    else -> {
                        setColor(Color.parseColor("#E60D1424"))
                        setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#7394A3B8"))
                    }
                }
            }
            when {
                completed -> addView(TextView(ctx).apply {
                    text = "✓"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#090D16"))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
                isPrimaryActive -> addView(TextView(ctx).apply {
                    text = stage.number.toString()
                    textSize = 14.5f
                    fontFeatureSettings = "tnum"
                    gravity = Gravity.CENTER
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#090D16"))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
                unlocked -> addView(TextView(ctx).apply {
                    text = stage.number.toString()
                    textSize = 14f
                    fontFeatureSettings = "tnum"
                    gravity = Gravity.CENTER
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#7DD3FC"))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
                isNextLocked -> addView(ImageView(ctx).apply {
                    setImageResource(DesignR.drawable.ic_lock_vec)
                    imageTintList = ColorStateList.valueOf(Color.parseColor("#CBD5E1"))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val sz = (15f * d).toInt()
                    layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.CENTER)
                })
                else -> addView(TextView(ctx).apply {
                    text = stage.number.toString()
                    textSize = 13.5f
                    fontFeatureSettings = "tnum"
                    gravity = Gravity.CENTER
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#94A3B8"))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
            }
        }
    }

    /**
     * Single unified stage card used for ALL 4 stages so every container matches Stage 1's exact
     * dimensions, vertical rhythm, logo frame size, chip strip, divider, and footer CTA height.
     */
    private fun buildUniformStageCard(
        ctx: Context,
        d: Float,
        nf: NumberFormat,
        stage: LearningStage,
        unlocked: Boolean,
        isPrimaryActive: Boolean,
        completed: Boolean,
        stage1Pct: Int,
        userXp: Int
    ): View {
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)

        val cardBg = when {
            isPrimaryActive -> R.drawable.bg_stages_active_card
            unlocked -> R.drawable.bg_stages_uniform_card
            else -> R.drawable.bg_stages_locked_card
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(cardBg)
            setPadding((16f * d).toInt(), (14f * d).toInt(), (16f * d).toInt(), (13f * d).toInt())
            isClickable = true
            isFocusable = true
            foreground = ResourcesCompat.getDrawable(resources, DesignR.drawable.glass_press, ctx.theme)
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                if (unlocked) {
                    navigateToStage(stage)
                } else {
                    showLockedStageSheet(stage, userXp)
                }
            }
        }

        // 1. Header Row (fixed 64dp height for uniform title + logo alignment across 1-line & 2-line titles)
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (62f * d).roundToInt()
            )
        }

        val titleCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (12f * d).toInt()
            }
        }

        // Clean dot-free eyebrow: "STAGE N" + compact status badge
        val eyebrowRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        eyebrowRow.addView(TextView(ctx).apply {
            text = "STAGE ${stage.number}"
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                when {
                    completed -> Color.parseColor("#22C55E")
                    isPrimaryActive -> Color.parseColor("#38BDF8")
                    unlocked -> Color.parseColor("#7DD3FC")
                    else -> Color.parseColor("#94A3B8")
                }
            )
        })
        val statusText = when {
            completed -> "COMPLETED"
            isPrimaryActive -> "ACTIVE"
            unlocked -> "READY"
            else -> "LOCKED"
        }
        eyebrowRow.addView(TextView(ctx).apply {
            text = statusText
            textSize = 9.5f
            letterSpacing = 0.06f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                when {
                    completed -> Color.parseColor("#4ADE80")
                    isPrimaryActive -> Color.parseColor("#7DD3FC")
                    unlocked -> Color.parseColor("#CBD5E1")
                    else -> Color.parseColor("#94A3B8")
                }
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(
                    when {
                        completed -> Color.parseColor("#2622C55E")
                        isPrimaryActive -> Color.parseColor("#2438BDF8")
                        unlocked -> Color.parseColor("#14FFFFFF")
                        else -> Color.parseColor("#12FFFFFF")
                    }
                )
                setStroke(
                    (0.75f * d).toInt().coerceAtLeast(1),
                    when {
                        completed -> Color.parseColor("#5922C55E")
                        isPrimaryActive -> Color.parseColor("#5938BDF8")
                        else -> Color.parseColor("#24FFFFFF")
                    }
                )
            }
            setPadding((7f * d).toInt(), (2f * d).toInt(), (7f * d).toInt(), (2f * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (7f * d).toInt() }
        })
        titleCol.addView(eyebrowRow)

        titleCol.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 17f
            letterSpacing = -0.02f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (unlocked) Color.WHITE else Color.parseColor("#EBF2FF"))
            setPadding(0, (4f * d).toInt(), 0, 0)
        })
        header.addView(titleCol)

        // Uniform 62dp × 62dp rounded frosted dark-glass squircle holding each stage's EXACT previous logo
        header.addView(buildStageLogoFrame(ctx, d, stage, isPrimaryActive, unlocked))
        card.addView(header)

        // 2. Non-clipping horizontal scrollable chip strip
        card.addView(buildChipStrip(ctx, d, chipsForStage(stage), isPrimaryActive, unlocked))

        // Flexible spacer aligns progress slot, divider, and footer cleanly across ALL 4 cards
        card.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        })

        // 3. Real metric / progress slot (NO fake percentages on Stages 2–4)
        when {
            unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 0 -> {
                card.addView(
                    buildGradientProgressBar(
                        ctx, d,
                        (stage1Pct / 100f).coerceIn(0f, 1f),
                        heightDp = 4f,
                        topMarginDp = 6f
                    )
                )
            }
            !unlocked -> {
                val frac = (userXp.toFloat() / stage.unlockXp.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                card.addView(
                    buildGradientProgressBar(
                        ctx, d,
                        frac,
                        heightDp = 4f,
                        topMarginDp = 6f,
                        muted = true
                    )
                )
            }
            else -> {
                card.addView(TextView(ctx).apply {
                    text = moduleHighlightForStage(stage)
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (2f * d).toInt() }
                })
            }
        }

        // 4. Hairline divider
        card.addView(View(ctx).apply {
            setBackgroundColor(Color.parseColor("#14FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (1f * d).toInt().coerceAtLeast(1)
            ).apply { topMargin = (10f * d).toInt() }
        })

        // 5. Uniform Footer Row (exact same 38dp pill height on ALL 4 cards)
        val footer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (9f * d).toInt() }
        }
        val footerMeta = when {
            !unlocked -> {
                val rem = (stage.unlockXp - userXp).coerceAtLeast(0)
                "${nf.format(rem)} XP left"
            }
            stage == LearningStage.STAGE_1 && stage1Pct >= 0 -> "$stage1Pct% complete"
            else -> footerCueForStage(stage)
        }
        footer.addView(TextView(ctx).apply {
            text = footerMeta
            textSize = 12.5f
            fontFeatureSettings = "tnum"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = bodyFont ?: Typeface.DEFAULT
            setTextColor(Color.parseColor("#94A3B8"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (10f * d).toInt()
            }
        })

        footer.addView(TextView(ctx).apply {
            text = if (unlocked) "Enter Stage  ›" else "Preview  ›"
            textSize = 12f
            maxLines = 1
            gravity = Gravity.CENTER
            minHeight = (38f * d).toInt()
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            when {
                isPrimaryActive -> {
                    setTextColor(Color.parseColor("#090D16"))
                    setBackgroundResource(DesignR.drawable.bg_primary_pill)
                }
                unlocked -> {
                    setTextColor(Color.parseColor("#7DD3FC"))
                    setBackgroundResource(R.drawable.bg_stages_open_pill)
                }
                else -> {
                    setTextColor(Color.parseColor("#CBD5E1"))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 999f * d
                        setColor(Color.parseColor("#14FFFFFF"))
                        setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#26FFFFFF"))
                    }
                }
            }
            setPadding((15f * d).toInt(), 0, (15f * d).toInt(), 0)
        })
        card.addView(footer)

        return card
    }

    /**
     * Uniform `62dp × 62dp` rounded dark-glass squircle container framing each stage's EXACT
     * previous logo cleanly (`ic_comm_aiconvo`, `ic_code_arena`, `ic_stage3_prev_logo`,
     * `ic_stage4_prev_logo`) with zero white/black square glare.
     */
    private fun buildStageLogoFrame(
        ctx: Context,
        d: Float,
        stage: LearningStage,
        isPrimaryActive: Boolean,
        unlocked: Boolean
    ): View {
        val sz = (62f * d).roundToInt()
        val radiusPx = 16f * d
        val isFullBleed = stage == LearningStage.STAGE_2

        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            setBackgroundResource(R.drawable.bg_stages_logo_frame)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            clipToOutline = true
        }

        val img = ImageView(ctx).apply {
            setImageResource(stageArtRes(stage))
            contentDescription = null
            alpha = if (unlocked) 1f else 0.72f
            if (isFullBleed) {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            } else {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = (5f * d).roundToInt()
                setPadding(pad, pad, pad, pad)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }
        frame.addView(img)

        // Subtle crisp hairline rim on top so full-bleed and transparent logos share one identical border
        frame.addView(View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = if (isPrimaryActive) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(Color.TRANSPARENT)
                    setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#5938BDF8"))
                }
            } else {
                ResourcesCompat.getDrawable(resources, R.drawable.bg_stages_logo_rim, ctx.theme)
            }
        })

        return frame
    }

    private fun buildChipStrip(
        ctx: Context,
        d: Float,
        labels: List<String>,
        isPrimaryActive: Boolean,
        unlocked: Boolean
    ): View {
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10f * d).toInt() }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labels.forEachIndexed { idx, label ->
            row.addView(TextView(ctx).apply {
                text = label
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    when {
                        isPrimaryActive -> Color.parseColor("#E2E8F0")
                        unlocked -> Color.parseColor("#CBD5E1")
                        else -> Color.parseColor("#94A3B8")
                    }
                )
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f * d
                    setColor(
                        when {
                            isPrimaryActive -> Color.parseColor("#1A38BDF8")
                            unlocked -> Color.parseColor("#1238BDF8")
                            else -> Color.parseColor("#0DFFFFFF")
                        }
                    )
                    setStroke(
                        (1f * d).toInt().coerceAtLeast(1),
                        when {
                            isPrimaryActive -> Color.parseColor("#4D38BDF8")
                            unlocked -> Color.parseColor("#2E38BDF8")
                            else -> Color.parseColor("#1AFFFFFF")
                        }
                    )
                }
                setPadding((10f * d).toInt(), (4.5f * d).toInt(), (10f * d).toInt(), (4.5f * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < labels.lastIndex) marginEnd = (6f * d).toInt()
                }
            })
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildGradientProgressBar(
        ctx: Context,
        d: Float,
        fraction: Float,
        heightDp: Float,
        topMarginDp: Float,
        muted: Boolean = false
    ): View {
        val track = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (heightDp * d).toInt().coerceAtLeast(4)
            ).apply { topMargin = (topMarginDp * d).toInt() }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(Color.parseColor("#1AFFFFFF"))
            }
        }
        val fill = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                if (muted) {
                    intArrayOf(Color.parseColor("#6638BDF8"), Color.parseColor("#A638BDF8"))
                } else {
                    intArrayOf(Color.parseColor("#0EA5E9"), Color.parseColor("#38BDF8"), Color.parseColor("#7DD3FC"))
                }
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
            }
        }
        track.addView(fill)
        track.post {
            val w = (track.width * fraction.coerceIn(0f, 1f)).roundToInt()
            val lp = fill.layoutParams
            lp.width = w
            fill.layoutParams = lp
        }
        return track
    }

    private fun showLockedStageSheet(stage: LearningStage, userXp: Int) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val nf = NumberFormat.getNumberInstance(Locale.US)
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val remaining = (stage.unlockXp - userXp).coerceAtLeast(0)
        val frac = (userXp.toFloat() / stage.unlockXp.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val highestUnlocked = LearningStage.entries.lastOrNull { LearningStage.isUnlocked(it, userXp) }
            ?: LearningStage.STAGE_1

        val dialog = BottomSheetDialog(ctx)
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_stages_locked_card)
            setPadding((20f * d).toInt(), (12f * d).toInt(), (20f * d).toInt(), (24f * d).toInt())
        }
        sheet.addView(View(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams((36f * d).toInt(), (4f * d).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (16f * d).toInt()
            }
        })

        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 19f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (10f * d).toInt()
            }
        })
        titleRow.addView(TextView(ctx).apply {
            text = "LOCKED"
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#94A3B8"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(Color.parseColor("#14FFFFFF"))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#26FFFFFF"))
            }
            setPadding((10f * d).toInt(), (4f * d).toInt(), (10f * d).toInt(), (4f * d).toInt())
        })
        sheet.addView(titleRow)

        sheet.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} / ${nf.format(stage.unlockXp)} XP  ${nf.format(remaining)} XP left"
            textSize = 12.5f
            fontFeatureSettings = "tnum"
            typeface = bodyFont ?: Typeface.DEFAULT
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (8f * d).toInt(), 0, 0)
        })

        sheet.addView(buildGradientProgressBar(ctx, d, frac, heightDp = 5f, topMarginDp = 10f, muted = true))

        sheet.addView(TextView(ctx).apply {
            text = "INCLUDED MODULES"
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (16f * d).toInt(), 0, (8f * d).toInt())
        })
        sheet.addView(TextView(ctx).apply {
            text = previewFeaturesFor(stage).joinToString("\n") { "—  $it" }
            textSize = 13.5f
            setLineSpacing(4f * d, 1f)
            typeface = bodyFont ?: Typeface.DEFAULT
            setTextColor(Color.parseColor("#E2E8F0"))
        })

        sheet.addView(TextView(ctx).apply {
            text = "Earn XP in Stage ${highestUnlocked.number}"
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = (48f * d).toInt()
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#090D16"))
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (18f * d).toInt() }
            setOnClickListener {
                dialog.dismiss()
                navigateToStage(highestUnlocked)
            }
        })

        sheet.addView(TextView(ctx).apply {
            text = "Close"
            textSize = 13.5f
            gravity = Gravity.CENTER
            minHeight = (44f * d).toInt()
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8f * d).toInt() }
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setContentView(sheet)
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
        (sheet.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.show()
    }

    private fun navigateToStage(stage: LearningStage) {
        savedScrollY = _binding?.scrollStages?.scrollY ?: savedScrollY
        val target = when (stage) {
            LearningStage.STAGE_1 -> com.edusync.feature.stage1.hub.Stage1HomeFragment()
            LearningStage.STAGE_2 -> com.edusync.feature.stage2.hub.Stage2HomeFragment()
            LearningStage.STAGE_3 -> com.edusync.feature.stage3.hub.Stage3HomeFragment()
            LearningStage.STAGE_4 -> com.edusync.feature.stage4.hub.Stage4HomeFragment()
        }
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, target)
            .addToBackStack("stage${stage.number}")
            .commit()
    }

    /** Exact previous logos for each stage (with clean transparent-edge copies for Stages 3 & 4). */
    private fun stageArtRes(stage: LearningStage): Int = when (stage) {
        LearningStage.STAGE_1 -> DesignR.drawable.ic_comm_aiconvo
        LearningStage.STAGE_2 -> DesignR.drawable.ic_code_arena
        LearningStage.STAGE_3 -> R.drawable.ic_stage3_prev_logo
        LearningStage.STAGE_4 -> R.drawable.ic_stage4_prev_logo
    }

    private fun moduleHighlightForStage(stage: LearningStage): String = when (stage) {
        LearningStage.STAGE_1 -> "Speaking, Reading, Writing & AI Coach"
        LearningStage.STAGE_2 -> "Practice sprints, duels & language tracks"
        LearningStage.STAGE_3 -> "Cloud IDE, repos, squads & code review"
        LearningStage.STAGE_4 -> "Hiring portal, mock rounds & ATS resume"
    }

    private fun footerCueForStage(stage: LearningStage): String = when (stage) {
        LearningStage.STAGE_1 -> "Ready to start"
        LearningStage.STAGE_2 -> "Coding Arena"
        LearningStage.STAGE_3 -> "Project Studio"
        LearningStage.STAGE_4 -> "Career Suite"
    }

    private fun chipsForStage(stage: LearningStage): List<String> = when (stage) {
        LearningStage.STAGE_1 -> listOf("Reading", "Listening", "Writing", "AI Tutor")
        LearningStage.STAGE_2 -> listOf("C / C++", "Python", "Arena", "Courses")
        LearningStage.STAGE_3 -> listOf("Workspace", "Repos", "Squads", "Review")
        LearningStage.STAGE_4 -> listOf("Jobs", "Mock AI", "Resume", "Portfolio")
    }

    private fun previewFeaturesFor(stage: LearningStage): List<String> = when (stage) {
        LearningStage.STAGE_1 -> listOf("Reading", "Listening", "Writing", "Speaking", "Vocabulary", "AI Tutor")
        LearningStage.STAGE_2 -> listOf("C / C++", "Python", "Coding Arena", "Code Quest", "Bug Hunter", "Courses")
        LearningStage.STAGE_3 -> listOf("Workspace", "File Editor", "Repos", "Squads", "Problems", "AI Helper")
        LearningStage.STAGE_4 -> listOf("Aptitude", "Mock Interviews", "Resume", "Jobs", "Portfolio")
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollStages?.scrollY ?: savedScrollY
        lastRenderKey = ""
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val NODE_SIZE_DP = 36f
        private const val NODE_GAP_DP = 12f
        private const val CARD_HEIGHT_DP = 212f
        private const val CARD_GAP_DP = 14f
    }
}
