package com.edusync.feature.hod.common

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.HodApprovalItem

object HodUiHelpers {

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

    fun sectionTitle(context: Context, text: String, topMarginDp: Int = 18): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, topMarginDp) }
        }

    /** Small colored status chip used inside cards. */
    fun statusChip(context: Context, text: String, colorRes: Int, endMarginDp: Int = 8): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 10f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setTextColor(ContextCompat.getColor(context, colorRes))
            setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(context, endMarginDp) }
        }

    /** Neumorphic row with a tinted vector icon, two text lines and a CTA pill. */
    fun iconRow(
        context: Context,
        iconRes: Int,
        tintRes: Int,
        title: String,
        subtitle: String,
        cta: String,
        onClick: () -> Unit,
        topMarginDp: Int = 0,
        bottomMarginDp: Int = 8
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        setBackgroundResource(DesignR.drawable.bg_neu_inset)
        setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(context, topMarginDp)
            bottomMargin = dp(context, bottomMarginDp)
        }
        setOnClickListener { onClick() }

        addView(ImageView(context).apply {
            setImageResource(iconRes)
            setColorFilter(ContextCompat.getColor(context, tintRes))
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            val size = dp(context, 40)
            val pad = dp(context, 8)
            setPadding(pad, pad, pad, pad)
            contentDescription = title
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dp(context, 12)
            }
        })

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(titleText(context, title))
            addView(subtitleText(context, subtitle))
        })

        addView(TextView(context).apply {
            text = cta
            textSize = 11.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
        })
    }

    /** Label + value + horizontal progress bar, used for the department pulse section. */
    fun progressRow(
        context: Context,
        label: String,
        valueText: String,
        percent: Int,
        colorRes: Int,
        topMarginDp: Int = 0
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, topMarginDp) }

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(TextView(context).apply {
                text = label
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = valueText
                textSize = 11.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, colorRes))
            })
        })

        addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = percent.coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(ContextCompat.getColor(context, colorRes))
            progressBackgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, DesignR.color.mobile_color_track)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 4) }
        })
    }

    /** Pending approval preview with inline decisions, used on the HOD home screen. */
    fun attentionCard(
        context: Context,
        item: HodApprovalItem,
        onApprove: () -> Unit,
        onReject: () -> Unit
    ): LinearLayout {
        val priorityColor = when (item.priority) {
            ApprovalPriority.URGENT -> DesignR.color.status_urgent
            ApprovalPriority.HIGH -> DesignR.color.status_high
            ApprovalPriority.MEDIUM -> DesignR.color.status_medium
            ApprovalPriority.LOW -> DesignR.color.status_low
        }

        return createGlassCard(context, bottomMarginDp = 8).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(statusChip(context, item.priority.name, priorityColor, endMarginDp = 8))
                addView(statusChip(
                    context,
                    "DUE ${item.due}",
                    DesignR.color.mobile_color_on_surface_secondary
                ))
            })
            addView(titleText(context, item.title, 14f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 8) }
            })
            addView(subtitleText(context, "${item.type}  •  ${item.requester}", 3))

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 10) }

                addView(createPill(context, "Approve", selected = true) { onApprove() })
                addView(createPill(context, "Reject", selected = false) { onReject() })
            })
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
