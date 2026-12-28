package com.edusync.feature.stage1.reading

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentReadingQuizBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lightweight bridge holding the active loaded ReadingChallenge between ReadingFragment and ReadingQuizFragment.
 */
internal object ReadingSessionBridge {
    @Volatile
    var activeChallenge: ReadingChallenge? = null
    @Volatile
    var readingTimeSeconds: Int = 0
}

/**
 * Dedicated Stage 1 Reading Quiz & Result screen opened after tapping "Ready ›" on the passage.
 */
class ReadingQuizFragment : Fragment() {

    private var _binding: FragmentReadingQuizBinding? = null
    private val binding get() = _binding!!

    private lateinit var difficulty: Stage1Difficulty
    private lateinit var challenge: ReadingChallenge
    private var readingTimeSeconds: Int = 0
    private val selectedAnswers = mutableMapOf<String, Int>()
    private var explainJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReadingQuizBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val diffName = arguments?.getString(ARG_DIFF) ?: Stage1Difficulty.MEDIUM.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)
        readingTimeSeconds = arguments?.getInt(ARG_READ_SECS, ReadingSessionBridge.readingTimeSeconds) ?: 0
        challenge = ReadingSessionBridge.activeChallenge ?: Stage1Repository.readingChallengeFor(difficulty)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackQuiz.visibility = View.GONE
        } else {
            binding.btnBackQuiz.visibility = View.VISIBLE
            binding.btnBackQuiz.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        binding.tvQuizDifficultyPill.text = ReadingFragment.difficultyLabel(difficulty)
        PageMotionBlueprint.attachTactileScalePress(binding.btnSubmitQuiz)

        renderQuestions()
        updateSubmitState()

        binding.btnSubmitQuiz.setOnClickListener {
            if (selectedAnswers.size < challenge.questions.size) {
                GlassToast.show(
                    requireContext(),
                    "Answer all questions to submit (${selectedAnswers.size}/${challenge.questions.size})"
                )
                return@setOnClickListener
            }
            Haptics.confirm(it)
            showResultView()
        }
    }

    private fun renderQuestions() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val accent = Color.parseColor("#38BDF8")

        val container = binding.quizQuestionsContainer
        container.removeAllViews()

        challenge.questions.forEachIndexed { qIdx, q ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((18 * d).toInt(), (16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * d).toInt() }
            }

            card.addView(TextView(ctx).apply {
                text = "${qIdx + 1}. ${q.question}"
                textSize = 15f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setLineSpacing(3f * d, 1f)
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * d).toInt() }
            })

            val optionRows = mutableListOf<Pair<LinearLayout, View>>()
            q.options.forEachIndexed { oIdx, optText ->
                val dot = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams((16 * d).toInt(), (16 * d).toInt()).apply {
                        marginEnd = (12 * d).toInt()
                    }
                    background = createRadioIndicator(selected = false, accentColor = accent, d = d)
                }
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setBackgroundResource(DesignR.drawable.bg_quiz_option_unselected)
                    setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (oIdx > 0) topMargin = (8 * d).toInt()
                    }
                    addView(dot)
                    addView(TextView(ctx).apply {
                        text = optText
                        textSize = 14f
                        setTextColor(onSurface)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        selectedAnswers[q.id] = oIdx
                        optionRows.forEachIndexed { rIdx, (rView, rDot) ->
                            val isSel = rIdx == oIdx
                            rView.setBackgroundResource(
                                if (isSel) DesignR.drawable.bg_quiz_option_selected
                                else DesignR.drawable.bg_quiz_option_unselected
                            )
                            rDot.background = createRadioIndicator(isSel, accent, d)
                        }
                        updateSubmitState()
                    }
                }
                optionRows.add(row to dot)
                card.addView(row)
            }
            container.addView(card)
        }

        container.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    private fun createRadioIndicator(selected: Boolean, accentColor: Int, d: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (selected) {
                setColor(accentColor)
                setStroke((2 * d).toInt().coerceAtLeast(2), accentColor)
            } else {
                setColor(Color.TRANSPARENT)
                setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#6694A3B8"))
            }
        }

    private fun updateSubmitState() {
        val total = challenge.questions.size
        val answered = selectedAnswers.size
        binding.tvQuizCounter.text = "$answered / $total"
        val ready = answered >= total && total > 0
        binding.btnSubmitQuiz.alpha = if (ready) 1f else 0.45f
        if (!ready && total > 0) {
            binding.tvQuizSubmitHint.text = "Answer all questions to submit ($answered/$total)"
            binding.tvQuizSubmitHint.visibility = View.VISIBLE
        } else {
            binding.tvQuizSubmitHint.visibility = View.GONE
        }
    }

    private fun showResultView() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        val greenColor = Color.parseColor("#22C55E")
        val amberColor = Color.parseColor("#F59E0B")
        val redColor = Color.parseColor("#EF4444")

        val total = challenge.questions.size
        val correctCount = challenge.questions.count { selectedAnswers[it.id] == it.correctIndex }
        val scorePct = if (total > 0) (correctCount * 100) / total else 0
        val xp = 30 + (correctCount * 20)
        Stage1Repository.recordStage1Completion(difficulty, xp, 15)

        val outcomeColor = when {
            correctCount == total -> greenColor
            correctCount > 0 -> amberColor
            else -> redColor
        }
        val outcomeTitle = when {
            correctCount == total -> "Great Job!"
            correctCount > 0 -> "$correctCount / $total Correct"
            else -> "Keep Practicing"
        }

        binding.quizQuestionsContainer.visibility = View.GONE
        binding.quizSubmitBar.visibility = View.GONE
        binding.tvQuizCounter.text = "$correctCount / $total"

        val resultContainer = binding.quizResultContainer
        resultContainer.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }

        // Outcome Heading
        card.addView(TextView(ctx).apply {
            text = outcomeTitle
            textSize = 22f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(outcomeColor)
        })

        // Clean Metrics Pill Row: Score % | Reading Time | +XP
        val metricsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * d).toInt() }
        }
        listOf(
            "$scorePct%" to outcomeColor,
            "Reading Time: ${ReadingFragment.formatMmSs(readingTimeSeconds)}" to onSurface,
            "+$xp XP" to accent
        ).forEachIndexed { idx, (label, color) ->
            metricsRow.addView(TextView(ctx).apply {
                text = label
                textSize = 11.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setPadding((11 * d).toInt(), (6 * d).toInt(), (11 * d).toInt(), (6 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) marginStart = (6 * d).toInt()
                }
            })
        }
        card.addView(metricsRow)

        // Divider
        card.addView(View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * d).toInt().coerceAtLeast(1)
            ).apply {
                topMargin = (16 * d).toInt()
                bottomMargin = (12 * d).toInt()
            }
        })

        // Per-Question Review List
        challenge.questions.forEachIndexed { idx, q ->
            val pickedIdx = selectedAnswers[q.id]
            val pickedText = pickedIdx?.let { q.options.getOrNull(it) } ?: "Not answered"
            val correctText = q.options.getOrNull(q.correctIndex).orEmpty()
            val isCorrect = pickedIdx == q.correctIndex

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = (12 * d).toInt()
                }
            }
            val topLine = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topLine.addView(TextView(ctx).apply {
                text = if (isCorrect) "✓" else "✗"
                textSize = 15f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isCorrect) greenColor else redColor)
                setPadding(0, 0, (8 * d).toInt(), 0)
            })
            topLine.addView(TextView(ctx).apply {
                text = "${idx + 1}. ${q.question}"
                textSize = 13.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(topLine)

            row.addView(TextView(ctx).apply {
                text = "Your answer: $pickedText"
                textSize = 12.5f
                setTextColor(if (isCorrect) greenColor else redColor)
                setPadding((22 * d).toInt(), (4 * d).toInt(), 0, 0)
            })
            if (!isCorrect) {
                row.addView(TextView(ctx).apply {
                    text = "Correct answer: $correctText"
                    textSize = 12.5f
                    typeface = displayFont
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(greenColor)
                    setPadding((22 * d).toInt(), (2 * d).toInt(), 0, 0)
                })
            }
            card.addView(row)
        }

        // Concise AI Explanation Stream
        val tvExplanation = TextView(ctx).apply {
            text = "Generating concise explanation..."
            textSize = 12.5f
            setLineSpacing(3f * d, 1f)
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * d).toInt() }
        }
        card.addView(tvExplanation)

        // Collapsible "View Passage" toggle (collapsed by default)
        val passageBody = TextView(ctx).apply {
            text = challenge.passage
            textSize = 13.5f
            setLineSpacing(5f * d, 1f)
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_reading_surface)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * d).toInt() }
        }
        val passageToggle = TextView(ctx).apply {
            text = "View Passage  ▾"
            textSize = 12.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            isClickable = true
            isFocusable = true
            setPadding((4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                val expand = passageBody.visibility != View.VISIBLE
                passageBody.visibility = if (expand) View.VISIBLE else View.GONE
                text = if (expand) "Hide Passage  ▴" else "View Passage  ▾"
            }
        }
        card.addView(passageToggle)
        card.addView(passageBody)

        resultContainer.addView(card)

        // Directly BELOW Result view: New Exercise (white pill) + Change Level (glass pill)
        val btnNewExercise = TextView(ctx).apply {
            text = "New Exercise"
            textSize = 14.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * d).toInt()
            ).apply { topMargin = (14 * d).toInt() }
            setOnClickListener {
                Haptics.confirm(it)
                ReadingSessionBridge.activeChallenge = null
                parentFragmentManager.setFragmentResult(ReadingFragment.RESULT_NEW_EXERCISE, bundleOf())
                parentFragmentManager.popBackStack()
            }
        }
        val btnChangeLevel = TextView(ctx).apply {
            text = "Change Level"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (44 * d).toInt()
            ).apply { topMargin = (10 * d).toInt() }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                ReadingSessionBridge.activeChallenge = null
                // Pop Quiz + Passage to return to ReadingHubFragment cleanly
                parentFragmentManager.popBackStack()
                parentFragmentManager.popBackStack()
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnNewExercise)
        PageMotionBlueprint.attachTactileScalePress(btnChangeLevel)
        resultContainer.addView(btnNewExercise)
        resultContainer.addView(btnChangeLevel)

        resultContainer.alpha = 0f
        resultContainer.visibility = View.VISIBLE
        resultContainer.animate().alpha(1f).setDuration(240L).start()
        binding.scrollQuiz.post { _binding?.scrollQuiz?.smoothScrollTo(0, 0) }

        explainJob?.cancel()
        explainJob = viewLifecycleOwner.lifecycleScope.launch {
            val explanation = Stage1AiHarness.explainMcqMistakesStream(
                moduleName = "Reading",
                passageOrScript = challenge.passage,
                questions = challenge.questions,
                selectedIndices = selectedAnswers
            ) { live ->
                if (_binding != null) {
                    tvExplanation.text = MarkdownFormatter.format(live, accent)
                }
            }
            if (_binding != null) {
                tvExplanation.text = MarkdownFormatter.format(explanation, accent)
            }
        }
    }

    override fun onDestroyView() {
        explainJob?.cancel()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_DIFF = "arg_quiz_diff"
        private const val ARG_READ_SECS = "arg_quiz_read_secs"

        fun newInstance(difficulty: Stage1Difficulty, readingTimeSeconds: Int) =
            ReadingQuizFragment().apply {
                arguments = bundleOf(
                    ARG_DIFF to difficulty.name,
                    ARG_READ_SECS to readingTimeSeconds
                )
            }
    }
}
