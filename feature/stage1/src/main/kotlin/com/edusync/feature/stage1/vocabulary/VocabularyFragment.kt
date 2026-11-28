package com.edusync.feature.stage1.vocabulary

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.VocabWord
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentVocabularyBinding
import kotlinx.coroutines.launch

class VocabularyFragment : Fragment() {

    private var _binding: FragmentVocabularyBinding? = null
    private val binding get() = _binding!!

    private lateinit var speech: Stage1SpeechHelper
    private var activeTab = "daily"
    private var editingWordId: String? = null
    private var wordSearchQuery = ""
    private var quizType: String? = null // "meaning" or "fill"
    private var quizDifficulty = Stage1Difficulty.MEDIUM

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentVocabularyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        speech = Stage1SpeechHelper(requireContext())

        binding.btnBackVocab.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnOpenFlashcards.setOnClickListener {
            FlashcardsBottomSheet().show(parentFragmentManager, "flashcards")
        }

        binding.tabDailyWord.setOnClickListener { selectTab("daily") }
        binding.tabWordList.setOnClickListener { selectTab("list") }
        binding.tabVocabQuiz.setOnClickListener {
            quizType = null
            selectTab("quiz")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            Stage1Repository.vocabWords.collect {
                if (activeTab == "list" || activeTab == "daily") renderTab()
            }
        }
        selectTab("daily")
    }

    private fun selectTab(tab: String) {
        activeTab = tab
        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabDailyWord to "daily",
            binding.tabWordList to "list",
            binding.tabVocabQuiz to "quiz"
        ).forEach { (view, key) ->
            val selected = key == tab
            view.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            view.setTextColor(if (selected) onInverse else onSurface)
        }
        renderTab()
    }

    private fun renderTab() {
        binding.vocabDynamicContainer.removeAllViews()
        when (activeTab) {
            "daily" -> renderDailyWord()
            "list" -> renderWordList()
            "quiz" -> renderQuizHomeOrActive()
        }
    }

    private fun renderDailyWord() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val word = Stage1Repository.vocabWords.value.firstOrNull() ?: return
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((18 * density).toInt(), (18 * density).toInt(), (18 * density).toInt(), (18 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = word.word
            textSize = 24f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(TextView(ctx).apply {
            text = "${word.meaning}\nTamil: ${word.tamil}\n\n\"${word.example}\""
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, (8 * density).toInt(), 0, (14 * density).toInt())
        })
        card.addView(Button(ctx).apply {
            text = "Pronounce"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setOnClickListener { speech.speak(word.word) }
        })
        binding.vocabDynamicContainer.addView(card)
    }

    private fun renderWordList() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        // Search Bar
        val etSearch = EditText(ctx).apply {
            hint = "Search my word list..."
            setText(wordSearchQuery)
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    wordSearchQuery = s?.toString().orEmpty()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        binding.vocabDynamicContainer.addView(etSearch)

        // Add / Edit Word Form (with Notes)
        val editingWord: VocabWord? = Stage1Repository.vocabWords.value.find { it.id == editingWordId }
        val form = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * density).toInt() }
        }
        val etWord = EditText(ctx).apply {
            hint = "Word"
            setText(editingWord?.word.orEmpty())
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
        }
        val etMeaning = EditText(ctx).apply {
            hint = "Meaning"
            setText(editingWord?.meaning.orEmpty())
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * density).toInt() }
        }
        val etNotes = EditText(ctx).apply {
            hint = "Notes / Tamil meaning (optional)"
            setText(editingWord?.notes.orEmpty())
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * density).toInt() }
        }
        val btnSave = Button(ctx).apply {
            text = if (editingWord != null) "Save Word Changes" else "+ Add to Word List"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * density).toInt() }
            setOnClickListener {
                val w = etWord.text?.toString()?.trim().orEmpty()
                val m = etMeaning.text?.toString()?.trim().orEmpty()
                val n = etNotes.text?.toString()?.trim().orEmpty()
                if (w.isNotEmpty() && m.isNotEmpty()) {
                    if (editingWord != null) {
                        Stage1Repository.editWord(editingWord.id, w, m, editingWord.tamil, editingWord.example, n)
                        editingWordId = null
                        GlassToast.show(ctx, "Updated '$w'")
                    } else {
                        Stage1Repository.addWord(w, m, "", "", n)
                        GlassToast.show(ctx, "Added '$w'")
                    }
                }
            }
        }
        form.addView(etWord)
        form.addView(etMeaning)
        form.addView(etNotes)
        form.addView(btnSave)
        binding.vocabDynamicContainer.addView(form)

        val q = wordSearchQuery.trim().lowercase()
        val list = Stage1Repository.vocabWords.value.filter {
            q.isEmpty() || it.word.lowercase().contains(q) || it.meaning.lowercase().contains(q)
        }
        list.forEach { item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
            }
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(ctx).apply {
                text = item.word
                textSize = 15f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            textCol.addView(TextView(ctx).apply {
                val extra = if (item.notes.isNotEmpty()) " • ${item.notes}" else ""
                text = "${item.meaning} (${item.tamil})$extra"
                textSize = 12.5f
                setTextColor(secondary)
            })
            val btnSpeak = TextView(ctx).apply {
                text = ""
                textSize = 16f
                setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
                setOnClickListener { speech.speak(item.word) }
            }
            val btnEdit = TextView(ctx).apply {
                text = ""
                textSize = 16f
                setTextColor(onSurface)
                setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
                setOnClickListener {
                    editingWordId = item.id
                    renderTab()
                }
            }
            val btnDel = TextView(ctx).apply {
                text = ""
                textSize = 15f
                setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent))
                setPadding((8 * density).toInt(), 0, 0, 0)
                setOnClickListener { Stage1Repository.deleteWord(item.id) }
            }
            row.addView(textCol)
            row.addView(btnSpeak)
            row.addView(btnEdit)
            row.addView(btnDel)
            binding.vocabDynamicContainer.addView(row)
        }
    }

    private fun renderQuizHomeOrActive() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        if (quizType == null) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
            }
            card.addView(TextView(ctx).apply {
                text = "Choose Quiz Mode"
                textSize = 16.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(Button(ctx).apply {
                text = "1. Meaning Quiz (MCQ)"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * density).toInt() }
                setOnClickListener {
                    val picker = DifficultyPickerBottomSheet.newInstance("Meaning Quiz")
                    picker.onSelect = { d ->
                        quizDifficulty = d
                        quizType = "meaning"
                        renderTab()
                    }
                    picker.show(parentFragmentManager, "diff_meaning")
                }
            })
            card.addView(Button(ctx).apply {
                text = "2. Fill in the Blanks Quiz"
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * density).toInt() }
                setOnClickListener {
                    val picker = DifficultyPickerBottomSheet.newInstance("Fill in the Blanks")
                    picker.onSelect = { d ->
                        quizDifficulty = d
                        quizType = "fill"
                        renderTab()
                    }
                    picker.show(parentFragmentManager, "diff_fill")
                }
            })
            binding.vocabDynamicContainer.addView(card)
            return
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }

        if (quizType == "meaning") {
            card.addView(TextView(ctx).apply {
                text = "[${quizDifficulty.label}] What does 'Concise' mean?"
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            var selectedIdx = -1
            val options = listOf(
                "Giving information clearly in a few words",
                "Speaking very slowly",
                "Repeating the same point",
                "Writing long paragraphs"
            )
            val rg = RadioGroup(ctx)
            options.forEachIndexed { i, opt ->
                rg.addView(RadioButton(ctx).apply {
                    text = opt
                    setTextColor(onSurface)
                    setOnClickListener { selectedIdx = i }
                })
            }
            card.addView(rg)
            card.addView(Button(ctx).apply {
                text = "Submit Meaning Quiz"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * density).toInt() }
                setOnClickListener {
                    if (selectedIdx == 0) {
                        Stage1Repository.recordStage1Completion(quizDifficulty, 30, 15)
                        GlassToast.show(ctx, "Correct! +30 XP & Daily Challenge updated!")
                        quizType = null
                        renderTab()
                    } else {
                        GlassToast.show(ctx, "Not quite — try again!")
                    }
                }
            })
        } else {
            card.addView(TextView(ctx).apply {
                text = "[${quizDifficulty.label}] Fill in the blank:\n\"Automated tests _____ regression risks.\""
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            val etBlank = EditText(ctx).apply {
                hint = "Type missing word (e.g. mitigate)"
                setTextColor(onSurface)
                setHintTextColor(secondary)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * density).toInt() }
            }
            card.addView(etBlank)
            card.addView(Button(ctx).apply {
                text = "Submit Fill Quiz"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * density).toInt() }
                setOnClickListener {
                    val ans = etBlank.text?.toString()?.trim().orEmpty()
                    if (ans.equals("mitigate", ignoreCase = true)) {
                        Stage1Repository.recordStage1Completion(quizDifficulty, 35, 15)
                        GlassToast.show(ctx, "Correct! +35 XP & Daily Challenge updated!")
                        quizType = null
                        renderTab()
                    } else {
                        GlassToast.show(ctx, "Hint: starts with 'm'")
                    }
                }
            })
        }
        binding.vocabDynamicContainer.addView(card)
    }

    override fun onDestroyView() {
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
