package com.edusync.feature.faculty.common

import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR

object FacultyUiHelpers {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun createGlassCard(context: Context, bottomMarginDp: Int = 12): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, bottomMarginDp)
            }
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
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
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
                setOnClickListener { onClick() }
            }
        }
    }

    fun titleText(context: Context, text: String, sizeSp: Float = 15f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
        }

    fun subtitleText(context: Context, text: String, topMarginDp: Int = 4): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(context, topMarginDp)
            }
        }

    fun navigateTo(from: Fragment, target: Fragment) {
        val containerId = (from.view?.parent as? ViewGroup)?.id ?: return
        from.parentFragmentManager.beginTransaction()
            .replace(containerId, target)
            .addToBackStack(null)
            .commit()
    }
}
