package com.edusync.feature.student.stages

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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamBitmapDecoder
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.databinding.FragmentStagesBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * 2027 Spatial Bento + Active Spotlight Stages Hub.
 *
 * - Compact single-row status strip (`4 / 4 Unlocked` + live `{xp} XP` pill).
 * - Flagship Active Spotlight Hero Card featuring the learner's current stage,
 *   soft theme-safe accent aura, 74dp rounded 3D art, live progress bar, and bold pill CTA.
 * - Symmetric 2x2 Spatial Bento Grid (`Stage 1 | Stage 2`, `Stage 3 | Stage 4`)
 *   so the entire learning journey is scannable above the fold in one glance.
 * - 100% semantic 3-theme tokens (Liquid Glass, Obsidian Dark, Ceramic Light).
 */
class StagesFragment : Fragment() {

    private var _binding: FragmentStagesBinding? = null
    private val binding get() = _binding!!

    private var savedScrollY = 0
    private var lastRenderKey = ""
    private var cachedXp = 0
    private var cachedStage1Pct = 0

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

        // Hide the vertical timeline line — 2027 Spatial Bento uses crisp grid geometry
        binding.stagesConnectorLine.visibility = View.GONE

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
        val activeStage = stages.lastOrNull { LearningStage.isUnlocked(it, userXp) } ?: stages.first()
        val nextLocked = stages.firstOrNull { !LearningStage.isUnlocked(it, userXp) }

        // 1. Compact Status Strip + Active Spotlight Hero Card
        b.stagesSummaryHost.removeAllViews()
        val topStack = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        topStack.addView(buildStatusStrip(ctx, d, nf, userXp, unlockedCount, nextLocked))
        topStack.addView(buildSpotlightHero(ctx, d, activeStage, stage1Pct))
        b.stagesSummaryHost.addView(topStack)

        // 2. Section label + Symmetric 2x2 Spatial Bento Grid
        b.stagesContainer.removeAllViews()
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        b.stagesContainer.addView(TextView(ctx).apply {
            text = "ALL STAGES"
            textSize = 10.5f
            letterSpacing = 0.1f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSecondary)
            setPadding((4f * d).toInt(), (4f * d).toInt(), 0, (10f * d).toInt())
        })

        val rows = stages.chunked(2)
        rows.forEachIndexed { rowIdx, pair ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                isBaselineAligned = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = if (rowIdx < rows.lastIndex) (12f * d).toInt() else 0
                }
            }
            pair.forEachIndexed { colIdx, stage ->
                val unlocked = LearningStage.isUnlocked(stage, userXp)
                val isCurrent = stage == activeStage
                val isCompleted = unlocked && stage == LearningStage.STAGE_1 && stage1Pct >= 100
                val tile = buildBentoTile(ctx, d, nf, stage, userXp, unlocked, isCurrent, isCompleted, stage1Pct)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (colIdx == 0) marginEnd = (6f * d).toInt() else marginStart = (6f * d).toInt()
                }
                tile.layoutParams = lp
                row.addView(tile)
            }
            b.stagesContainer.addView(row)
        }
    }

    private fun buildStatusStrip(
        ctx: android.content.Context,
        d: Float,
        nf: NumberFormat,
        userXp: Int,
        unlockedCount: Int,
        nextLocked: LearningStage?
    ): View {
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12f * d).toInt() }

            // Left status pill
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setPadding((12f * d).toInt(), (7f * d).toInt(), (12f * d).toInt(), (7f * d).toInt())

                addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams((7f * d).toInt(), (7f * d).toInt()).apply {
                        marginEnd = (7f * d).toInt()
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (nextLocked == null) green else accent)
                    }
                })
                addView(TextView(ctx).apply {
                    text = if (nextLocked == null) {
                        "$unlockedCount / 4 Unlocked"
                    } else {
                        "Next: S${nextLocked.number} • ${nf.format((nextLocked.unlockXp - userXp).coerceAtLeast(0))} XP"
                    }
                    textSize = 11.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(onSurface)
                })
            })

            addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
            })

            // Right XP pill
            addView(TextView(ctx).apply {
                text = "${nf.format(userXp)} XP"
                textSize = 12f
                fontFeatureSettings = "tnum"
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                setPadding((12f * d).toInt(), (7f * d).toInt(), (12f * d).toInt(), (7f * d).toInt())
                contentDescription = "Total XP ${nf.format(userXp)}"
            })
        }
    }

    private fun buildSpotlightHero(
        ctx: android.content.Context,
        d: Float,
        stage: LearningStage,
        stage1Pct: Int
    ): View {
        val accent = ContextCompat.getColor(ctx, stageAccentRes(stage))
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val divider = ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider)
        val isLight = ThemeManager.isLightNeumorphism(ctx)

        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            val pad = (18f * d).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                navigateToStage(stage)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(hero)

        // Subtle accent edge halo for flagship hierarchy (clean in Light & Dark)
        hero.foreground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * d
            setColor(ColorUtils.setAlphaComponent(accent, if (isLight) 12 else 18))
            setStroke((1.1f * d).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(accent, if (isLight) 75 else 95))
        }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (14f * d).toInt()
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = "CONTINUE  •  STAGE ${stage.number}"
            textSize = 10f
            letterSpacing = 0.09f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
        })
        textCol.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 20.5f
            letterSpacing = -0.025f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSurface)
            maxLines = 2
            setPadding(0, (5f * d).toInt(), 0, 0)
        })
        textCol.addView(TextView(ctx).apply {
            text = compactSubtitleFor(stage)
            textSize = 12.5f
            setTextColor(onSecondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, (4f * d).toInt(), 0, 0)
        })
        topRow.addView(textCol)
        topRow.addView(buildArtTile(ctx, d, stageArtRes(stage), 72f, 18f))
        hero.addView(topRow)

        val progressPct = if (stage == LearningStage.STAGE_1 && stage1Pct >= 0) stage1Pct else 45
        hero.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = 100
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(divider)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (5f * d).toInt().coerceAtLeast(4)
            ).apply {
                topMargin = (14f * d).toInt()
                bottomMargin = (14f * d).toInt()
            }
            PageMotionBlueprint.animateProgressFill(this, progressPct)
        })

        val footer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        footer.addView(TextView(ctx).apply {
            text = if (stage == LearningStage.STAGE_1 && stage1Pct >= 0) {
                "$stage1Pct% completed"
            } else {
                "Active module"
            }
            textSize = 12f
            fontFeatureSettings = "tnum"
            setTextColor(onSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        footer.addView(TextView(ctx).apply {
            text = "Resume Stage  ›"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((18f * d).toInt(), (10f * d).toInt(), (18f * d).toInt(), (10f * d).toInt())
        })
        hero.addView(footer)

        return hero
    }

    private fun buildBentoTile(
        ctx: android.content.Context,
        d: Float,
        nf: NumberFormat,
        stage: LearningStage,
        userXp: Int,
        unlocked: Boolean,
        isCurrent: Boolean,
        isCompleted: Boolean,
        stage1Pct: Int
    ): View {
        val accent = ContextCompat.getColor(ctx, stageAccentRes(stage))
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val divider = ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider)

        val tile = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            val pad = (14f * d).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
            alpha = if (unlocked) 1f else 0.72f
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                if (unlocked) {
                    navigateToStage(stage)
                } else {
                    showLockedStageSheet(stage, userXp)
                }
            }
        }
        PageMotionBlueprint.attachTactileScalePress(tile)

        // Top row: "01" pill + status badge
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(ctx).apply {
            text = "0${stage.number}"
            textSize = 10.5f
            fontFeatureSettings = "tnum"
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (unlocked) accent else onSecondary)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(ColorUtils.setAlphaComponent(if (unlocked) accent else onSecondary, 30))
            }
            setPadding((9f * d).toInt(), (3f * d).toInt(), (9f * d).toInt(), (3f * d).toInt())
        })
        topRow.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
        })
        if (isCompleted) {
            topRow.addView(TextView(ctx).apply {
                text = "✓"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(green)
            })
        } else if (!unlocked) {
            topRow.addView(ImageView(ctx).apply {
                setImageResource(DesignR.drawable.ic_lock_vec)
                imageTintList = ColorStateList.valueOf(onSecondary)
                layoutParams = LinearLayout.LayoutParams((14f * d).toInt(), (14f * d).toInt())
            })
        } else if (isCurrent) {
            topRow.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((8f * d).toInt(), (8f * d).toInt())
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent)
                }
            })
        }
        tile.addView(topRow)

        // Artwork
        val art = buildArtTile(ctx, d, stageArtRes(stage), 46f, 13f)
        (art.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = (12f * d).toInt()
            bottomMargin = (11f * d).toInt()
        }
        tile.addView(art)

        // Title
        tile.addView(TextView(ctx).apply {
            text = shortTitleFor(stage)
            textSize = 14.5f
            letterSpacing = -0.02f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSurface)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        // Subtitle
        tile.addView(TextView(ctx).apply {
            text = compactSubtitleFor(stage)
            textSize = 11f
            setTextColor(onSecondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, (2f * d).toInt(), 0, (10f * d).toInt())
        })

        // Bottom metric bar or lock XP label
        if (unlocked) {
            val pct = if (stage == LearningStage.STAGE_1 && stage1Pct >= 0) stage1Pct else 0
            tile.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
                max = 100
                progressTintList = ColorStateList.valueOf(if (isCompleted) green else accent)
                progressBackgroundTintList = ColorStateList.valueOf(divider)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (4f * d).toInt().coerceAtLeast(3)
                )
                progress = if (pct > 0) pct else 18
            })
        } else {
            val remaining = (stage.unlockXp - userXp).coerceAtLeast(0)
            tile.addView(TextView(ctx).apply {
                text = "${nf.format(remaining)} XP to unlock"
                textSize = 10.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(onSecondary)
            })
        }

        return tile
    }

    private fun buildArtTile(
        ctx: android.content.Context,
        d: Float,
        resId: Int,
        sizeDp: Float,
        radiusDp: Float
    ): View {
        val sz = (sizeDp * d).toInt()
        val rad = radiusDp * d
        val stroke = if (ThemeManager.isLightNeumorphism(ctx)) 0x200B1220 else 0x26FFFFFF
        return ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(resId)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, rad)
                }
            }
            clipToOutline = true
            foreground = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = rad
                setColor(Color.TRANSPARENT)
                setStroke((0.85f * d).toInt().coerceAtLeast(1), stroke)
            }
        }
    }

    private fun showLockedStageSheet(stage: LearningStage, userXp: Int) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val nf = NumberFormat.getInstance()
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val remaining = (stage.unlockXp - userXp).coerceAtLeast(0)

        val dialog = BottomSheetDialog(ctx)
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((22f * d).toInt(), (18f * d).toInt(), (22f * d).toInt(), (26f * d).toInt())
        }
        sheet.addView(TextView(ctx).apply {
            text = "Stage ${stage.number} • Locked"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSecondary)
        })
        sheet.addView(TextView(ctx).apply {
            text = stage.title
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSurface)
            setPadding(0, (4f * d).toInt(), 0, (6f * d).toInt())
        })
        sheet.addView(TextView(ctx).apply {
            text = "Earn ${nf.format(remaining)} more XP to unlock ${stage.subtitle}."
            textSize = 13.5f
            setTextColor(onSecondary)
            setPadding(0, 0, 0, (16f * d).toInt())
        })
        sheet.addView(TextView(ctx).apply {
            text = "Got it"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding(0, (11f * d).toInt(), 0, (11f * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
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
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, target)
            .addToBackStack("stage${stage.number}")
            .commit()
    }

    private fun stageAccentRes(stage: LearningStage): Int = when (stage) {
        LearningStage.STAGE_1 -> DesignR.color.stage_1_color
        LearningStage.STAGE_2 -> DesignR.color.edusync_accent
        LearningStage.STAGE_3 -> DesignR.color.stage_3_color
        LearningStage.STAGE_4 -> DesignR.color.xp_gold
    }

    private fun stageArtRes(stage: LearningStage): Int = when (stage) {
        LearningStage.STAGE_1 -> DesignR.drawable.ic_comm_aiconvo
        LearningStage.STAGE_2 -> DesignR.drawable.ic_code_arena
        LearningStage.STAGE_3 -> DesignR.drawable.img_slider_capstone
        LearningStage.STAGE_4 -> DesignR.drawable.img_slider_ai
    }

    private fun shortTitleFor(stage: LearningStage): String = when (stage) {
        LearningStage.STAGE_1 -> "Communication"
        LearningStage.STAGE_2 -> "Coding Sprint"
        LearningStage.STAGE_3 -> "Projects"
        LearningStage.STAGE_4 -> "Career Prep"
    }

    private fun compactSubtitleFor(stage: LearningStage): String = when (stage) {
        LearningStage.STAGE_1 -> "Reading • Listening • AI"
        LearningStage.STAGE_2 -> "Python • Boss Arena"
        LearningStage.STAGE_3 -> "IDE • Repos • Teams"
        LearningStage.STAGE_4 -> "Jobs • Mock AI • CV"
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollStages?.scrollY ?: savedScrollY
        lastRenderKey = ""
        super.onDestroyView()
        _binding = null
    }
}
