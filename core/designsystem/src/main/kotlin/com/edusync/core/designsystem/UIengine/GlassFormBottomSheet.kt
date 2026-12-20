package com.edusync.core.designsystem.UIengine

import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.io.Serializable

/**
 * Reusable themed form BottomSheet replacing stock AlertDialog input modals.
 * Works consistently across Liquid Glass, Obsidian Dark, and Ceramic Light themes.
 */
class GlassFormBottomSheet : BottomSheetDialogFragment() {

    data class FieldSpec(
        val key: String,
        val hint: String,
        val initialValue: String = "",
        val isPassword: Boolean = false,
        val isEmail: Boolean = false
    ) : Serializable

    /** Return true to dismiss the sheet, or false to keep it open (e.g. validation error). */
    var onSubmit: ((Map<String, String>) -> Boolean)? = null
    var onSecondaryAction: (() -> Unit)? = null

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
        val onPrimary = ContextCompat.getColor(ctx, R.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, R.color.edusync_accent)

        val titleText = arguments?.getString(ARG_TITLE).orEmpty()
        val subtitleText = arguments?.getString(ARG_SUBTITLE).orEmpty()
        val primaryText = arguments?.getString(ARG_PRIMARY_LABEL).orEmpty().ifBlank { "Submit" }
        val secondaryText = arguments?.getString(ARG_SECONDARY_LABEL).orEmpty()
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        val fields = (arguments?.getSerializable(ARG_FIELDS) as? ArrayList<FieldSpec>).orEmpty()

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
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = -0.02f
            setTextColor(onSurface)
        })

        if (subtitleText.isNotBlank()) {
            root.addView(TextView(ctx).apply {
                text = subtitleText
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (4 * d).toInt(), 0, 0)
            })
        }

        val formContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, (14 * d).toInt(), 0, (6 * d).toInt())
        }

        val inputs = LinkedHashMap<String, EditText>(fields.size)
        fields.forEach { spec ->
            val et = EditText(ctx).apply {
                hint = spec.hint
                setText(spec.initialValue)
                setSelection(spec.initialValue.length)
                textSize = 14f
                setTextColor(onSurface)
                setHintTextColor(secondary)
                setBackgroundResource(R.drawable.bg_glass_pill)
                isSingleLine = true
                setPadding((16 * d).toInt(), (13 * d).toInt(), (16 * d).toInt(), (13 * d).toInt())
                inputType = when {
                    spec.isPassword -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    spec.isEmail -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    else -> InputType.TYPE_CLASS_TEXT
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * d).toInt() }
            }
            inputs[spec.key] = et
            formContainer.addView(et)
        }

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(formContainer)
        }
        root.addView(scroll)

        // Primary CTA button
        root.addView(TextView(ctx).apply {
            text = primaryText
            textSize = 14f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onPrimary)
            setBackgroundResource(R.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
            setOnClickListener {
                Haptics.confirm(it)
                val values = inputs.mapValues { (_, editText) ->
                    editText.text?.toString().orEmpty()
                }
                val shouldDismiss = onSubmit?.invoke(values) ?: true
                if (shouldDismiss) dismiss()
            }
        })

        // Optional secondary action button
        if (secondaryText.isNotBlank()) {
            root.addView(TextView(ctx).apply {
                text = secondaryText
                textSize = 13.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                setBackgroundResource(R.drawable.bg_accent_soft_pill)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (8 * d).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    dismiss()
                    onSecondaryAction?.invoke()
                }
            })
        }

        // Cancel button
        root.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(secondary)
            setBackgroundResource(R.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding((16 * d).toInt(), (11 * d).toInt(), (16 * d).toInt(), (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * d).toInt() }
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
        private const val ARG_PRIMARY_LABEL = "arg_primary_label"
        private const val ARG_SECONDARY_LABEL = "arg_secondary_label"
        private const val ARG_FIELDS = "arg_fields"

        fun newInstance(
            title: String,
            subtitle: String = "",
            fields: List<FieldSpec>,
            primaryLabel: String,
            secondaryLabel: String = ""
        ) = GlassFormBottomSheet().apply {
            arguments = bundleOf(
                ARG_TITLE to title,
                ARG_SUBTITLE to subtitle,
                ARG_PRIMARY_LABEL to primaryLabel,
                ARG_SECONDARY_LABEL to secondaryLabel,
                ARG_FIELDS to ArrayList(fields)
            )
        }
    }
}
