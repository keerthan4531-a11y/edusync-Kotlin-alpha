package com.edusync.feature.stage1.vocabulary

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.VocabWord
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentWordListBinding
import kotlinx.coroutines.launch

/**
 * Clean Word List screen:
 * - Saved words appear immediately (Add/Edit moved into dark-glass modal)
 * - Search bar with clear '×' button + compact "+ Add Word" pill
 * - Full-width readable cards with 3 compact monochrome icon actions (Speaker, Edit, Delete)
 * - Generous bottom clearance above floating bottom nav bar & AI button
 */
class WordListFragment : Fragment() {

    private var _binding: FragmentWordListBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var activeSpeakingWordId: String? = null
    private var searchQuery: String = ""
    private var activeDialog: Dialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWordListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val baseBottomPx = (148 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollWordList) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.updatePadding(bottom = baseBottomPx + nav)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackWordList.visibility = View.GONE
        } else {
            binding.btnBackWordList.visibility = View.VISIBLE
            binding.btnBackWordList.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        speech = Stage1SpeechHelper(requireContext()).apply {
            setOnPlaybackStateListener { playing ->
                if (!playing && _binding != null) {
                    activeSpeakingWordId = null
                    renderRows()
                }
            }
        }

        PageMotionBlueprint.attachTactileScalePress(binding.btnAddWord)
        binding.btnAddWord.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showWordFormDialog(existing = null)
        }

        binding.btnClearWordSearch.setOnClickListener {
            binding.etWordSearch.text?.clear()
        }

        binding.etWordSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding == null) return
                searchQuery = s?.toString().orEmpty()
                binding.btnClearWordSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                renderRows()
            }
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.vocabWords.collect { renderRows() }
            }
        }
    }

    private fun renderRows() {
        val b = _binding ?: return
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val coral = Color.parseColor("#F87171")
        val isDark = ThemeManager.isDarkMode(ctx)
        val meaningColor = if (isDark) Color.parseColor("#E2E8F0") else onSurface
        val tamilColor = if (isDark) Color.parseColor("#CBD5E1") else secondary

        val container = b.wordRowsContainer
        container.removeAllViews()

        val allWords = Stage1Repository.vocabWords.value
        val q = searchQuery.trim().lowercase()
        val list = allWords.filter {
            q.isEmpty() ||
                it.word.lowercase().contains(q) ||
                it.meaning.lowercase().contains(q) ||
                it.tamil.lowercase().contains(q) ||
                it.notes.lowercase().contains(q)
        }

        if (list.isEmpty()) {
            b.wordListEmptyState.visibility = View.VISIBLE
            if (q.isNotEmpty()) {
                b.tvWordEmptyTitle.text = "No matching words"
                b.tvWordEmptyDesc.text = "No saved words matched \"$searchQuery\"."
                b.btnWordEmptyAction.text = "Clear Search"
                b.btnWordEmptyAction.setOnClickListener { binding.etWordSearch.text?.clear() }
            } else {
                b.tvWordEmptyTitle.text = "No words yet"
                b.tvWordEmptyDesc.text = "Save new vocabulary words to review anytime."
                b.btnWordEmptyAction.text = "+ Add Word"
                b.btnWordEmptyAction.setOnClickListener { showWordFormDialog(null) }
            }
            return
        }
        b.wordListEmptyState.visibility = View.GONE

        list.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * d).toInt(), (12 * d).toInt(), (10 * d).toInt(), (15 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * d).toInt() }
            }

            // Top row: Word title left + 3 compact monochrome icon actions right
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(TextView(ctx).apply {
                text = item.word
                textSize = 17f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            val makeIconBtn = { iconRes: Int, tint: Int, desc: String, onClick: () -> Unit ->
                ImageView(ctx).apply {
                    setImageResource(iconRes)
                    setColorFilter(tint)
                    contentDescription = desc
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    val size = (40 * d).toInt()
                    layoutParams = LinearLayout.LayoutParams(size, size)
                    setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                    isClickable = true
                    isFocusable = true
                    setBackgroundResource(DesignR.drawable.glass_press)
                    setOnClickListener { onClick() }
                }
            }

            val isSpeaking = activeSpeakingWordId == item.id
            topRow.addView(
                makeIconBtn(
                    if (isSpeaking) DesignR.drawable.ic_stop_rounded else DesignR.drawable.ic_volume_up_rounded,
                    if (isSpeaking) accent else secondary,
                    "Pronounce ${item.word}"
                ) {
                    val engine = speech ?: return@makeIconBtn
                    if (isSpeaking) {
                        activeSpeakingWordId = null
                        engine.stop()
                    } else {
                        activeSpeakingWordId = item.id
                        engine.speak(item.word)
                    }
                    renderRows()
                }
            )
            topRow.addView(
                makeIconBtn(
                    DesignR.drawable.ic_edit_rounded,
                    secondary,
                    "Edit ${item.word}"
                ) {
                    showWordFormDialog(item)
                }
            )
            topRow.addView(
                makeIconBtn(
                    DesignR.drawable.ic_trash_vec,
                    coral,
                    "Delete ${item.word}"
                ) {
                    showDeleteConfirmDialog(item)
                }
            )
            card.addView(topRow)

            // Full-width readable body directly below!
            val bodyPaddingEnd = (6 * d).toInt()
            card.addView(TextView(ctx).apply {
                text = item.meaning
                textSize = 14.5f
                setLineSpacing(3.5f * d, 1f)
                setTextColor(meaningColor)
                setPadding(0, (4 * d).toInt(), bodyPaddingEnd, 0)
            })

            val tamilClean = item.tamil.trim()
            if (tamilClean.isNotEmpty() && tamilClean != "-") {
                card.addView(TextView(ctx).apply {
                    text = tamilClean
                    textSize = 13.5f
                    setLineSpacing(3f * d, 1f)
                    setTextColor(tamilColor)
                    setPadding(0, (5 * d).toInt(), bodyPaddingEnd, 0)
                })
            }

            val notesClean = item.notes.trim()
            if (notesClean.isNotEmpty()) {
                card.addView(TextView(ctx).apply {
                    text = notesClean
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (4 * d).toInt(), bodyPaddingEnd, 0)
                })
            }

            container.addView(card)
        }
    }

    private fun showWordFormDialog(existing: VocabWord?) {
        val ctx = context ?: return
        activeDialog?.dismiss()
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val rootWrap = FrameLayout(ctx).apply {
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }

        box.addView(TextView(ctx).apply {
            text = if (existing != null) "Edit Word" else "Add Word"
            textSize = 19f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setPadding(0, 0, 0, (14 * d).toInt())
        })

        val makeInput = { hintText: String, initial: String, topMarginDp: Int ->
            EditText(ctx).apply {
                hint = hintText
                setText(initial)
                setTextColor(onSurface)
                setHintTextColor(secondary)
                textSize = 14.5f
                setBackgroundResource(DesignR.drawable.bg_neu_inset)
                setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (topMarginDp * d).toInt() }
            }
        }

        val etWord = makeInput("Word (required)", existing?.word.orEmpty(), 0)
        val etMeaning = makeInput("Meaning (required)", existing?.meaning.orEmpty(), 10)
        val tamilOrNotesInit = when {
            existing == null -> ""
            existing.notes.isNotBlank() -> existing.notes
            existing.tamil != "-" -> existing.tamil
            else -> ""
        }
        val etNotes = makeInput("Tamil meaning / Notes (optional)", tamilOrNotesInit, 10)

        box.addView(etWord)
        box.addView(etMeaning)
        box.addView(etNotes)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (16 * d).toInt() }
        }
        btnRow.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(TextView(ctx).apply {
            text = if (existing != null) "Save Word" else "Add Word"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                val w = etWord.text?.toString()?.trim().orEmpty()
                val m = etMeaning.text?.toString()?.trim().orEmpty()
                val extra = etNotes.text?.toString()?.trim().orEmpty()
                if (w.isEmpty() || m.isEmpty()) {
                    GlassToast.show(ctx, "Word and meaning are required")
                    return@setOnClickListener
                }
                Haptics.confirm(it)
                if (existing != null) {
                    val hasTamilChars = extra.any { ch -> ch in '\u0B80'..'\u0BFF' }
                    val newTamil = if (hasTamilChars) extra else existing.tamil
                    val newNotes = if (hasTamilChars) existing.notes else extra
                    Stage1Repository.editWord(existing.id, w, m, newTamil, existing.example, newNotes)
                    GlassToast.show(ctx, "Updated '$w'")
                } else {
                    val hasTamilChars = extra.any { ch -> ch in '\u0B80'..'\u0BFF' }
                    Stage1Repository.addWord(
                        word = w,
                        meaning = m,
                        tamil = if (hasTamilChars) extra else "",
                        example = "",
                        notes = if (hasTamilChars) "" else extra
                    )
                    GlassToast.show(ctx, "Added '$w'")
                }
                dialog.dismiss()
            }
        })
        box.addView(btnRow)
        rootWrap.addView(box)

        dialog.setContentView(rootWrap)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun showDeleteConfirmDialog(word: VocabWord) {
        val ctx = context ?: return
        activeDialog?.dismiss()
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val rootWrap = FrameLayout(ctx).apply {
            setPadding((22 * d).toInt(), (18 * d).toInt(), (22 * d).toInt(), (18 * d).toInt())
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((22 * d).toInt(), (22 * d).toInt(), (22 * d).toInt(), (22 * d).toInt())
        }
        box.addView(TextView(ctx).apply {
            text = "Delete '${word.word}'?"
            textSize = 18f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(ctx).apply {
            text = "This word will be removed from your saved list."
            textSize = 13f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(0, (8 * d).toInt(), 0, (18 * d).toInt())
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Delete"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            background.setTint(Color.parseColor("#DC2626"))
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.confirm(it)
                Stage1Repository.deleteWord(word.id)
                dialog.dismiss()
            }
        })
        box.addView(row)
        rootWrap.addView(box)

        dialog.setContentView(rootWrap)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }
        activeDialog = dialog
        dialog.show()
    }

    override fun onStop() {
        speech?.stop()
        activeSpeakingWordId = null
        super.onStop()
    }

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        speech?.release()
        speech = null
        super.onDestroyView()
        _binding = null
    }
}
