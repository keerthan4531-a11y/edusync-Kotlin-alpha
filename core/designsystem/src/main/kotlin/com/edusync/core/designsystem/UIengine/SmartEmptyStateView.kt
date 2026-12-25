package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.Motion

/**
 * Reusable pure Kotlin + XML View Smart Empty State Card.
 *
 * Automatically inherits Liquid Glass, Obsidian Dark Neumorphism 2.0, or Ceramic Light
 * Neumorphism 2.0 via [bg_glass_card] + ThemeManager, with a subtle GPU RenderThread fade-in
 * when toggled to VISIBLE. Zero external dependencies, safe for 2GB RAM devices.
 */
class SmartEmptyStateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val tvBadge: TextView
    private val tvTitle: TextView
    private val tvSubtitle: TextView
    private val btnAction: TextView

    init {
        val d = resources.displayMetrics.density
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false
        setBackgroundResource(R.drawable.bg_glass_card)
        val padH = (24 * d).toInt()
        val padV = (28 * d).toInt()
        setPadding(padH, padV, padH, padV)

        val displayFont = ResourcesCompat.getFont(context, R.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(context, R.font.edusync_body)

        tvBadge = TextView(context).apply {
            text = "ALL CAUGHT UP"
            textSize = 10.5f
            letterSpacing = 0.09f
            typeface = displayFont
            setTextColor(ContextCompat.getColor(context, R.color.edusync_accent))
            setBackgroundResource(R.drawable.bg_accent_soft_pill)
            gravity = Gravity.CENTER
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
        }
        addView(tvBadge)

        tvTitle = TextView(context).apply {
            text = "Nothing here yet"
            textSize = 17.5f
            letterSpacing = -0.02f
            typeface = displayFont
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface))
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (14 * d).toInt()
            }
        }
        addView(tvTitle)

        tvSubtitle = TextView(context).apply {
            text = "Pull down to check for new updates."
            textSize = 13f
            typeface = bodyFont
            setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary))
            gravity = Gravity.CENTER
            setLineSpacing(3f * d, 1f)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * d).toInt()
            }
        }
        addView(tvSubtitle)

        btnAction = TextView(context).apply {
            text = "Refresh"
            textSize = 13f
            typeface = displayFont
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface))
            setBackgroundResource(R.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding((20 * d).toInt(), (9 * d).toInt(), (20 * d).toInt(), (9 * d).toInt())
            visibility = GONE
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * d).toInt()
            }
        }
        addView(btnAction)
    }

    fun configure(
        badge: String,
        title: String,
        subtitle: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        val d = resources.displayMetrics.density
        if (badge.isBlank()) {
            tvBadge.visibility = GONE
            (tvTitle.layoutParams as? LayoutParams)?.topMargin = 0
        } else {
            tvBadge.text = badge.uppercase()
            tvBadge.visibility = VISIBLE
            (tvTitle.layoutParams as? LayoutParams)?.topMargin = (14 * d).toInt()
        }
        tvTitle.text = title
        tvSubtitle.text = subtitle
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            btnAction.text = actionLabel
            btnAction.visibility = VISIBLE
            btnAction.setOnClickListener {
                Haptics.nav(it, dragging = false)
                onAction()
            }
        } else {
            btnAction.visibility = GONE
            btnAction.setOnClickListener(null)
        }
    }

    fun setEmptyVisible(empty: Boolean) {
        if (empty && visibility != VISIBLE) {
            visibility = VISIBLE
            val caps = AdaptiveUiEngine.capabilities(context)
            val d = resources.displayMetrics.density
            alpha = 0f
            translationY = 10f * d
            animate().cancel()
            animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration((220L * caps.animationDurationScale).toLong().coerceAtLeast(110L))
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
        } else if (!empty && visibility == VISIBLE) {
            animate().cancel()
            visibility = GONE
        }
    }
}
