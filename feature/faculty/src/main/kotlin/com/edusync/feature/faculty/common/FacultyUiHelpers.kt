package com.edusync.feature.faculty.common

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics

object FacultyUiHelpers {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun createGlassCard(context: Context, bottomMarginDp: Int = 14): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, bottomMarginDp)
            }
            applyLuxuryMaterial(this)
        }
    }

    fun createPill(
        context: Context,
        text: String,
        selected: Boolean = false,
        endMarginDp: Int = 8,
        onClick: (() -> Unit)? = null
    ): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = 12.5f
            letterSpacing = -0.01f
            typeface = ResourcesCompat.getFont(context, DesignR.font.edusync_display) ?: typeface
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(context, 15), dp(context, 9), dp(context, 15), dp(context, 9))
            setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
            foreground = ContextCompat.getDrawable(context, DesignR.drawable.glass_press)
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (selected) DesignR.color.mobile_color_on_inverse_surface else DesignR.color.mobile_color_on_surface
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(context, endMarginDp)
            }
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    onClick()
                }
            }
            applyLuxuryMaterial(this)
        }
    }

    fun titleText(context: Context, text: String, sizeSp: Float = 15.5f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            letterSpacing = -0.015f
            typeface = ResourcesCompat.getFont(context, DesignR.font.edusync_display) ?: typeface
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
        }

    fun subtitleText(context: Context, text: String, topMarginDp: Int = 3): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12.5f
            setLineSpacing(0f, 1.2f)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(context, topMarginDp)
            }
        }

    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, DesignR.color.mobile_color_divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 1)
        )
    }

    fun applyLuxuryMaterial(view: View) {
        ThemeManager.applyAppearanceToTree(view)
        GlassRimHelper.applyToTree(view)
    }

    fun navigateTo(from: Fragment, target: Fragment) {
        val containerId = (from.view?.parent as? ViewGroup)?.id ?: return
        UiMotionKit.applyFluidTransition(from.parentFragmentManager.beginTransaction())
            .replace(containerId, target)
            .addToBackStack(null)
            .commit()
    }
}
