package com.edusync.feature.faculty.common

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
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.FacultyRepository
import kotlinx.coroutines.launch
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PullToRefreshLayout
import com.edusync.core.designsystem.UIengine.SmartEmptyStateView
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.util.Calendar
import java.util.Locale

object FacultyUiHelpers {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun currentDateIso(): String {
        val cal = Calendar.getInstance()
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun currentAcademicYear(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val startYear = if (month >= 6) year else year - 1
        return "$startYear-${startYear + 1}"
    }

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

    fun sectionTitle(context: Context, text: String, topMarginDp: Int = 18): TextView =
        TextView(context).apply {
            this.text = text.uppercase(Locale.US)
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
                bottomMargin = dp(context, 6)
            }
        }

    fun statusChip(context: Context, text: String, colorRes: Int, endMarginDp: Int = 10): TextView =
        TextView(context).apply {
            this.text = text.uppercase(Locale.US)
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

    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, DesignR.color.mobile_color_divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 1)
        )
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
     * Presents a themed 3-engine (Liquid Glass / Obsidian Dark / Ceramic Light) modal form sheet.
     * [onConfirm] returns true to dismiss or false when validation fails.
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
     * Async-aware themed form bottom sheet with inline loading spinner on the confirm CTA.
     * Keeps the sheet open while the server request runs; dismisses only on success.
     */
    fun showAsyncFormSheet(
        fragment: Fragment,
        title: String,
        subtitle: String? = null,
        confirmLabel: String = "Save",
        loadingLabel: String = "Saving...",
        fields: List<ModalField>,
        onConfirm: suspend (Map<String, String>) -> Result<Unit>
    ) {
        val context = fragment.context ?: return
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
        val btnCancel = createPill(context, "Cancel", selected = false, endMarginDp = 10) {
            dialog.dismiss()
        }
        val confirmHandle = com.edusync.core.designsystem.UIengine.ActionLoadingHelper.createActionPill(
            ctx = context,
            text = confirmLabel,
            primary = true,
            fillWidth = false
        ) { handle ->
            val values = buildMap {
                textInputs.forEach { (k, et) -> put(k, et.text?.toString().orEmpty().trim()) }
                putAll(selectedOptions)
            }
            handle.setLoading(true, loadingLabel)
            btnCancel.isEnabled = false
            dialog.setCancelable(false)
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val res = onConfirm(values)
                if (!fragment.isAdded) return@launch
                dialog.setCancelable(true)
                btnCancel.isEnabled = true
                handle.setLoading(false)
                res.onSuccess {
                    dialog.dismiss()
                }
            }
        }
        actions.addView(btnCancel)
        actions.addView(confirmHandle.container)
        body.addView(actions)

        scroll.addView(body)
        root.addView(scroll)
        showThemedSheet(dialog, root)
    }

    /**
     * Presents a themed single-choice / confirmation bottom sheet matching EduSync's 3-theme design system.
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
            btnSearch.animate().cancel()
            btnSearch.scaleX = 0.88f
            btnSearch.scaleY = 0.88f
            btnSearch.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
                .start()

            etSearch.animate().cancel()
            val shiftPx = 8f * ctx.resources.displayMetrics.density
            if (willExpand) {
                etSearch.alpha = 0f
                etSearch.translationY = -shiftPx
                etSearch.visibility = View.VISIBLE
                etSearch.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
                    .start()
                etSearch.requestFocus()
                etSearch.post { imm?.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT) }
            } else {
                imm?.hideSoftInputFromWindow(etSearch.windowToken, 0)
                etSearch.setText("")
                etSearch.animate()
                    .alpha(0f)
                    .translationY(-shiftPx * 0.75f)
                    .setDuration(140L)
                    .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
                    .withEndAction {
                        etSearch.visibility = View.GONE
                        etSearch.alpha = 1f
                        etSearch.translationY = 0f
                    }
                    .start()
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

    fun bindPullToRefresh(ptr: PullToRefreshLayout, onRefresh: () -> Unit) {
        ptr.setOnRefreshListener {
            onRefresh()
            ptr.postDelayed({
                if (ptr.isAttachedToWindow) {
                    ptr.finishRefreshing()
                }
            }, 240L)
        }
    }

    fun bindLivePullToRefresh(
        fragment: Fragment,
        ptr: PullToRefreshLayout,
        onAfterSync: () -> Unit
    ) {
        ptr.setOnRefreshListener {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                runCatching { FacultyRepository.syncFromBackend(force = true) }
                if (fragment.isAdded && ptr.isAttachedToWindow) {
                    onAfterSync()
                    ptr.finishRefreshing()
                }
            }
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
}
