package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.edusync.core.designsystem.R

/**
 * Reusable iOS 26 Collapsing Large Title + Floating Back Pill Header component.
 * Drop into any screen layout to render an authentic 30–32sp editorial Large Title
 * with optional floating ceramic/glass back button and right action pill.
 */
class IosCollapsingHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val density = resources.displayMetrics.density

    private val topControlRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        visibility = View.GONE
    }

    private val backPill = TextView(context).apply {
        text = "‹  Back"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface))
        typeface = ResourcesCompat.getFont(context, R.font.edusync_display)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_glass_pill)
        setPadding((14 * density).toInt(), 0, (16 * density).toInt(), 0)
        isClickable = true
        isFocusable = true
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, (36 * density).toInt())
    }

    private val spacer = View(context).apply {
        layoutParams = LayoutParams(0, 1, 1f)
    }

    private val actionPill = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface))
        typeface = ResourcesCompat.getFont(context, R.font.edusync_display)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_primary_pill)
        setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
        isClickable = true
        isFocusable = true
        visibility = View.GONE
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, (36 * density).toInt())
    }

    private val titleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        letterSpacing = -0.032f
        setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface))
        typeface = ResourcesCompat.getFont(context, R.font.edusync_display)
        setTypeface(typeface, Typeface.BOLD)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    private val subtitleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary))
        typeface = ResourcesCompat.getFont(context, R.font.edusync_body)
        visibility = View.GONE
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = (4 * density).toInt()
        }
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        topControlRow.addView(backPill)
        topControlRow.addView(spacer)
        topControlRow.addView(actionPill)
        addView(topControlRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (14 * density).toInt()
        })
        addView(titleView)
        addView(subtitleView)
    }

    fun configure(
        title: String,
        subtitle: String? = null,
        onBack: (() -> Unit)? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        titleView.text = title
        if (!subtitle.isNullOrBlank()) {
            subtitleView.text = subtitle
            subtitleView.visibility = View.VISIBLE
        } else {
            subtitleView.visibility = View.GONE
        }

        val showBack = onBack != null
        val showAction = !actionLabel.isNullOrBlank() && onAction != null
        topControlRow.visibility = if (showBack || showAction) View.VISIBLE else View.GONE

        backPill.visibility = if (showBack) View.VISIBLE else View.GONE
        backPill.setOnClickListener { onBack?.invoke() }

        actionPill.visibility = if (showAction) View.VISIBLE else View.GONE
        actionPill.text = actionLabel.orEmpty()
        actionPill.setOnClickListener { onAction?.invoke() }
    }

    /**
     * Smoothly scales & fades the inline Large Title as the user scrolls,
     * handing off seamlessly to the compact floating glass top header.
     */
    fun applyCollapseFraction(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        titleView.alpha = 1f - (f * 0.72f)
        val scale = 1f - (f * 0.08f)
        titleView.pivotX = 0f
        titleView.pivotY = titleView.height * 0.5f
        titleView.scaleX = scale
        titleView.scaleY = scale
        subtitleView.alpha = (1f - (f * 1.15f)).coerceIn(0f, 1f)
    }
}
