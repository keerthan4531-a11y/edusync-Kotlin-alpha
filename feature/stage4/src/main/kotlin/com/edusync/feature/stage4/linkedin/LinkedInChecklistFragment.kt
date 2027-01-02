package com.edusync.feature.stage4.linkedin

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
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
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LinkedInChecklistItem
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.FragmentLinkedinChecklistBinding
import com.edusync.feature.stage4.portfolio.PortfolioFragment
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Dedicated polished Stage 4 "LinkedIn" checklist screen.
 *
 * - Replaces legacy shared `fragment_stage4_list.xml` (removing duplicate `LinkedIn Optimization`
 *   heading, yellow `STAGE 4 • PLACEMENT HUB`, copy-pasted `Curated opportunities & verified insights`,
 *   and yellow `Live Feed` pill).
 * - Top bar shows `< | LinkedIn | {done} / {total}` (real dynamic count, neutral slate pill).
 * - Compact `PROFILE COMPLETENESS` summary card with smooth animated 6dp `#38BDF8` bar (`#22C55E` at 100%).
 * - Aligned checklist cards (`>= 64dp`, dedicated `26dp` circular vector check/ring, zero raw `○` chars,
 *   zero trailing periods, subtle completed tint, `Portfolio ›` shortcut on `li4`).
 * - Safe `Open LinkedIn` action + `168dp` bottom nav clearance.
 */
class LinkedInChecklistFragment : Fragment() {

    private var _binding: FragmentLinkedinChecklistBinding? = null
    private val binding get() = _binding!!

    private var progressAnimator: ValueAnimator? = null
    private var lastBarTargetW: Int = -1
    private var savedScrollY: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLinkedinChecklistBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackLinkedIn,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollLinkedInChecklist) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, minBottomPx + navBottom)
            insets
        }

        binding.btnOpenLinkedIn.setOnClickListener {
            Haptics.nav(it, dragging = false)
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LINKEDIN_URL)))
            }.onFailure {
                GlassToast.show(requireContext(), "No browser available to open LinkedIn")
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage4Repository.linkedInItems.collect { items ->
                    if (_binding == null) return@collect
                    renderChecklist(items)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollLinkedInChecklist?.post { _binding?.scrollLinkedInChecklist?.scrollTo(0, restoreY) }
        }
    }

    private fun renderChecklist(items: List<LinkedInChecklistItem>) {
        val b = _binding ?: return
        val total = items.size
        val done = items.count { it.checked }
        val pct = if (total == 0) 0 else ((done * 100f) / total).roundToInt()
        val isComplete = total > 0 && done == total

        // Top-bar real dynamic pill
        b.tvLinkedInCountPill.text = "$done / $total"
        b.tvLinkedInCountPill.visibility = if (total > 0) View.VISIBLE else View.GONE

        // Progress card
        b.tvLinkedInPct.text = "$pct%"
        b.tvLinkedInPct.setTextColor(
            Color.parseColor(if (isComplete) "#22C55E" else "#FFFFFF")
        )
        b.tvLinkedInProgressHelper.text = if (isComplete) {
            "All steps completed — your profile is recruiter-ready"
        } else {
            "$done of $total steps completed"
        }
        animateProgressBar(if (total == 0) 0f else done.toFloat() / total.toFloat(), isComplete)

        // Checklist rows
        val container = b.linkedInChecklistContainer
        container.removeAllViews()

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val minRowH = (64 * density).toInt()
        val circleSize = (26 * density).toInt()
        val gap10 = (10 * density).toInt()
        val gap14 = (14 * density).toInt()
        val hPad = (16 * density).toInt()
        val vPad = (14 * density).toInt()

        items.forEachIndexed { idx, item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = minRowH
                setBackgroundResource(
                    if (item.checked) R.drawable.bg_s4_check_card_done
                    else R.drawable.bg_s4_check_card
                )
                setPadding(hPad, vPad, hPad, vPad)
                isClickable = true
                isFocusable = true
                foreground = ResourcesCompat.getDrawable(resources, DesignR.drawable.glass_press, ctx.theme)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < items.lastIndex) bottomMargin = gap10
                }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    Stage4Repository.toggleLinkedInItem(item.id)
                }
            }

            // Dedicated 26dp circular vector toggle badge
            val indicator = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(circleSize, circleSize).apply {
                    marginEnd = gap14
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (item.checked) {
                        setColor(Color.parseColor("#22C55E"))
                    } else {
                        setColor(Color.TRANSPARENT)
                        setStroke((1.5f * density).roundToInt(), Color.parseColor("#9994A3B8"))
                    }
                }
            }
            if (item.checked) {
                indicator.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_s4_check)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "Completed"
                    val iconSz = (14 * density).toInt()
                    layoutParams = FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER)
                })
            }

            // Title + concise 1-line actionable tip
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(ctx).apply {
                text = cleanText(item.title)
                textSize = 15f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor(if (item.checked) "#CBD5E1" else "#FFFFFF"))
            })
            val tipClean = cleanText(item.tip)
            if (tipClean.isNotEmpty()) {
                textCol.addView(TextView(ctx).apply {
                    text = tipClean
                    textSize = 12.5f
                    maxLines = 2
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    setPadding(0, (3 * density).toInt(), 0, 0)
                })
            }

            card.addView(indicator)
            card.addView(textCol)

            // Real shortcut link on "Featured Projects & GitHub" without blocking checkbox toggle
            if (item.id == ITEM_FEATURED_PROJECTS) {
                card.addView(TextView(ctx).apply {
                    text = "Portfolio  ›"
                    textSize = 12f
                    maxLines = 1
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#38BDF8"))
                    setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                    setPadding((10 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (10 * density).toInt() }
                    setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        savedScrollY = _binding?.scrollLinkedInChecklist?.scrollY ?: savedScrollY
                        val containerId = (requireView().parent as ViewGroup).id
                        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                            .replace(containerId, PortfolioFragment())
                            .addToBackStack(PortfolioFragment::class.java.simpleName)
                            .commit()
                    }
                })
            }

            container.addView(card)
        }
    }

    private fun animateProgressBar(fraction: Float, isComplete: Boolean) {
        val b = _binding ?: return
        val density = resources.displayMetrics.density
        b.linkedInProgressFill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(Color.parseColor(if (isComplete) "#22C55E" else "#38BDF8"))
        }
        b.linkedInProgressTrack.post {
            val fill = _binding?.linkedInProgressFill ?: return@post
            val trackW = _binding?.linkedInProgressTrack?.width ?: return@post
            val targetW = (trackW * fraction.coerceIn(0f, 1f)).roundToInt()
            if (lastBarTargetW == targetW) return@post
            val startW = if (lastBarTargetW < 0) targetW else fill.layoutParams.width.coerceAtLeast(0)
            lastBarTargetW = targetW
            progressAnimator?.cancel()
            if (startW == targetW) {
                val lp = fill.layoutParams
                lp.width = targetW
                fill.layoutParams = lp
            } else {
                progressAnimator = ValueAnimator.ofInt(startW, targetW).apply {
                    duration = 260L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { va ->
                        val f = _binding?.linkedInProgressFill ?: return@addUpdateListener
                        val lp = f.layoutParams
                        lp.width = va.animatedValue as Int
                        f.layoutParams = lp
                    }
                    start()
                }
            }
        }
    }

    private fun cleanText(raw: String): String =
        raw.replace("○", "")
            .replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace("…", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollLinkedInChecklist?.scrollY ?: savedScrollY
        progressAnimator?.cancel()
        progressAnimator = null
        lastBarTargetW = -1
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ITEM_FEATURED_PROJECTS = "li4"
        private const val LINKEDIN_URL = "https://www.linkedin.com"
    }
}
