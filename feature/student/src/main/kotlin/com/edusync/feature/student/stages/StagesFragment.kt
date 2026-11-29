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
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.LearningStage
import com.edusync.feature.student.databinding.FragmentStagesBinding
import kotlinx.coroutines.launch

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

        binding.btnOpenLearningPath.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, LearningPathFragment())
                .addToBackStack("learning_path")
                .commit()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            SessionRepository.session.collect { session ->
                renderStages(session?.xp ?: 0)
            }
        }
    }

    private fun renderStages(userXp: Int) {
        val ctx = requireContext()
        binding.stagesContainer.removeAllViews()
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val density = resources.displayMetrics.density
        val isDark = ThemeManager.isDarkMode(ctx)
        val screenPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }

        val stageColors = listOf(
            ContextCompat.getColor(ctx, DesignR.color.stage_1_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_2_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_3_color),
            ContextCompat.getColor(ctx, DesignR.color.stage_4_color)
        )

        // 1. Top Journey Progress Summary Card
        val nextLocked = LearningStage.entries.firstOrNull { userXp < it.unlockXp }
        val unlockedCount = LearningStage.entries.count { userXp >= it.unlockXp }
        val summaryCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (16 * density).toInt() }
        }
        val sumTop = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumTop.addView(TextView(ctx).apply {
            text = "Journey Progress  •  $unlockedCount/4 Unlocked"
            textSize = 13.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        sumTop.addView(TextView(ctx).apply {
            text = "$userXp XP"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
        })
        summaryCard.addView(sumTop)

        val nextText = if (nextLocked != null) {
            val remaining = (nextLocked.unlockXp - userXp).coerceAtLeast(0)
            "$remaining XP more to unlock Stage ${nextLocked.number}: ${nextLocked.title}"
        } else {
            "All 4 Career Stages Unlocked!"
        }
        summaryCard.addView(TextView(ctx).apply {
            text = nextText
            textSize = 11.5f
            setTextColor(secondary)
            setPadding(0, (6 * density).toInt(), 0, (8 * density).toInt())
        })
        summaryCard.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = nextLocked?.unlockXp ?: 6000
            progress = userXp.coerceAtMost(max)
            progressTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (8 * density).toInt()
            )
        })
        binding.stagesContainer.addView(summaryCard)

        val stageChips = listOf(
            listOf("Reading", "Listening", "Writing", "AI Convo"),
            listOf("Arena", "Quests", "Bug Hunter", "Courses"),
            listOf("Workspace", "Repos", "Teams", "AI Helper"),
            listOf("Mock AI", "Resume", "Aptitude", "Jobs")
        )

        // 2. Vertical Timeline Roadmap Rows
        LearningStage.entries.forEachIndexed { idx, stage ->
            val unlocked = userXp >= stage.unlockXp
            val accent = stageColors[idx]

            val timelineRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Left Spine Column (Node Circle + Connector Line)
            val spineCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    (36 * density).toInt(),
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = (10 * density).toInt() }
            }
            val nodeCircle = TextView(ctx).apply {
                text = if (unlocked) "${stage.number}" else "L${stage.number}"
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (unlocked) 0xFFFFFFFF.toInt() else secondary)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (unlocked) accent else ContextCompat.getColor(ctx, DesignR.color.mobile_color_pill))
                    setStroke((1.5f * density).toInt(), accent)
                }
                layoutParams = LinearLayout.LayoutParams((32 * density).toInt(), (32 * density).toInt()).apply {
                    topMargin = (14 * density).toInt()
                }
            }
            spineCol.addView(nodeCircle)

            if (idx < LearningStage.entries.lastIndex) {
                spineCol.addView(View(ctx).apply {
                    setBackgroundColor(if (unlocked) accent else ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider))
                    alpha = if (unlocked) 0.65f else 0.4f
                    layoutParams = LinearLayout.LayoutParams((2.5f * density).toInt(), 0, 1f).apply {
                        topMargin = (4 * density).toInt()
                        bottomMargin = (4 * density).toInt()
                    }
                })
            }

            // Right Stage Glass Card
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                alpha = if (unlocked) 1f else 0.72f
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    bottomMargin = (14 * density).toInt()
                }
                setOnClickListener {
                    when (stage) {
                        LearningStage.STAGE_1 -> openStage(com.edusync.feature.stage1.hub.Stage1HomeFragment(), "stage1")
                        LearningStage.STAGE_2 -> openStage(com.edusync.feature.stage2.hub.Stage2HomeFragment(), "stage2")
                        LearningStage.STAGE_3 -> openStage(com.edusync.feature.stage3.hub.Stage3HomeFragment(), "stage3")
                        LearningStage.STAGE_4 -> openStage(com.edusync.feature.stage4.hub.Stage4HomeFragment(), "stage4")
                    }
                }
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
                text = if (unlocked) "STAGE ${stage.number} • ACTIVE" else "STAGE ${stage.number} • ${stage.unlockXp} XP"
                textSize = 10.5f
                setTextColor(accent)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            textCol.addView(TextView(ctx).apply {
                text = stage.title
                textSize = 16f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            textCol.addView(TextView(ctx).apply {
                text = stage.subtitle
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })

            val artRes = when (stage) {
                LearningStage.STAGE_1 -> DesignR.drawable.ic_comm_aiconvo
                LearningStage.STAGE_2 -> DesignR.drawable.ic_code_arena
                LearningStage.STAGE_3 -> DesignR.drawable.img_slider_capstone
                LearningStage.STAGE_4 -> DesignR.drawable.img_slider_ai
            }
            val artView = ImageView(ctx).apply {
                setImageResource(artRes)
                scaleType = ImageView.ScaleType.CENTER_CROP
                val r = 14f * density
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, r)
                    }
                }
                clipToOutline = true
                if (isDark && (stage == LearningStage.STAGE_2 || stage == LearningStage.STAGE_4)) {
                    setLayerType(View.LAYER_TYPE_HARDWARE, screenPaint)
                }
                layoutParams = LinearLayout.LayoutParams((54 * density).toInt(), (54 * density).toInt()).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            topRow.addView(textCol)
            topRow.addView(artView)
            card.addView(topRow)

            // Feature Micro-Chips Row
            val chipsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * density).toInt() }
            }
            stageChips[idx].take(3).forEach { chipLabel ->
                chipsRow.addView(TextView(ctx).apply {
                    text = chipLabel
                    textSize = 10.5f
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    setPadding((9 * density).toInt(), (4 * density).toInt(), (9 * density).toInt(), (4 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * density).toInt() }
                })
            }
            card.addView(chipsRow)

            // Footer: XP Progress or Enter Pill
            val footerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * density).toInt() }
            }
            if (!unlocked) {
                footerRow.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    progressDrawable = ContextCompat.getDrawable(ctx, DesignR.drawable.bg_progress_capsule)?.mutate()
                    max = stage.unlockXp
                    progress = userXp.coerceAtMost(stage.unlockXp)
                    progressTintList = android.content.res.ColorStateList.valueOf(accent)
                    layoutParams = LinearLayout.LayoutParams(0, (7 * density).toInt(), 1f).apply {
                        marginEnd = (10 * density).toInt()
                    }
                })
                footerRow.addView(TextView(ctx).apply {
                    text = "$userXp / ${stage.unlockXp} XP"
                    textSize = 10.5f
                    setTextColor(secondary)
                })
            } else {
                footerRow.addView(TextView(ctx).apply {
                    text = "Ready to practice"
                    textSize = 11f
                    setTextColor(secondary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                footerRow.addView(TextView(ctx).apply {
                    text = "Enter Stage  ›"
                    textSize = 11f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(onInverse)
                    setBackgroundResource(DesignR.drawable.bg_primary_pill)
                    setPadding((12 * density).toInt(), (5 * density).toInt(), (12 * density).toInt(), (5 * density).toInt())
                })
            }
            card.addView(footerRow)

            timelineRow.addView(spineCol)
            timelineRow.addView(card)
            binding.stagesContainer.addView(timelineRow)
        }

        binding.stagesContainer.post {
            if (_binding != null) GlassRimHelper.applyToTree(binding.stagesContainer)
        }
    }

    private fun openStage(fragment: Fragment, tag: String) {
        parentFragmentManager.beginTransaction()
            .replace((requireView().parent as ViewGroup).id, fragment)
            .addToBackStack(tag)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
