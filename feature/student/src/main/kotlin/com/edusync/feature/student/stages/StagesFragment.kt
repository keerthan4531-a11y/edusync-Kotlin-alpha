package com.edusync.feature.student.stages

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamBitmapDecoder
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.databinding.FragmentStagesBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * Redesigned EduSync Stages Roadmap.
 *
 * - Single clean top bar (`Stages` | subtle frosted dark-glass `My Path ›` pill).
 * - Summary Card with real `{unlocked}/4 Stages Unlocked`, cyan `{xp} XP` pill,
 *   4 connected milestone pips, explicit next-unlock label, and slim progress bar.
 * - Continuous 2dp vertical timeline behind `1`, lock icon, `3`, `4` (zero `L` prefix, zero breaks).
 * - Dynamic Active (Stage 1 — ONLY bright solid white CTA), Next-Locked (Stage 2 — calm neutral),
 *   and compact single-line Future-Locked rows (Stage 3 & 4) opening a Preview Bottom Sheet.
 * - Stage 1 completion % is synced directly with Home's `"PATH DONE"` (`StudentRepository.learningTasks`).
 */
class StagesFragment : Fragment() {

    private var _binding: FragmentStagesBinding? = null
    private val binding get() = _binding!!

    private var savedScrollY = 0
    private var lastRenderKey = ""
    private var cachedXp = 0
    private var cachedStage1Pct = 0
    private val nodeViews = mutableListOf<Pair<View, Boolean>>() // (nodeCircle, isUnlocked)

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
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollStages,
            minTopPad = (104 * density).toInt(),
            minBottomPad = (140 * density).toInt()
        )

        binding.stagesEmptyState.configure(
            badge = "",
            title = "No stages available",
            subtitle = "Check back later for your roadmap."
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

    private fun computeStage1Percent(tasks: List<com.edusync.core.model.LearningTask>): Int {
        val total = tasks.size
        if (total <= 0) return -1
        val done = tasks.count { it.completed }
        return ((done * 100) / total).coerceIn(0, 100)
    }

    private fun renderState(userXp: Int, stage1Pct: Int, force: Boolean) {
        val b = _binding ?: return
        val key = "$userXp|$stage1Pct"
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
        val nf = NumberFormat.getInstance()
        val unlockedCount = stages.count { LearningStage.isUnlocked(it, userXp) }
        val nextLocked = stages.firstOrNull { !LearningStage.isUnlocked(it, userXp) }
        val highestUnlocked = stages.lastOrNull { LearningStage.isUnlocked(it, userXp) } ?: stages.first()

        // 1. Top Summary Card
        b.stagesSummaryHost.removeAllViews()
        b.stagesSummaryHost.addView(buildSummaryCard(ctx, d, nf, userXp, unlockedCount, nextLocked, stage1Pct))

        // 2. Continuous Timeline Rows
        b.stagesContainer.removeAllViews()
        nodeViews.clear()
        val nodeSizePx = (36f * d).toInt()
        val colWidthPx = (36f * d).toInt()

        stages.forEachIndexed { idx, stage ->
            val unlocked = LearningStage.isUnlocked(stage, userXp)
            val isCompleted = unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 100
            val isImmediateNextLocked = !unlocked && stage == nextLocked
            val isCompactFutureLocked = !unlocked && !isImmediateNextLocked
            val isLast = idx == stages.lastIndex

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                gravity = if (isCompactFutureLocked) Gravity.CENTER_VERTICAL else Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = if (isLast) 0 else if (isCompactFutureLocked) (10f * d).toInt() else (12f * d).toInt()
                }
            }

            // Left Node Column (NO "L" prefix!)
            val nodeCol = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    colWidthPx,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (12f * d).toInt()
                    if (!isCompactFutureLocked) {
                        topMargin = (20f * d).toInt()
                    }
                }
            }
            val nodeCircle = buildTimelineNode(ctx, d, stage.number, unlocked, isCompleted, isImmediateNextLocked, nodeSizePx)
            nodeCol.addView(nodeCircle)
            nodeViews += (nodeCircle to unlocked)

            // Right Stage Card
            val card: View = when {
                unlocked -> buildUnlockedCard(ctx, d, stage, isCompleted, stage1Pct)
                isImmediateNextLocked -> buildNextLockedCard(ctx, d, nf, stage, userXp, highestUnlocked)
                else -> buildCompactLockedRow(ctx, d, nf, stage, userXp, highestUnlocked)
            }
            row.addView(nodeCol)
            row.addView(card)
            b.stagesContainer.addView(row)
        }

        // Compute exact node center Y coordinates after layout for ZERO-break continuous vertical line
        b.stagesContainer.post {
            val vb = _binding ?: return@post
            if (nodeViews.size >= 2) {
                val frameLoc = IntArray(2)
                vb.stagesTimelineFrame.getLocationInWindow(frameLoc)
                val centers = nodeViews.map { (node, unlocked) ->
                    val loc = IntArray(2)
                    node.getLocationInWindow(loc)
                    val cy = (loc[1] - frameLoc[1]) + node.height / 2f
                    cy to unlocked
                }
                val segs = (0 until centers.lastIndex).map { i ->
                    StagesTimelineConnectorView.Segment(
                        startY = centers[i].first,
                        endY = centers[i + 1].first,
                        solidUnlocked = centers[i].second
                    )
                }
                vb.stagesConnectorLine.setSegments(colWidthPx / 2f, segs)
            }
            GlassRimHelper.applyToTree(vb.stagesSummaryHost)
            GlassRimHelper.applyToTree(vb.stagesContainer)
        }
    }

    private fun buildSummaryCard(
        ctx: android.content.Context,
        d: Float,
        nf: NumberFormat,
        userXp: Int,
        unlockedCount: Int,
        nextLocked: LearningStage?,
        stage1Pct: Int
    ): View {
        val cyan = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val divider = ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider)
        val allUnlocked = nextLocked == null

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            val pad = (16f * d).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Row 1: "{unlocked} / 4 Stages Unlocked" + cyan "{xp} XP" pill
        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row1.addView(TextView(ctx).apply {
            text = "$unlockedCount / 4 Stages Unlocked"
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(onSurface)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row1.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} XP"
            textSize = 12f
            fontFeatureSettings = "tnum"
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(cyan)
            background = rectBg(ColorUtils.setAlphaComponent(cyan, 28), ColorUtils.setAlphaComponent(cyan, 86), 999f * d, d)
            setPadding((10f * d).toInt(), (4f * d).toInt(), (10f * d).toInt(), (4f * d).toInt())
        })
        card.addView(row1)

        // Row 2: 4 horizontal connected milestone pips
        val pipsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (22f * d).toInt()
            ).apply { topMargin = (14f * d).toInt() }
        }
        LearningStage.entries.forEachIndexed { idx, stage ->
            val unlocked = LearningStage.isUnlocked(stage, userXp)
            val completed = unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 100
            val pip = View(ctx).apply {
                val sz = if (unlocked) (14f * d).toInt() else (11f * d).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = when {
                    completed -> GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(green)
                        setStroke((2f * d).toInt(), ColorUtils.setAlphaComponent(green, 90))
                    }
                    unlocked -> GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(cyan)
                        setStroke((2.5f * d).toInt(), ColorUtils.setAlphaComponent(cyan, 85))
                    }
                    else -> GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke((1.5f * d).toInt().coerceAtLeast(1), onSecondary)
                    }
                }
            }
            pipsRow.addView(pip)
            if (idx < LearningStage.entries.lastIndex) {
                val segColor = when {
                    completed -> green
                    unlocked -> cyan
                    else -> divider
                }
                pipsRow.addView(View(ctx).apply {
                    setBackgroundColor(segColor)
                    layoutParams = LinearLayout.LayoutParams(0, (2f * d).toInt().coerceAtLeast(1), 1f)
                })
            }
        }
        card.addView(pipsRow)

        // Row 3: Explicit next-unlock label + "{current} / {next} XP"
        val row3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12f * d).toInt() }
        }
        if (allUnlocked) {
            row3.addView(TextView(ctx).apply {
                text = "All stages unlocked!"
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(green)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        } else {
            val targetXp = nextLocked!!.unlockXp
            val remaining = (targetXp - userXp).coerceAtLeast(0)
            row3.addView(TextView(ctx).apply {
                text = "Next: Stage ${nextLocked.number} • ${nf.format(remaining)} XP left"
                textSize = 12f
                setTextColor(onSecondary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row3.addView(TextView(ctx).apply {
                text = "${nf.format(userXp)} / ${nf.format(targetXp)} XP"
                textSize = 11.5f
                fontFeatureSettings = "tnum"
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(onSurface)
            })
        }
        card.addView(row3)

        // Row 4: Slim 6dp progress bar
        val targetMax = nextLocked?.unlockXp ?: 1
        val pctProgress = if (allUnlocked) 100 else ((userXp.toFloat() / targetMax.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
        card.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = 100
            progressTintList = ColorStateList.valueOf(if (allUnlocked) green else cyan)
            progressBackgroundTintList = ColorStateList.valueOf(divider)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (6f * d).toInt().coerceAtLeast(4)
            ).apply { topMargin = (8f * d).toInt() }
            PageMotionBlueprint.animateProgressFill(this, pctProgress)
        })

        return card
    }

    private fun buildTimelineNode(
        ctx: android.content.Context,
        d: Float,
        stageNumber: Int,
        unlocked: Boolean,
        isCompleted: Boolean,
        isImmediateNextLocked: Boolean,
        sizePx: Int
    ): View {
        val cyan = Color.parseColor("#38BDF8")
        val green = Color.parseColor("#22C55E")
        val darkInk = Color.parseColor("#090D16")
        val slate = Color.parseColor("#94A3B8")

        return FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(sizePx, sizePx)
            background = when {
                isCompleted -> GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(green)
                }
                unlocked -> GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(cyan)
                }
                else -> GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#CC0B1220"))
                    setStroke((1.5f * d).toInt().coerceAtLeast(1), slate)
                }
            }

            if (isCompleted) {
                addView(TextView(ctx).apply {
                    text = "✓"
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(darkInk)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                })
            } else if (isImmediateNextLocked) {
                addView(ImageView(ctx).apply {
                    setImageResource(DesignR.drawable.ic_lock_vec)
                    imageTintList = ColorStateList.valueOf(slate)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = FrameLayout.LayoutParams((16f * d).toInt(), (16f * d).toInt(), Gravity.CENTER)
                })
            } else {
                addView(TextView(ctx).apply {
                    text = "$stageNumber"
                    textSize = 13.5f
                    fontFeatureSettings = "tnum"
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(if (unlocked) darkInk else slate)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                })
            }
        }
    }

    private fun buildUnlockedCard(
        ctx: android.content.Context,
        d: Float,
        stage: LearningStage,
        isCompleted: Boolean,
        stage1Pct: Int
    ): View {
        val cyan = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = if (isCompleted) green else cyan

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            val pad = (16f * d).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                navigateToStage(stage)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(card)

        // Header Row: Eyebrow + Title + Uniform 52dp Icon Slot
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (12f * d).toInt()
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = if (isCompleted) "STAGE ${stage.number} • COMPLETED" else "STAGE ${stage.number} • ACTIVE"
            textSize = 10f
            letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
        })
        textCol.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 17.5f
            letterSpacing = -0.02f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSurface)
            setPadding(0, (4f * d).toInt(), 0, 0)
        })
        headerRow.addView(textCol)
        headerRow.addView(buildUniformIconSlot(ctx, d, stageArtRes(stage), 52f, 14f, 8f))
        card.addView(headerRow)

        // Compact single-line Chip Row
        card.addView(buildChipRow(ctx, d, compactChipsFor(stage), subtle = false))

        // Footer: real Stage 1 % (synced with Home PATH DONE) + ONLY bright solid white CTA!
        val footer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14f * d).toInt() }
        }
        val statusLabel = when {
            stage == LearningStage.STAGE_1 && stage1Pct >= 0 -> "$stage1Pct% complete"
            else -> "Ready to continue"
        }
        footer.addView(TextView(ctx).apply {
            text = statusLabel
            textSize = 12f
            fontFeatureSettings = "tnum"
            setTextColor(onSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        footer.addView(TextView(ctx).apply {
            text = "Enter Stage  ›"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = (42f * d).toInt()
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((16f * d).toInt(), (9f * d).toInt(), (16f * d).toInt(), (9f * d).toInt())
        })
        card.addView(footer)

        return card
    }

    private fun buildNextLockedCard(
        ctx: android.content.Context,
        d: Float,
        nf: NumberFormat,
        stage: LearningStage,
        userXp: Int,
        highestUnlocked: LearningStage
    ): View {
        val skyMuted = Color.parseColor("#A638BDF8") // Calm muted sky-blue, ZERO green/yellow/purple!
        val remaining = (stage.unlockXp - userXp).coerceAtLeast(0)
        val pct = ((userXp.toFloat() / stage.unlockXp.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            val pad = (16f * d).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                showLockedPreviewSheet(stage, userXp, highestUnlocked)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(card)

        // Header Row: Muted slate eyebrow + title + matching 52dp icon slot
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (12f * d).toInt()
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = "STAGE ${stage.number} • LOCKED"
            textSize = 10f
            letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
        })
        textCol.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 17.5f
            letterSpacing = -0.02f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
            setPadding(0, (4f * d).toInt(), 0, 0)
        })
        headerRow.addView(textCol)
        headerRow.addView(buildUniformIconSlot(ctx, d, stageArtRes(stage), 52f, 14f, 8f))
        card.addView(headerRow)

        card.addView(buildChipRow(ctx, d, compactChipsFor(stage), subtle = true))

        // Unlock footer
        val metaRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14f * d).toInt() }
        }
        metaRow.addView(TextView(ctx).apply {
            text = "Unlocks at ${nf.format(stage.unlockXp)} XP"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        metaRow.addView(TextView(ctx).apply {
            text = "${nf.format(remaining)} XP left"
            textSize = 11.5f
            fontFeatureSettings = "tnum"
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
        })
        card.addView(metaRow)

        card.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = 100
            progressTintList = ColorStateList.valueOf(skyMuted)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#1AFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (6f * d).toInt().coerceAtLeast(4)
            ).apply { topMargin = (7f * d).toInt() }
            PageMotionBlueprint.animateProgressFill(this, pct)
        })

        card.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} / ${nf.format(stage.unlockXp)} XP"
            textSize = 11f
            fontFeatureSettings = "tnum"
            gravity = Gravity.END
            setTextColor(Color.parseColor("#94A3B8"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (5f * d).toInt() }
        })

        return card
    }

    private fun buildCompactLockedRow(
        ctx: android.content.Context,
        d: Float,
        nf: NumberFormat,
        stage: LearningStage,
        userXp: Int,
        highestUnlocked: LearningStage
    ): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((10f * d).toInt(), (9f * d).toInt(), (14f * d).toInt(), (9f * d).toInt())
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (56f * d).toInt(), 1f)
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                showLockedPreviewSheet(stage, userXp, highestUnlocked)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(row)

        row.addView(buildUniformIconSlot(ctx, d, stageArtRes(stage), 36f, 10f, 5f))

        val titlePart = stage.title
        val cuePart = " • Unlocks at ${nf.format(stage.unlockXp)} XP"
        val sb = SpannableStringBuilder(titlePart + cuePart).apply {
            setSpan(ForegroundColorSpan(Color.parseColor("#EBFFFFFF")), 0, titlePart.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, titlePart.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Color.parseColor("#94A3B8")), titlePart.length, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        row.addView(TextView(ctx).apply {
            text = sb
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (11f * d).toInt()
            }
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                11,
                13,
                1,
                TypedValue.COMPLEX_UNIT_SP
            )
        })

        return row
    }

    private fun buildUniformIconSlot(
        ctx: android.content.Context,
        d: Float,
        artRes: Int,
        slotDp: Float,
        radiusDp: Float,
        padDp: Float
    ): View {
        val sz = (slotDp * d).toInt()
        val pad = (padDp * d).toInt()
        val rad = radiusDp * d
        return FrameLayout(ctx).apply {
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(sz, sz)

            addView(ImageView(ctx).apply {
                LowRamBitmapDecoder.loadInto(this, artRes, reqWidthDp = slotDp.toInt(), reqHeightDp = slotDp.toInt(), opaque = false)
                scaleType = ImageView.ScaleType.FIT_CENTER
                colorFilter = null
                imageTintList = null
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, (radiusDp - 2f).coerceAtLeast(4f) * d)
                    }
                }
                clipToOutline = true
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            })
        }
    }

    private fun buildChipRow(
        ctx: android.content.Context,
        d: Float,
        labels: List<String>,
        subtle: Boolean
    ): View {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12f * d).toInt() }

            labels.forEachIndexed { idx, label ->
                addView(TextView(ctx).apply {
                    text = label
                    textSize = 10.5f
                    maxLines = 1
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding((9f * d).toInt(), (4f * d).toInt(), (9f * d).toInt(), (4f * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < labels.lastIndex) marginEnd = (6f * d).toInt()
                    }
                })
            }
        }
    }

    private fun showLockedPreviewSheet(
        stage: LearningStage,
        userXp: Int,
        highestUnlocked: LearningStage
    ) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val nf = NumberFormat.getInstance()
        val remaining = (stage.unlockXp - userXp).coerceAtLeast(0)
        val pct = ((userXp.toFloat() / stage.unlockXp.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)

        val dialog = BottomSheetDialog(ctx)
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (22f * d).toInt()
            setPadding(pad, (14f * d).toInt(), pad, (26f * d).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(26f * d, 26f * d, 26f * d, 26f * d, 0f, 0f, 0f, 0f)
                setColor(Color.parseColor("#F50F172A"))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#26FFFFFF"))
            }
        }

        // Grab handle
        sheet.addView(View(ctx).apply {
            background = rectBg(Color.parseColor("#40FFFFFF"), Color.TRANSPARENT, 999f * d, d)
            layoutParams = LinearLayout.LayoutParams((36f * d).toInt(), (4f * d).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (16f * d).toInt()
            }
        })

        // Title + LOCKED pill
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        topRow.addView(TextView(ctx).apply {
            text = "LOCKED"
            textSize = 10f
            letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#94A3B8"))
            background = rectBg(Color.parseColor("#1FFFFFFF"), Color.parseColor("#2EFFFFFF"), 999f * d, d)
            setPadding((10f * d).toInt(), (4f * d).toInt(), (10f * d).toInt(), (4f * d).toInt())
        })
        sheet.addView(topRow)

        sheet.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} / ${nf.format(stage.unlockXp)} XP  •  ${nf.format(remaining)} XP left"
            textSize = 12.5f
            fontFeatureSettings = "tnum"
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (8f * d).toInt(), 0, 0)
        })

        sheet.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = 100
            progress = pct
            progressTintList = ColorStateList.valueOf(Color.parseColor("#A638BDF8"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#1AFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (6f * d).toInt().coerceAtLeast(4)
            ).apply { topMargin = (10f * d).toInt() }
        })

        sheet.addView(TextView(ctx).apply {
            text = "WHAT'S INSIDE"
            textSize = 10f
            letterSpacing = 0.09f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (18f * d).toInt(), 0, (8f * d).toInt())
        })

        previewChecklistFor(stage).forEach { feature ->
            sheet.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (7f * d).toInt() }

                addView(TextView(ctx).apply {
                    text = "✓"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#38BDF8"))
                    layoutParams = LinearLayout.LayoutParams((20f * d).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                })
                addView(TextView(ctx).apply {
                    text = feature
                    textSize = 13.5f
                    setTextColor(Color.parseColor("#E2E8F0"))
                })
            })
        }

        // Primary Earn XP CTA + Close
        sheet.addView(TextView(ctx).apply {
            text = "Earn XP in Stage ${highestUnlocked.number}"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#090D16"))
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48f * d).toInt()
            ).apply { topMargin = (16f * d).toInt() }
            setOnClickListener {
                dialog.dismiss()
                navigateToStage(highestUnlocked)
            }
        })
        sheet.addView(TextView(ctx).apply {
            text = "Close"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (40f * d).toInt()
            ).apply { topMargin = (6f * d).toInt() }
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setContentView(sheet)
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
        val tag = "stage${stage.number}"
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, target)
            .addToBackStack(tag)
            .commit()
    }

    private fun stageArtRes(stage: LearningStage): Int = when (stage) {
        LearningStage.STAGE_1 -> DesignR.drawable.ic_comm_aiconvo
        LearningStage.STAGE_2 -> DesignR.drawable.ic_code_arena
        LearningStage.STAGE_3 -> DesignR.drawable.img_slider_capstone
        LearningStage.STAGE_4 -> DesignR.drawable.img_slider_ai
    }

    private fun compactChipsFor(stage: LearningStage): List<String> = when (stage) {
        LearningStage.STAGE_1 -> listOf("Reading", "Listening", "Writing", "AI")
        LearningStage.STAGE_2 -> listOf("C / C++", "Python", "Arena", "Courses")
        LearningStage.STAGE_3 -> listOf("Workspace", "Repos", "Teams")
        LearningStage.STAGE_4 -> listOf("Aptitude", "Mock AI", "Resume")
    }

    private fun previewChecklistFor(stage: LearningStage): List<String> = when (stage) {
        LearningStage.STAGE_1 -> listOf("Reading", "Listening", "Writing", "Speaking", "AI Tutor")
        LearningStage.STAGE_2 -> listOf("C / C++", "Python", "Coding Arena", "Code Quest", "Bug Hunter", "Courses")
        LearningStage.STAGE_3 -> listOf("Workspace", "File Editor", "Repos", "Teams", "Problems", "AI Helper")
        LearningStage.STAGE_4 -> listOf("Aptitude", "Mock Interviews", "Resume", "Jobs")
    }

    private fun rectBg(fill: Int, stroke: Int, radiusPx: Float, d: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != Color.TRANSPARENT) {
                setStroke((1f * d).toInt().coerceAtLeast(1), stroke)
            }
        }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollStages?.scrollY ?: savedScrollY
        lastRenderKey = ""
        nodeViews.clear()
        super.onDestroyView()
        _binding = null
    }
}
