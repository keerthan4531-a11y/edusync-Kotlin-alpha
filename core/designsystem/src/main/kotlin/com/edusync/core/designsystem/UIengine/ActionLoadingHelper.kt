package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics

/**
 * Reusable zero-dependency action button with built-in inline loading spinner,
 * press dimming, and double-tap protection across all Student & Faculty actions.
 */
object ActionLoadingHelper {

    class LoadingActionHandle(
        val container: LinearLayout,
        private val spinner: ProgressBar,
        private val label: TextView,
        private val idleText: String
    ) {
        val isLoading: Boolean get() = spinner.visibility == View.VISIBLE

        fun setLoading(loading: Boolean, loadingText: String = "Working...") {
            container.isEnabled = !loading
            container.isClickable = !loading
            spinner.visibility = if (loading) View.VISIBLE else View.GONE
            label.text = if (loading) loadingText else idleText
            container.animate().cancel()
            container.animate()
                .alpha(if (loading) 0.78f else 1f)
                .scaleX(if (loading) 0.985f else 1f)
                .scaleY(if (loading) 0.985f else 1f)
                .setDuration(120L)
                .start()
        }

        fun setLabel(text: String) {
            if (!isLoading) label.text = text
        }
    }

    fun createActionPill(
        ctx: Context,
        text: String,
        primary: Boolean = true,
        accentSoft: Boolean = false,
        fillWidth: Boolean = true,
        onClick: (LoadingActionHandle) -> Unit
    ): LoadingActionHandle {
        val d = ctx.resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val textColor = when {
            primary -> ContextCompat.getColor(ctx, R.color.mobile_color_on_inverse_surface)
            accentSoft -> ContextCompat.getColor(ctx, R.color.edusync_accent)
            else -> ContextCompat.getColor(ctx, R.color.mobile_color_on_surface)
        }
        val bgRes = when {
            primary -> R.drawable.bg_primary_pill
            accentSoft -> R.drawable.bg_accent_soft_pill
            else -> R.drawable.bg_glass_pill
        }

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundResource(bgRes)
            foreground = ContextCompat.getDrawable(ctx, R.drawable.glass_press)
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(11), dp(16), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                if (fillWidth) LinearLayout.LayoutParams.MATCH_PARENT else LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val spinner = ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            indeterminateTintList = ColorStateList.valueOf(textColor)
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) }
        }
        val label = TextView(ctx).apply {
            this.text = text
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            maxLines = 1
        }
        container.addView(spinner)
        container.addView(label)

        val handle = LoadingActionHandle(container, spinner, label, text)
        container.setOnClickListener {
            if (handle.isLoading || !container.isEnabled) return@setOnClickListener
            Haptics.confirm(it)
            onClick(handle)
        }
        return handle
    }
}
