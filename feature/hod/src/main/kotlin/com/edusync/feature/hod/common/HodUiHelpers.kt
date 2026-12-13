package com.edusync.feature.hod.common

import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PullToRefreshLayout
import com.edusync.core.designsystem.UIengine.SmartEmptyStateView
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.HodApprovalItem
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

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

    /**
     * Reveals [btnSearch] beside the header action button and toggles an inline [etSearch] bar
     * on tap so screens stay clean without a permanently visible search box.
     */
    fun bindHeaderSearch(
        btnSearch: ImageView,
        etSearch: EditText,
        hint: String,
        onQueryChanged: (String) -> Unit
    ) {
        val ctx = btnSearch.context
        btnSearch.visibility = View.VISIBLE
        etSearch.visibility = View.GONE
        etSearch.hint = hint
        etSearch.imeOptions = EditorInfo.IME_ACTION_SEARCH

        fun syncToggleVisual(expanded: Boolean) {
            btnSearch.setTag(DesignR.id.tag_neu_dark_applied, null)
            btnSearch.setTag(DesignR.id.tag_neu_light_applied, null)
            btnSearch.setBackgroundResource(
                if (expanded) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill
            )
            ImageViewCompat.setImageTintList(
                btnSearch,
                ColorStateList.valueOf(
                    ContextCompat.getColor(
                        ctx,
                        if (expanded) DesignR.color.mobile_color_on_inverse_surface else DesignR.color.mobile_color_on_surface
                    )
                )
            )
            applyLuxuryMaterial(btnSearch)
        }
        syncToggleVisual(expanded = false)

        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        btnSearch.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val willExpand = etSearch.visibility != View.VISIBLE
            if (willExpand) {
                etSearch.visibility = View.VISIBLE
                etSearch.requestFocus()
                etSearch.post { imm?.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT) }
            } else {
                imm?.hideSoftInputFromWindow(etSearch.windowToken, 0)
                etSearch.setText("")
                etSearch.visibility = View.GONE
            }
            syncToggleVisual(willExpand)
        }

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                imm?.hideSoftInputFromWindow(etSearch.windowToken, 0)
                true
            } else {
                false
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                onQueryChanged(s?.toString().orEmpty().trim())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    sealed class ModalField {
        data class Text(
            val key: String,
            val label: String,
            val hint: String,
            val initialValue: String = "",
            val inputType: Int = InputType.TYPE_CLASS_TEXT
        ) : ModalField()

        data class Options(
            val key: String,
            val label: String,
            val options: List<String>,
            val selectedIndex: Int = 0
        ) : ModalField()
    }

    /**
     * Presents a themed Liquid Glass / Neumorphism modal form sheet matching EduSync's design system.
     * [onConfirm] returns true to dismiss or false to keep open when inline validation fails.
     */
    fun showFormSheet(
        context: Context,
        title: String,
        subtitle: String? = null,
        confirmLabel: String = "Save",
        fields: List<ModalField>,
        onConfirm: (Map<String, String>) -> Boolean
    ) {
        val dialog = createThemedBottomSheetDialog(context)
        val root = createSheetShell(context, title, subtitle)
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val textInputs = mutableMapOf<String, EditText>()
        val selectedOptions = mutableMapOf<String, String>()

        fields.forEach { field ->
            when (field) {
                is ModalField.Text -> {
                    body.addView(subtitleText(context, field.label, 10))
                    val et = EditText(context).apply {
                        this.hint = field.hint
                        this.inputType = field.inputType
                        setText(field.initialValue)
                        setSelection(text?.length ?: 0)
                        textSize = 14f
                        setTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface))
                        setHintTextColor(ContextCompat.getColor(context, DesignR.color.mobile_color_on_surface_secondary))
                        setBackgroundResource(DesignR.drawable.bg_neu_inset)
                        setPadding(dp(context, 14), dp(context, 11), dp(context, 14), dp(context, 11))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(context, 5) }
                    }
                    textInputs[field.key] = et
                    body.addView(et)
                }
                is ModalField.Options -> {
                    body.addView(subtitleText(context, field.label, 10))
                    val safeIdx = field.selectedIndex.coerceIn(0, (field.options.size - 1).coerceAtLeast(0))
                    var current = field.options.getOrElse(safeIdx) { "" }
                    selectedOptions[field.key] = current

                    val pillRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        clipChildren = false
                        clipToPadding = false
                        setPadding(0, dp(context, 6), 0, dp(context, 2))
                    }
                    fun rebuildPills() {
                        pillRow.removeAllViews()
                        field.options.forEach { option ->
                            pillRow.addView(createPill(context, option, selected = option == current) {
                                current = option
                                selectedOptions[field.key] = option
                                rebuildPills()
                            })
                        }
                    }
                    rebuildPills()

                    val hScroll = HorizontalScrollView(context).apply {
                        isHorizontalScrollBarEnabled = false
                        clipToPadding = false
                        addView(pillRow)
                    }
                    body.addView(hScroll)
                }
            }
        }

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 18) }
        }
        actions.addView(createPill(context, "Cancel", selected = false, endMarginDp = 10) {
            dialog.dismiss()
        })
        actions.addView(createPill(context, confirmLabel, selected = true, endMarginDp = 0) {
            val values = buildMap {
                textInputs.forEach { (k, et) -> put(k, et.text?.toString().orEmpty().trim()) }
                putAll(selectedOptions)
            }
            if (onConfirm(values)) {
                dialog.dismiss()
            }
        })
        body.addView(actions)

        scroll.addView(body)
        root.addView(scroll)
        showThemedSheet(dialog, root)
    }

    /**
     * Presents a themed single-choice / confirmation bottom sheet matching EduSync's design system.
     */
    fun showChoiceSheet(
        context: Context,
        title: String,
        subtitle: String? = null,
        options: List<Pair<String, String>>,
        selectedTitle: String? = null,
        destructiveIndex: Int = -1,
        onSelect: (Int) -> Unit
    ) {
        val dialog = createThemedBottomSheetDialog(context)
        val root = createSheetShell(context, title, subtitle)

        options.forEachIndexed { idx, (label, detail) ->
            val isSelected = selectedTitle != null && label.equals(selectedTitle, ignoreCase = true)
            val isDestructive = idx == destructiveIndex
            val card = createGlassCard(context, bottomMarginDp = 10).apply {
                if (isSelected) {
                    setBackgroundResource(DesignR.drawable.bg_primary_pill)
                }
                setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
                foreground = ContextCompat.getDrawable(context, DesignR.drawable.glass_press)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    dialog.dismiss()
                    onSelect(idx)
                }
            }
            val titleColor = when {
                isSelected -> DesignR.color.mobile_color_on_inverse_surface
                isDestructive -> DesignR.color.stage_4_color
                else -> DesignR.color.mobile_color_on_surface
            }
            card.addView(titleText(context, label, 14.5f).apply {
                setTextColor(ContextCompat.getColor(context, titleColor))
            })
            if (detail.isNotBlank()) {
                val subColor = if (isSelected) {
                    DesignR.color.mobile_color_on_inverse_surface
                } else {
                    DesignR.color.mobile_color_on_surface_secondary
                }
                card.addView(subtitleText(context, detail, 2).apply {
                    setTextColor(ContextCompat.getColor(context, subColor))
                })
            }
            root.addView(card)
        }

        val cancelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 6) }
            addView(createPill(context, "Cancel", selected = false, endMarginDp = 0) {
                dialog.dismiss()
            })
        }
        root.addView(cancelRow)
        showThemedSheet(dialog, root)
    }

    private fun createThemedBottomSheetDialog(context: Context): BottomSheetDialog =
        BottomSheetDialog(context).apply {
            @Suppress("DEPRECATION")
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

    private fun createSheetShell(context: Context, title: String, subtitle: String?): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(DesignR.drawable.bg_glass_sheet)
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 24))
        }
        root.addView(View(context).apply {
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(dp(context, 38), dp(context, 4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(context, 14)
            }
        })
        root.addView(titleText(context, title, 18f))
        if (!subtitle.isNullOrBlank()) {
            root.addView(subtitleText(context, subtitle, 3).apply {
                (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(context, 6)
            })
        }
        return root
    }

    private fun showThemedSheet(dialog: BottomSheetDialog, root: LinearLayout) {
        dialog.setContentView(root)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
            sheet?.let {
                BottomSheetBehavior.from(it).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
            applyLuxuryMaterial(root)
        }
        dialog.show()
    }

    fun bindPullToRefresh(ptr: PullToRefreshLayout, onRefresh: () -> Unit) {
        ptr.setOnRefreshListener {
            onRefresh()
            ptr.postDelayed({
                if (ptr.isAttachedToWindow) {
                    ptr.finishRefreshing()
                }
            }, 260L)
        }
    }

    fun updateEmptyState(
        emptyView: SmartEmptyStateView,
        isEmpty: Boolean,
        badge: String,
        title: String,
        subtitle: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        if (isEmpty) {
            emptyView.configure(
                badge = badge,
                title = title,
                subtitle = subtitle,
                actionLabel = actionLabel,
                onAction = onAction
            )
            applyLuxuryMaterial(emptyView)
        }
        emptyView.setEmptyVisible(isEmpty)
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
