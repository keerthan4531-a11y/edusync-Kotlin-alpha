package com.edusync.feature.hod.common

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.HodApprovalItem

object HodUiHelpers {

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

    fun sectionTitle(context: Context, text: String, topMarginDp: Int = 20): TextView =
        TextView(context).apply {
            this.text = text.uppercase()
            textSize = 10.5f
            letterSpacing = 0.10f
            typeface = ResourcesCompat.getFont(context, DesignR.font.edusync_display) ?: typeface
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(context, topMarginDp)
                marginStart = dp(context, 4)
            }
        }

    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, DesignR.color.mobile_color_divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 1)
        )
    }

    /** Clean editorial status label (zero bulky double-pill clutter). */
    fun statusChip(context: Context, text: String, colorRes: Int, endMarginDp: Int = 10): TextView =
        TextView(context).apply {
            this.text = text.uppercase()
            textSize = 10f
            letterSpacing = 0.08f
            typeface = ResourcesCompat.getFont(context, DesignR.font.edusync_display) ?: typeface
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, colorRes))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(context, endMarginDp) }
        }

    /** Clean architectural executive row — zero nested box-in-box clutter. */
    fun iconRow(
        context: Context,
        iconRes: Int,
        tintRes: Int,
        title: String,
        subtitle: String,
        cta: String,
        onClick: () -> Unit,
        topMarginDp: Int = 0,
        bottomMarginDp: Int = 0
    ): LinearLayout = LinearLayout(context).apply {
        val displayFont = ResourcesCompat.getFont(context, DesignR.font.edusync_display)
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        foreground = ContextCompat.getDrawable(context, DesignR.drawable.glass_press)
        setPadding(0, dp(context, 15), 0, dp(context, 15))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(context, topMarginDp)
            bottomMargin = dp(context, bottomMarginDp)
        }
        setOnClickListener {
            Haptics.nav(it, dragging = false)
            onClick()
        }

        addView(ImageView(context).apply {
            setImageResource(iconRes)
            setColorFilter(ContextCompat.getColor(context, tintRes))
            val size = dp(context, 24)
            contentDescription = title
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dp(context, 14)
            }
        })

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(titleText(context, title, 15f))
            addView(subtitleText(context, subtitle, 2))
        })

        addView(TextView(context).apply {
            text = if (cta.endsWith("›")) cta else "$cta  ›"
            textSize = 13f
            typeface = displayFont ?: typeface
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, DesignR.color.edusync_accent))
            setPadding(dp(context, 8), 0, 0, 0)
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
        val displayFont = ResourcesCompat.getFont(context, DesignR.font.edusync_display)
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(context, topMarginDp) }

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = label
                textSize = 13f
                typeface = displayFont ?: typeface
                setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = valueText
                textSize = 12f
                fontFeatureSettings = "tnum"
                typeface = displayFont ?: typeface
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, colorRes))
            })
        })

        addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(context, DesignR.drawable.bg_progress_capsule)?.mutate()
            max = 100
            progress = percent.coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(ContextCompat.getColor(context, colorRes))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 8)
            ).apply { topMargin = dp(context, 7) }
        })
    }

    /** Executive approval card with dot-accented priority overline & tactile approve/reject capsules. */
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

        return createGlassCard(context, bottomMarginDp = 12).apply {
            val displayFont = ResourcesCompat.getFont(context, DesignR.font.edusync_display)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = "●  ${item.priority.name}"
                    textSize = 10f
                    letterSpacing = 0.09f
                    typeface = displayFont ?: typeface
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, priorityColor))
                })
                addView(TextView(context).apply {
                    text = "  ·  DUE ${item.due.uppercase()}"
                    textSize = 10f
                    letterSpacing = 0.08f
                    typeface = displayFont ?: typeface
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface_secondary))
                })
            })
            addView(titleText(context, item.title, 15.5f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 7) }
            })
            addView(subtitleText(context, "${item.type}  ·  ${item.requester}", 3))

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 14) }

                addView(createPill(context, "Approve", selected = true, endMarginDp = 10) {
                    onApprove()
                })
                addView(createPill(context, "Decline", selected = false) {
                    onReject()
                })
            })
        }
    }

    fun applyLuxuryMaterial(view: View) {
        ThemeManager.applyAppearanceToTree(view)
        GlassRimHelper.applyToTree(view)
    }

    fun navigateTo(from: Fragment, target: Fragment) {
        val containerId = (from.view?.parent as? ViewGroup)?.id ?: return
        from.parentFragmentManager.beginTransaction()
            .replace(containerId, target)
            .addToBackStack(null)
            .commit()
    }
}
