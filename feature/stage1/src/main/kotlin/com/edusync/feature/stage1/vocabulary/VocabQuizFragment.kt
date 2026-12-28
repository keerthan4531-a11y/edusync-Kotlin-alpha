package com.edusync.feature.stage1.vocabulary

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.databinding.FragmentVocabQuizBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean Vocabulary Quiz flow:
 * - Centered equal-weight mode picker (Meaning Quiz / Fill in the Blanks — NO 1./2. bias)
 * - Smooth shimmer loading state ("Loading quiz...")
 * - Active question-by-question view with full-width tappable answer pills (#38BDF8 selected)
 * - Scannable Result View (Score + XP + per-question review + New Quiz / Change Mode)
 */
class VocabQuizFragment : Fragment() {

    private data class QuizItem(
        val wordId: String?,
        val prompt: String,
        val options: List<String>, // empty for Fill in the Blanks
        val correctAnswer: String
    )

    private data class AnswerRecord(
        val item: QuizItem,
        val userAnswer: String,
        val isCorrect: Boolean
    )

    private var _binding: FragmentVocabQuizBinding? = null
    private val binding get() = _binding!!

    private var quizMode: String? = null // "meaning" or "fill"
    private var questions: List<QuizItem> = emptyList()
    private var currentIdx = 0
    private var selectedOptionIndex = -1
    private val answers = mutableListOf<AnswerRecord>()
    private var loadJob: Job? = null
    private val shimmerAnimators = mutableListOf<ObjectAnimator>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentVocabQuizBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val baseBottomPx = (136 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollVocabQuiz) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val bottom = if (ime > 0) ime + (24 * resources.displayMetrics.density).toInt() else baseBottomPx + nav
            v.updatePadding(bottom = bottom)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackVocabQuiz.visibility = View.GONE
        } else {
            binding.btnBackVocabQuiz.visibility = View.VISIBLE
            binding.btnBackVocabQuiz.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        PageMotionBlueprint.attachTactileScalePress(binding.cardQuizMeaning)
        PageMotionBlueprint.attachTactileScalePress(binding.cardQuizFill)

        binding.cardQuizMeaning.setOnClickListener {
            Haptics.nav(it, dragging = false)
            startQuiz("meaning")
        }
        binding.cardQuizFill.setOnClickListener {
            Haptics.nav(it, dragging = false)
            startQuiz("fill")
        }

        showModePicker()
    }

    private fun showModePicker() {
        loadJob?.cancel()
        stopShimmer()
        quizMode = null
        binding.vocabQuizContentRoot.gravity = Gravity.CENTER
        binding.quizLoadingGroup.visibility = View.GONE
        binding.quizActiveContainer.visibility = View.GONE
        binding.quizResultContainer.visibility = View.GONE
        binding.quizModePickerGroup.visibility = View.VISIBLE
    }

    private fun startQuiz(mode: String) {
        loadJob?.cancel()
        quizMode = mode
        currentIdx = 0
        selectedOptionIndex = -1
        answers.clear()

        binding.vocabQuizContentRoot.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        binding.quizModePickerGroup.visibility = View.GONE
        binding.quizActiveContainer.visibility = View.GONE
        binding.quizResultContainer.visibility = View.GONE
        binding.quizLoadingGroup.visibility = View.VISIBLE
        binding.scrollVocabQuiz.post { _binding?.scrollVocabQuiz?.scrollTo(0, 0) }
        startShimmer()

        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(360L)
            if (_binding == null || !isAdded) return@launch
            questions = buildQuestions(mode)
            stopShimmer()
            binding.quizLoadingGroup.visibility = View.GONE
            if (questions.isEmpty()) {
                GlassToast.show(requireContext(), "Add words in Word List first")
                showModePicker()
                return@launch
            }
            renderCurrentQuestion()
        }
    }

    private fun buildQuestions(mode: String): List<QuizItem> {
        val allWords = Stage1Repository.vocabWords.value
        if (allWords.isEmpty()) return emptyList()

        return if (mode == "meaning") {
            val fallbackDistractors = listOf(
                "Speaking very slowly without pauses",
                "Repeating the exact same sentence twice",
                "Avoiding eye contact during discussions",
                "Writing overly complex technical jargon"
            )
            allWords.shuffled().take(5).map { w ->
                val distractors = (allWords
                    .filter { it.id != w.id && it.meaning.isNotBlank() }
                    .map { it.meaning }
                    .shuffled() + fallbackDistractors)
                    .distinct()
                    .filterNot { it.equals(w.meaning, ignoreCase = true) }
                    .take(3)
                val opts = (listOf(w.meaning) + distractors).shuffled()
                QuizItem(
                    wordId = w.id,
                    prompt = "What does '${w.word}' mean?",
                    options = opts,
                    correctAnswer = w.meaning
                )
            }
        } else {
            val wordItems = allWords.shuffled().mapNotNull { w ->
                val regex = Regex("\\b${Regex.escape(w.word)}\\b", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(w.example)) {
                    QuizItem(
                        wordId = w.id,
                        prompt = regex.replace(w.example, "_____"),
                        options = emptyList(),
                        correctAnswer = w.word
                    )
                } else null
            }
            val gapFallbacks = Stage1Repository.listeningGapItems.shuffled().map { g ->
                QuizItem(
                    wordId = null,
                    prompt = g.sentenceWithBlank,
                    options = emptyList(),
                    correctAnswer = g.missingWord
                )
            }
            (wordItems + gapFallbacks).distinctBy { it.correctAnswer.lowercase() }.take(5)
        }
    }

    private fun renderCurrentQuestion() {
        val ctx = context ?: return
        val q = questions.getOrNull(currentIdx) ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        selectedOptionIndex = -1
        val container = binding.quizActiveContainer
        container.removeAllViews()

        // Progress row
        val progressRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * d).toInt() }
        }
        progressRow.addView(TextView(ctx).apply {
            text = if (quizMode == "fill") "Fill in the Blanks" else "Meaning Quiz"
            textSize = 12.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        progressRow.addView(TextView(ctx).apply {
            text = "${currentIdx + 1} / ${questions.size}"
            textSize = 12f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
        })
        container.addView(progressRow)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }

        card.addView(TextView(ctx).apply {
            text = q.prompt
            textSize = 17f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(5f * d, 1f)
            setTextColor(onSurface)
            setPadding(0, 0, 0, (16 * d).toInt())
        })

        var etFill: EditText? = null
        val isLast = currentIdx == questions.lastIndex

        if (q.options.isNotEmpty()) {
            val optViews = mutableListOf<TextView>()
            q.options.forEachIndexed { idx, opt ->
                val pill = TextView(ctx).apply {
                    text = opt
                    textSize = 14.5f
                    setLineSpacing(3f * d, 1f)
                    setTextColor(Color.parseColor("#E2E8F0"))
                    setBackgroundResource(DesignR.drawable.bg_quiz_option_unselected)
                    setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < q.options.lastIndex) bottomMargin = (10 * d).toInt()
                    }
                    setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        selectedOptionIndex = idx
                        optViews.forEachIndexed { i, tv ->
                            val sel = i == idx
                            tv.setBackgroundResource(
                                if (sel) DesignR.drawable.bg_quiz_option_selected
                                else DesignR.drawable.bg_quiz_option_unselected
                            )
                            tv.setTextColor(if (sel) Color.WHITE else Color.parseColor("#E2E8F0"))
                        }
                    }
                }
                optViews.add(pill)
                card.addView(pill)
            }
        } else {
            etFill = EditText(ctx).apply {
                hint = "Type the missing word..."
                textSize = 15f
                minHeight = (50 * d).toInt()
                setTextColor(onSurface)
                setHintTextColor(secondary)
                setBackgroundResource(DesignR.drawable.bg_neu_inset)
                setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            card.addView(etFill)
        }
        container.addView(card)

        // Inline Submit / Next Pill
        val btnAction = TextView(ctx).apply {
            text = if (isLast) "Submit Quiz" else "Next Question  ›"
            textSize = 15f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (50 * d).toInt()
            ).apply { topMargin = (16 * d).toInt() }
            setOnClickListener {
                val userAns = if (q.options.isNotEmpty()) {
                    if (selectedOptionIndex < 0) {
                        GlassToast.show(ctx, "Select an option first")
                        return@setOnClickListener
                    }
                    q.options[selectedOptionIndex]
                } else {
                    val typed = etFill?.text?.toString()?.trim().orEmpty()
                    if (typed.isEmpty()) {
                        GlassToast.show(ctx, "Type the missing word first")
                        return@setOnClickListener
                    }
                    typed
                }
                val isCorrect = userAns.equals(q.correctAnswer, ignoreCase = true)
                q.wordId?.let { Stage1Repository.updateWordMastery(it, correctIncrement = isCorrect) }
                answers.add(AnswerRecord(q, userAns, isCorrect))
                Haptics.confirm(it)
                if (isLast) {
                    showResults()
                } else {
                    currentIdx += 1
                    renderCurrentQuestion()
                }
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnAction)
        container.addView(btnAction)

        container.alpha = 0f
        container.visibility = View.VISIBLE
        container.animate().alpha(1f).setDuration(200L).start()
        binding.scrollVocabQuiz.post { _binding?.scrollVocabQuiz?.smoothScrollTo(0, 0) }
    }

    private fun showResults() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#EF4444")
        val amber = Color.parseColor("#F59E0B")

        val correctCount = answers.count { it.isCorrect }
        val total = answers.size.coerceAtLeast(1)
        val pct = (correctCount * 100) / total
        val xp = if (correctCount > 0) correctCount * 10 else 0
        if (xp > 0) {
            Stage1Repository.recordStage1Completion(Stage1Difficulty.MEDIUM, xp, correctCount * 5)
        }

        val outcomeTitle = when {
            pct >= 80 -> "Great Job!"
            pct >= 50 -> "Good Effort"
            else -> "Keep Practicing"
        }
        val outcomeColor = when {
            pct >= 80 -> green
            pct >= 50 -> amber
            else -> coral
        }

        binding.quizActiveContainer.visibility = View.GONE
        val container = binding.quizResultContainer
        container.removeAllViews()

        // Summary Card
        val summary = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(ctx).apply {
            text = outcomeTitle
            textSize = 21f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(outcomeColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (xp > 0) {
            topRow.addView(TextView(ctx).apply {
                text = "+$xp XP"
                textSize = 12f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
            })
        }
        summary.addView(topRow)
        summary.addView(TextView(ctx).apply {
            text = "Score: $correctCount / $total ($pct%)"
            textSize = 14.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setPadding(0, (8 * d).toInt(), 0, 0)
        })
        container.addView(summary)

        // Per-Question Review Cards
        answers.forEachIndexed { idx, rec ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * d).toInt() }
            }
            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(TextView(ctx).apply {
                text = if (rec.isCorrect) "✓" else "✗"
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (rec.isCorrect) green else coral)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * d).toInt() }
            })
            head.addView(TextView(ctx).apply {
                text = "Q${idx + 1}: ${rec.item.prompt}"
                textSize = 13.5f
                setTextColor(onSurface)
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(head)

            card.addView(TextView(ctx).apply {
                text = "Your answer: ${rec.userAnswer}"
                textSize = 13f
                setTextColor(if (rec.isCorrect) green else coral)
                setPadding(0, (6 * d).toInt(), 0, 0)
            })
            if (!rec.isCorrect) {
                card.addView(TextView(ctx).apply {
                    text = "Correct answer: ${rec.item.correctAnswer}"
                    textSize = 13f
                    setTextColor(green)
                    setPadding(0, (3 * d).toInt(), 0, 0)
                })
            }
            container.addView(card)
        }

        // Bottom Actions: New Quiz | Change Mode
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (16 * d).toInt() }
        }
        val btnChangeMode = TextView(ctx).apply {
            text = "Change Mode"
            textSize = 14f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                showModePicker()
            }
        }
        val btnNewQuiz = TextView(ctx).apply {
            text = "New Quiz"
            textSize = 14f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.confirm(it)
                startQuiz(quizMode ?: "meaning")
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnChangeMode)
        PageMotionBlueprint.attachTactileScalePress(btnNewQuiz)
        actions.addView(btnChangeMode)
        actions.addView(btnNewQuiz)
        container.addView(actions)

        container.alpha = 0f
        container.visibility = View.VISIBLE
        container.animate().alpha(1f).setDuration(240L).start()
        binding.scrollVocabQuiz.post { _binding?.scrollVocabQuiz?.smoothScrollTo(0, 0) }
    }

    private fun startShimmer() {
        stopShimmer()
        val container = binding.quizShimmerLines
        for (i in 0 until container.childCount) {
            val line = container.getChildAt(i)
            val anim = ObjectAnimator.ofFloat(line, View.ALPHA, 0.30f, 0.85f).apply {
                duration = 900L
                startDelay = (i * 80L)
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            shimmerAnimators.add(anim)
        }
    }

    private fun stopShimmer() {
        shimmerAnimators.forEach { it.cancel() }
        shimmerAnimators.clear()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        stopShimmer()
        super.onDestroyView()
        _binding = null
    }
}
