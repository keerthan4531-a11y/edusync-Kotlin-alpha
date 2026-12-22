package com.edusync.core.designsystem.UIengine

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Reusable themed option-picker BottomSheet replacing stock AlertDialog pickers.
 * Adapts automatically across Liquid Glass, Obsidian Dark, and Ceramic Light themes.
 */
class GlassOptionPickerBottomSheet : BottomSheetDialogFragment() {

    var onOptionSelected: ((Int, String) -> Unit)? = null

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, R.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface_secondary)
        val titleText = arguments?.getString(ARG_TITLE).orEmpty()
        val subtitleText = arguments?.getString(ARG_SUBTITLE).orEmpty()
        val options = arguments?.getStringArrayList(ARG_OPTIONS).orEmpty()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(R.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (22 * d).toInt())
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val margin = (10 * d).toInt()
                setMargins(margin, 0, margin, margin)
            }
        }

        // Grabber pill
        root.addView(View(ctx).apply {
            setBackgroundResource(R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams((38 * d).toInt(), (4 * d).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * d).toInt()
            }
        })

        root.addView(TextView(ctx).apply {
            text = titleText
            textSize = 18.5f
            typeface = displayFont
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = -0.02f
            setTextColor(onSurface)
        })

        if (subtitleText.isNotBlank()) {
            root.addView(TextView(ctx).apply {
                text = subtitleText
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (3 * d).toInt(), 0, 0)
            })
        }

        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, (14 * d).toInt(), 0, 0)
        }

        options.forEachIndexed { idx, label ->
            val row = TextView(ctx).apply {
                text = label
                textSize = 14f
                typeface = displayFont
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                setBackgroundResource(R.drawable.bg_glass_pill)
                isClickable = true
                isFocusable = true
                gravity = Gravity.CENTER_VERTICAL
                setPadding((16 * d).toInt(), (13 * d).toInt(), (16 * d).toInt(), (13 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * d).toInt() }
                setOnClickListener {
                    Haptics.confirm(it)
                    onOptionSelected?.invoke(idx, label)
                    dismiss()
                }
            }
            listContainer.addView(row)
        }

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(listContainer)
        }
        root.addView(scroll)

        root.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setBackgroundResource(R.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                dismiss()
            }
        })

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { isAdded && view.isAttachedToWindow }
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_SUBTITLE = "arg_subtitle"
        private const val ARG_OPTIONS = "arg_options"

        fun newInstance(
            title: String,
            subtitle: String = "",
            options: List<String>
        ) = GlassOptionPickerBottomSheet().apply {
            arguments = bundleOf(
                ARG_TITLE to title,
                ARG_SUBTITLE to subtitle,
                ARG_OPTIONS to ArrayList(options)
            )
        }

        fun show(
            fragmentManager: androidx.fragment.app.FragmentManager,
            title: String,
            options: List<String>,
            subtitle: String = "",
            @Suppress("UNUSED_PARAMETER") selectedIndex: Int = -1,
            onSelected: (Int, String) -> Unit
        ) {
            newInstance(title = title, subtitle = subtitle, options = options).apply {
                onOptionSelected = onSelected
            }.show(fragmentManager, "glass_option_picker")
        }
    }
}
