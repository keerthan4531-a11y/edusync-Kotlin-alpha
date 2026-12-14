package com.edusync.feature.student.stages

import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamBitmapDecoder
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.databinding.FragmentStagesBinding
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import java.text.NumberFormat

class StagesFragment : Fragment() {

    private var _binding: FragmentStagesBinding? = null
    private val binding get() = _binding!!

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
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        binding.btnOpenLearningPath.setOnClickListener {
            Haptics.nav(it, dragging = false)
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, LearningPathFragment())
                .addToBackStack("learning_path")
                .commit()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                SessionRepository.session
                    .distinctUntilChangedBy { it?.xp ?: 0 }
                    .collect { session ->
                        renderStages(session?.xp ?: 0)
                    }
            }
        }
    }

    private fun renderStages(userXp: Int) {
        val ctx = requireContext()
        binding.stagesContainer.removeAllViews()
        val nf = NumberFormat.getInstance()
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val dividerColor = ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider)
        val accentBrand = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val density = resources.displayMetrics.density
        val isLiquidGlass = ThemeManager.isLiquidGlass(ctx)
        val screenPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }

        val stageColors = listOf(
            ContextCompat.getColor(ctx, DesignR.color.stage_1_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_2_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_3_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_4_color)
        )

        // 1. Flagship Journey Mastery Pedestal
        val nextLocked = LearningStage.entries.firstOrNull { userXp < it.unlockXp }
        val unlockedCount = LearningStage.entries.count { userXp >= it.unlockXp }
        val summaryCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            ThemeManager.markAsHeroSurface(this)
            setPadding((20 * density).toInt(), (18 * density).toInt(), (20 * density).toInt(), (18 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (20 * density).toInt() }
        }
        val sumTop = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumTop.addView(TextView(ctx).apply {
            text = "$unlockedCount of 4 Stages Unlocked"
            textSize = 15.5f
            letterSpacing = -0.02f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        sumTop.addView(TextView(ctx).apply {
            text = "${nf.format(userXp)} XP"
            textSize = 13f
            fontFeatureSettings = "tnum"
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(accentBrand)
        })
        summaryCard.addView(sumTop)

        val nextText = if (nextLocked != null) {
            val remaining = (nextLocked.unlockXp - userXp).coerceAtLeast(0)
            "${nf.format(remaining)} XP to unlock Stage ${nextLocked.number}: ${nextLocked.title}"
        } else {
            "All 4 Career Stages Unlocked — Placement Ready"
        }
        summaryCard.addView(TextView(ctx).apply {
            text = nextText
            textSize = 12.5f
            setTextColor(secondary)
            setPadding(0, (5 * density).toInt(), 0, (12 * density).toInt())
        })
        summaryCard.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = nextLocked?.unlockXp ?: 6000
            progressTintList = android.content.res.ColorStateList.valueOf(accentBrand)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (7 * density).toInt()
            )
            PageMotionBlueprint.animateProgressFill(this, userXp.coerceAtMost(max))
        })
        binding.stagesContainer.addView(summaryCard)

        val stageHighlights = listOf(
            "Reading  ·  Listening  ·  Writing  ·  AI Convo",
            "Code Arena  ·  Quests  ·  Bug Hunter  ·  Courses",
            "Workspace  ·  Repos  ·  Teams  ·  AI Helper",
            "Mock AI  ·  Resume  ·  Aptitude  ·  Jobs"
        )

        // 2. Architectural Vertical Timeline Roadmap
        LearningStage.entries.forEachIndexed { idx, stage ->
            val unlocked = userXp >= stage.unlockXp
            val accent = stageColors[idx]

            val timelineRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Left Spine Column (Sculpted Node + Connector)
            val spineCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    (34 * density).toInt(),
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = (12 * density).toInt() }
            }
            val nodeCircle = TextView(ctx).apply {
                text = if (unlocked) "${stage.number}" else "L${stage.number}"
                textSize = 12f
                fontFeatureSettings = "tnum"
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (unlocked) 0xFFFFFFFF.toInt() else secondary)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (unlocked) accent else ContextCompat.getColor(ctx, DesignR.color.mobile_color_pill))
                    setStroke((1.5f * density).toInt(), accent)
                }
                layoutParams = LinearLayout.LayoutParams((30 * density).toInt(), (30 * density).toInt()).apply {
                    topMargin = (18 * density).toInt()
                }
            }
            spineCol.addView(nodeCircle)

            if (idx < LearningStage.entries.lastIndex) {
                spineCol.addView(View(ctx).apply {
                    setBackgroundColor(if (unlocked) accent else dividerColor)
                    alpha = if (unlocked) 0.55f else 0.45f
                    layoutParams = LinearLayout.LayoutParams((2f * density).toInt(), 0, 1f).apply {
                        topMargin = (6 * density).toInt()
                        bottomMargin = (6 * density).toInt()
                    }
                })
            }

            // Right Stage Sculpted Card (Zero Pill Spam)
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((18 * density).toInt(), (18 * density).toInt(), (18 * density).toInt(), (16 * density).toInt())
                alpha = if (unlocked) 1f else 0.76f
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    bottomMargin = (16 * density).toInt()
                }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    if (!unlocked) {
                        GlassToast.show(ctx, "Previewing Stage ${stage.number} (Unlocks at ${nf.format(stage.unlockXp)} XP)")
                    }
                    when (stage) {
                        LearningStage.STAGE_1 -> openStage(com.edusync.feature.stage1.hub.Stage1HomeFragment(), "stage1")
                        LearningStage.STAGE_2 -> openStage(com.edusync.feature.stage2.hub.Stage2HomeFragment(), "stage2")
                        LearningStage.STAGE_3 -> openStage(com.edusync.feature.stage3.hub.Stage3HomeFragment(), "stage3")
                        LearningStage.STAGE_4 -> openStage(com.edusync.feature.stage4.hub.Stage4HomeFragment(), "stage4")
                    }
                }
            }
            if (unlocked) {
                PageMotionBlueprint.attachTactileScalePress(card)
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(ctx).apply {
                text = if (unlocked) "STAGE ${stage.number}  •  ACTIVE" else "STAGE ${stage.number}  •  ${nf.format(stage.unlockXp)} XP"
                textSize = 10f
                letterSpacing = 0.08f
                setTextColor(accent)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            textCol.addView(TextView(ctx).apply {
                text = stage.title
                textSize = 17.5f
                letterSpacing = -0.02f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, (4 * density).toInt(), 0, 0)
            })
            textCol.addView(TextView(ctx).apply {
                text = stage.subtitle
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })

            val artRes = when (stage) {
                LearningStage.STAGE_1 -> DesignR.drawable.ic_comm_aiconvo
                LearningStage.STAGE_2 -> DesignR.drawable.ic_code_arena
                LearningStage.STAGE_3 -> DesignR.drawable.img_slider_capstone
                LearningStage.STAGE_4 -> DesignR.drawable.img_slider_ai
            }
            val artRadius = 16f * density
            val artFrame = android.widget.FrameLayout(ctx).apply {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, artRadius)
                    }
                }
                clipToOutline = true
                if (!isLiquidGlass) {
                    setBackgroundColor(
                        if (ThemeManager.isLightNeumorphism(ctx)) 0xFFF2F5FA.toInt() else 0xFF14171F.toInt()
                    )
                    foreground = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = artRadius
                        setColor(0x00000000)
                        setStroke(
                            (1f * density).toInt().coerceAtLeast(1),
                            if (ThemeManager.isLightNeumorphism(ctx)) 0x260B1220 else 0x22FFFFFF
                        )
                    }
                }
                layoutParams = LinearLayout.LayoutParams((58 * density).toInt(), (58 * density).toInt()).apply {
                    marginStart = (12 * density).toInt()
                }
            }
            val artView = ImageView(ctx).apply {
                LowRamBitmapDecoder.loadInto(this, artRes, reqWidthDp = 64, reqHeightDp = 64, opaque = true)
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (isLiquidGlass && (stage == LearningStage.STAGE_2 || stage == LearningStage.STAGE_4)) {
                    LowRamRenderGuard.applySafeScreenBlend(this, screenPaint)
                } else {
                    setLayerType(View.LAYER_TYPE_NONE, null)
                }
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            artFrame.addView(artView)

            topRow.addView(textCol)
            topRow.addView(artFrame)
            card.addView(topRow)

            // Editorial dot-separated module line (eliminates 12-pill spam)
            card.addView(TextView(ctx).apply {
                text = stageHighlights[idx]
                textSize = 11.5f
                setTextColor(secondary)
                setPadding(0, (12 * density).toInt(), 0, 0)
            })

            // Crisp hairline rule above footer
            card.addView(View(ctx).apply {
                setBackgroundColor(dividerColor)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (1 * density).toInt().coerceAtLeast(1)
                ).apply {
                    topMargin = (12 * density).toInt()
                    bottomMargin = (11 * density).toInt()
                }
            })

            // Footer: XP Progress or Primary Enter CTA
            val footerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            if (!unlocked) {
                footerRow.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
                    max = stage.unlockXp
                    progressTintList = android.content.res.ColorStateList.valueOf(accent)
                    layoutParams = LinearLayout.LayoutParams(0, (6 * density).toInt(), 1f).apply {
                        marginEnd = (10 * density).toInt()
                    }
                    PageMotionBlueprint.animateProgressFill(this, userXp.coerceAtMost(stage.unlockXp))
                })
                footerRow.addView(TextView(ctx).apply {
                    text = "${nf.format(userXp)} / ${nf.format(stage.unlockXp)} XP"
                    textSize = 11f
                    fontFeatureSettings = "tnum"
                    setTextColor(secondary)
                })
            } else {
                footerRow.addView(TextView(ctx).apply {
                    text = "Ready to practice"
                    textSize = 11.5f
                    setTextColor(secondary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                footerRow.addView(TextView(ctx).apply {
                    text = "Enter Stage  ›"
                    textSize = 11.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(onInverse)
                    setBackgroundResource(DesignR.drawable.bg_primary_pill)
                    setPadding((14 * density).toInt(), (6 * density).toInt(), (14 * density).toInt(), (6 * density).toInt())
                })
            }
            card.addView(footerRow)

            timelineRow.addView(spineCol)
            timelineRow.addView(card)
            binding.stagesContainer.addView(timelineRow)
        }

        // Apply Ceramic Light / Obsidian Dark Neumorphism 2.0 + Tactile Springs + Glass Rims to dynamic cards!
        binding.stagesContainer.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.stagesContainer)
                GlassRimHelper.applyToTree(binding.stagesContainer)
            }
        }
    }

    private fun openStage(fragment: Fragment, tag: String) {
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, fragment)
            .addToBackStack(tag)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
