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
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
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
    private var dailyWordIndex = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)
    private var lastQuizWordId: String? = null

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
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabDailyWord to "daily",
            binding.tabWordList to "list",
            binding.tabVocabQuiz to "quiz"
        ).forEach { (view, key) ->
            val selected = key == tab
            view.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else android.R.color.transparent
            )
            view.setTextColor(if (selected) onInverse else secondary)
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
        binding.vocabDynamicContainer.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.vocabDynamicContainer)
                GlassRimHelper.applyToTree(binding.vocabDynamicContainer)
            }
        }
    }

    private fun renderDailyWord() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val words = Stage1Repository.vocabWords.value
        val word = words.getOrNull(dailyWordIndex % words.size.coerceAtLeast(1)) ?: return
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
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (4 * density).toInt(), 0, 0)
        }
        btnRow.addView(Button(ctx).apply {
            text = "Pronounce"
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(0, (46 * density).toInt(), 1f).apply {
                marginEnd = (10 * density).toInt()
            }
            setOnClickListener { speech.speak(word.word) }
        })
        btnRow.addView(Button(ctx).apply {
            text = "Next Word"
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(0, (46 * density).toInt(), 1f)
            setOnClickListener {
                dailyWordIndex++
                renderTab()
            }
        })
        card.addView(btnRow)
        binding.vocabDynamicContainer.addView(card)
    }

    private fun renderWordList() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val rowsContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        // Search Bar
        val etSearch = EditText(ctx).apply {
            hint = "Search my word list..."
            setText(wordSearchQuery)
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    wordSearchQuery = s?.toString().orEmpty()
                    renderFilteredWordRows(rowsContainer)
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
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
        }
        val etMeaning = EditText(ctx).apply {
            hint = "Meaning"
            setText(editingWord?.meaning.orEmpty())
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * density).toInt() }
        }
        val etNotes = EditText(ctx).apply {
            hint = "Notes / Tamil meaning (optional)"
            setText(editingWord?.notes.orEmpty())
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * density).toInt() }
        }
        val btnSave = Button(ctx).apply {
            text = if (editingWord != null) "Save Word Changes" else "+ Add to Word List"
            isAllCaps = false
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
        binding.vocabDynamicContainer.addView(rowsContainer)
        renderFilteredWordRows(rowsContainer)
    }

    private fun renderFilteredWordRows(rowsContainer: LinearLayout) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        rowsContainer.removeAllViews()

        val q = wordSearchQuery.trim().lowercase()
        val list = Stage1Repository.vocabWords.value.filter {
            q.isEmpty() || it.word.lowercase().contains(q) || it.meaning.lowercase().contains(q)
        }
        if (list.isEmpty()) {
            rowsContainer.addView(TextView(ctx).apply {
                text = "No matching words found."
                textSize = 13.5f
                setTextColor(secondary)
                setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            })
            return
        }
        list.forEach { item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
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
                val tamilPart = if (item.tamil.isNotBlank()) " (${item.tamil})" else ""
                val extra = if (item.notes.isNotEmpty()) " • ${item.notes}" else ""
                text = "${item.meaning}$tamilPart$extra"
                textSize = 12.5f
                setTextColor(secondary)
            })
            val btnSpeak = TextView(ctx).apply {
                text = "Speak"
                textSize = 11.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener { speech.speak(item.word) }
            }
            val btnEdit = TextView(ctx).apply {
                text = "Edit"
                textSize = 11.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    editingWordId = item.id
                    renderTab()
                }
            }
            val btnDel = TextView(ctx).apply {
                text = "Del"
                textSize = 11.5f
                setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_accent_soft_pill)
                setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                setOnClickListener { Stage1Repository.deleteWord(item.id) }
            }
            row.addView(textCol)
            row.addView(btnSpeak)
            row.addView(btnEdit)
            row.addView(btnDel)
            rowsContainer.addView(row)
        }
        rowsContainer.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(rowsContainer)
                GlassRimHelper.applyToTree(rowsContainer)
            }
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
                clipChildren = false
                clipToPadding = false
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((20 * density).toInt(), (20 * density).toInt(), (20 * density).toInt(), (20 * density).toInt())
            }
            card.addView(TextView(ctx).apply {
                text = "Choose Quiz Mode"
                textSize = 17f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(Button(ctx).apply {
                text = "1. Meaning Quiz (MCQ)"
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * density).toInt()).apply { topMargin = (14 * density).toInt() }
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
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * density).toInt()).apply { topMargin = (10 * density).toInt() }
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
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((20 * density).toInt(), (20 * density).toInt(), (20 * density).toInt(), (20 * density).toInt())
        }

        val allWords = Stage1Repository.vocabWords.value
        if (allWords.isEmpty()) {
            card.addView(TextView(ctx).apply {
                text = "Add at least one vocabulary word in Word List to take a quiz."
                textSize = 14f
                setTextColor(secondary)
            })
            binding.vocabDynamicContainer.addView(card)
            return
        }

        if (quizType == "meaning") {
            val candidates = allWords.filter { it.id != lastQuizWordId }.ifEmpty { allWords }
            val targetWord = candidates.random()
            lastQuizWordId = targetWord.id

            val fallbackDistractors = listOf(
                "Speaking very slowly without pauses",
                "Repeating the exact same sentence twice",
                "Avoiding eye contact during discussions",
                "Writing overly complex technical jargon"
            )
            val distractors = (allWords
                .filter { it.id != targetWord.id && it.meaning.isNotBlank() }
                .map { it.meaning }
                .shuffled() + fallbackDistractors)
                .distinct()
                .filterNot { it.equals(targetWord.meaning, ignoreCase = true) }
                .take(3)
            val options = (listOf(targetWord.meaning) + distractors).shuffled()
            val correctIdx = options.indexOf(targetWord.meaning)

            card.addView(TextView(ctx).apply {
                text = "[${quizDifficulty.label}] What does '${targetWord.word}' mean?"
                textSize = 16f
                setLineSpacing(2f * density, 1.15f)
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, (14 * density).toInt())
            })
            var selectedIdx = -1
            val rg = RadioGroup(ctx).apply {
                orientation = RadioGroup.VERTICAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            options.forEachIndexed { i, opt ->
                rg.addView(RadioButton(ctx).apply {
                    id = View.generateViewId()
                    text = "  $opt"
                    textSize = 14f
                    setLineSpacing(2f * density, 1.08f)
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    minHeight = (48 * density).toInt()
                    setTextColor(onSurface)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
                    setPadding(
                        (14 * density).toInt(),
                        (12 * density).toInt(),
                        (16 * density).toInt(),
                        (12 * density).toInt()
                    )
                    layoutParams = RadioGroup.LayoutParams(
                        RadioGroup.LayoutParams.MATCH_PARENT,
                        RadioGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (i < options.lastIndex) bottomMargin = (10 * density).toInt()
                    }
                    setOnClickListener { selectedIdx = i }
                })
            }
            card.addView(rg)
            card.addView(Button(ctx).apply {
                text = "Submit Meaning Quiz"
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * density).toInt()).apply { topMargin = (16 * density).toInt() }
                setOnClickListener {
                    if (selectedIdx == -1) {
                        GlassToast.show(ctx, "Select an option first")
                        return@setOnClickListener
                    }
                    val isCorrect = selectedIdx == correctIdx
                    Stage1Repository.updateWordMastery(targetWord.id, correctIncrement = isCorrect)
                    if (isCorrect) {
                        Stage1Repository.recordStage1Completion(quizDifficulty, 30, 15)
                        GlassToast.show(ctx, "Correct! +30 XP & Daily Challenge updated!")
                        renderTab()
                    } else {
                        GlassToast.show(ctx, "Not quite — '${targetWord.word}' means: ${targetWord.meaning}")
                    }
                }
            })
        } else {
            val fillCandidates = allWords.filter { w ->
                Regex("\\b${Regex.escape(w.word)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(w.example)
            }
            val pool = fillCandidates.filter { it.id != lastQuizWordId }.ifEmpty { fillCandidates }
            val targetWord = pool.randomOrNull()
            val sentenceWithBlank: String
            val expectedWord: String
            if (targetWord != null) {
                lastQuizWordId = targetWord.id
                expectedWord = targetWord.word
                sentenceWithBlank = Regex("\\b${Regex.escape(targetWord.word)}\\b", RegexOption.IGNORE_CASE)
                    .replace(targetWord.example, "_____")
            } else {
                val gapItem = Stage1Repository.listeningGapItems.random()
                expectedWord = gapItem.missingWord
                sentenceWithBlank = gapItem.sentenceWithBlank
            }

            card.addView(TextView(ctx).apply {
                text = "[${quizDifficulty.label}] Fill in the blank:\n\n\"$sentenceWithBlank\""
                textSize = 16f
                setLineSpacing(2f * density, 1.15f)
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, (14 * density).toInt())
            })
            val etBlank = EditText(ctx).apply {
                hint = "Type the missing word..."
                textSize = 14f
                minHeight = (48 * density).toInt()
                setTextColor(onSurface)
                setHintTextColor(secondary)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            card.addView(etBlank)
            card.addView(Button(ctx).apply {
                text = "Submit Fill Quiz"
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * density).toInt()).apply { topMargin = (16 * density).toInt() }
                setOnClickListener {
                    val ans = etBlank.text?.toString()?.trim().orEmpty()
                    val isCorrect = ans.equals(expectedWord, ignoreCase = true)
                    targetWord?.let { Stage1Repository.updateWordMastery(it.id, correctIncrement = isCorrect) }
                    if (isCorrect) {
                        Stage1Repository.recordStage1Completion(quizDifficulty, 35, 15)
                        GlassToast.show(ctx, "Correct! +35 XP & Daily Challenge updated!")
                        renderTab()
                    } else {
                        val firstChar = expectedWord.firstOrNull()?.lowercaseChar() ?: '?'
                        GlassToast.show(ctx, "Hint: starts with '$firstChar' (${expectedWord.length} letters)")
                    }
                }
            })
        }
        card.addView(Button(ctx).apply {
            text = "Back to Quiz Menu"
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (46 * density).toInt()).apply { topMargin = (10 * density).toInt() }
            setOnClickListener {
                quizType = null
                renderTab()
            }
        })
        binding.vocabDynamicContainer.addView(card)
    }

    override fun onDestroyView() {
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
