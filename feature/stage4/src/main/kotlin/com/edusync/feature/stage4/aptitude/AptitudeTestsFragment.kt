package com.edusync.feature.stage4.aptitude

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
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AptitudeQuestion
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.FragmentAptitudeTestsBinding
import kotlin.math.roundToInt

/**
 * Polished Stage 4 "Aptitude Tests" screen.
 *
 * - Top bar shows `< | Aptitude Tests | 1 / 3` (calm neutral pill, hidden on Result/Empty).
 * - Removed duplicate body heading, outer subtitle, and stray yellow pill accents.
 * - Slim 4dp `#38BDF8` real progress bar directly under the top bar (hidden on Result/Empty).
 * - Fixes awkward unit wrapping (`km/hr` kept together via Unicode word joiner U+2060).
 * - Full-row dark-glass option cards (`>= 52dp`, `14dp` radius, circular `A/B/C/D` badge).
 * - Preserves selected answers across `‹ Prev` / `Next ›` (`Finish ›` on final question).
 * - Mutually exclusive `Empty | Quiz | Result (+ Answer Review)` states with untinted 3D icon.
 * - Guards XP reward strictly once per session (zero repeat farming on retakes).
 */
class AptitudeTestsFragment : Fragment() {

    private var _binding: FragmentAptitudeTestsBinding? = null
    private val binding get() = _binding!!

    private var questions: List<AptitudeQuestion> = emptyList()
    private var selectedAnswers: IntArray = IntArray(0)
    private var qIdx: Int = 0
    private var showingResult: Boolean = false
    private var xpAwardedThisSession: Boolean = false
    private var lastRunXpGranted: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAptitudeTestsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackAptitude,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollAptitudeTests) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, minBottomPx + navBottom)
            insets
        }

        // Round the slim 4dp progress fill bar
        binding.aptitudeProgressFill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(Color.parseColor("#38BDF8"))
        }

        questions = Stage4Repository.aptitudeQuestions
        if (selectedAnswers.size != questions.size) {
            selectedAnswers = IntArray(questions.size) { -1 }
        }

        binding.btnAptitudePrev.setOnClickListener {
            if (qIdx > 0) {
                Haptics.nav(it, dragging = false)
                qIdx--
                renderCurrentState()
            }
        }
        binding.btnAptitudeNext.setOnClickListener {
            if (questions.isEmpty()) return@setOnClickListener
            val currentPick = selectedAnswers.getOrElse(qIdx) { -1 }
            if (currentPick == -1) return@setOnClickListener
            Haptics.confirm(it)
            if (qIdx == questions.lastIndex) {
                finishQuiz()
            } else {
                qIdx++
                renderCurrentState()
            }
        }
        binding.btnRetakeAptitude.setOnClickListener {
            Haptics.confirm(it)
            qIdx = 0
            selectedAnswers = IntArray(questions.size) { -1 }
            showingResult = false
            lastRunXpGranted = 0
            renderCurrentState()
            binding.scrollAptitudeTests.scrollTo(0, 0)
        }
        binding.btnDoneAptitude.setOnClickListener {
            Haptics.nav(it, dragging = false)
            parentFragmentManager.popBackStack()
        }

        renderCurrentState()
    }

    private fun finishQuiz() {
        val correctCount = questions.indices.count { i ->
            selectedAnswers[i] == questions[i].correctIndex
        }
        val xp = correctCount * XP_PER_CORRECT
        val coins = if (correctCount > 0) COINS_FOR_PASS else 0
        if (!xpAwardedThisSession && xp > 0) {
            xpAwardedThisSession = true
            lastRunXpGranted = xp
            SessionRepository.awardXpAndCoins(xp, coins)
        } else {
            lastRunXpGranted = 0
        }
        showingResult = true
        renderCurrentState()
        binding.scrollAptitudeTests.scrollTo(0, 0)
    }

    private fun renderCurrentState() {
        val b = _binding ?: return
        val isEmpty = questions.isEmpty()

        b.aptitudeEmptyCard.visibility = if (isEmpty) View.VISIBLE else View.GONE
        b.aptitudeQuizCard.visibility = if (!isEmpty && !showingResult) View.VISIBLE else View.GONE
        b.aptitudeResultGroup.visibility = if (!isEmpty && showingResult) View.VISIBLE else View.GONE
        b.aptitudeProgressTrack.visibility = if (!isEmpty && !showingResult) View.VISIBLE else View.GONE

        if (isEmpty) {
            b.tvAptitudeCountPill.visibility = View.GONE
            return
        }

        if (showingResult) {
            b.tvAptitudeCountPill.visibility = View.GONE
            renderResultSummary()
            return
        }

        val total = questions.size
        val q = questions[qIdx]
        val currentPick = selectedAnswers[qIdx]

        // Top-bar real counter pill (calm neutral slate, zero yellow)
        b.tvAptitudeCountPill.text = "${qIdx + 1} / $total"
        b.tvAptitudeCountPill.visibility = View.VISIBLE

        // Slim 4dp real progress bar
        updateProgressBar(qIdx + 1, total)

        b.tvAptitudeCategory.text = q.category.trim().uppercase()
        b.tvAptitudeQuestion.text = preventUnitBreak(q.question)

        // Prev button visibility
        b.btnAptitudePrev.visibility = if (qIdx > 0) View.VISIBLE else View.INVISIBLE
        b.btnAptitudePrev.isEnabled = qIdx > 0

        // Next / Finish CTA state
        b.btnAptitudeNext.text = if (qIdx == questions.lastIndex) "Finish  ›" else "Next  ›"
        updateNextButtonState(currentPick != -1)

        // Full-row dark-glass option cards
        renderOptionCards(q, currentPick)
    }

    private fun updateProgressBar(step: Int, total: Int) {
        val b = _binding ?: return
        val fraction = if (total <= 0) 0f else (step.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        b.aptitudeProgressTrack.post {
            val fill = _binding?.aptitudeProgressFill ?: return@post
            val trackW = _binding?.aptitudeProgressTrack?.width ?: return@post
            val targetW = (trackW * fraction).roundToInt()
            val lp = fill.layoutParams
            lp.width = targetW
            fill.layoutParams = lp
        }
    }

    private fun updateNextButtonState(enabled: Boolean) {
        val b = _binding ?: return
        b.btnAptitudeNext.isEnabled = enabled
        b.btnAptitudeNext.isClickable = enabled
        if (enabled) {
            b.btnAptitudeNext.setBackgroundResource(R.drawable.bg_s4_cta_white)
            b.btnAptitudeNext.setTextColor(Color.parseColor("#090D16"))
        } else {
            b.btnAptitudeNext.setBackgroundResource(R.drawable.bg_s4_btn_disabled)
            b.btnAptitudeNext.setTextColor(Color.parseColor("#9994A3B8"))
        }
    }

    private fun renderOptionCards(q: AptitudeQuestion, selectedIdx: Int) {
        val b = _binding ?: return
        val container = b.aptitudeOptionsContainer
        container.removeAllViews()

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val minH = (52 * density).toInt()
        val gapPx = (10 * density).toInt()
        val badgeSize = (28 * density).toInt()
        val hPad = (14 * density).toInt()
        val vPad = (12 * density).toInt()

        q.options.forEachIndexed { idx, optText ->
            val isSelected = idx == selectedIdx
            val letter = ('A' + idx).toString()

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = minH
                setBackgroundResource(
                    if (isSelected) R.drawable.bg_s4_option_selected
                    else R.drawable.bg_s4_option_unselected
                )
                setPadding(hPad, vPad, hPad, vPad)
                isClickable = true
                isFocusable = true
                foreground = ResourcesCompat.getDrawable(resources, DesignR.drawable.glass_press, ctx.theme)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < q.options.lastIndex) bottomMargin = gapPx
                }
                setOnClickListener {
                    if (selectedAnswers[qIdx] != idx) {
                        Haptics.nav(it, dragging = false)
                        selectedAnswers[qIdx] = idx
                        renderOptionCards(q, idx)
                        updateNextButtonState(true)
                    }
                }
            }

            val badgeBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (isSelected) Color.parseColor("#38BDF8") else Color.parseColor("#14FFFFFF"))
            }
            val badge = TextView(ctx).apply {
                text = letter
                textSize = 12.5f
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isSelected) Color.parseColor("#090D16") else Color.parseColor("#94A3B8"))
                background = badgeBg
                layoutParams = LinearLayout.LayoutParams(badgeSize, badgeSize).apply {
                    marginEnd = (12 * density).toInt()
                }
            }

            val label = TextView(ctx).apply {
                text = preventUnitBreak(optText)
                textSize = 14.5f
                typeface = bodyFont ?: Typeface.DEFAULT
                if (isSelected) setTypeface(displayFont ?: Typeface.DEFAULT_BOLD, Typeface.BOLD)
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#E2E8F0"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            row.addView(badge)
            row.addView(label)
            container.addView(row)
        }
    }

    private fun renderResultSummary() {
        val b = _binding ?: return
        val total = questions.size
        val correctCount = questions.indices.count { i ->
            selectedAnswers[i] == questions[i].correctIndex
        }
        val accuracy = if (total == 0) 0 else ((correctCount * 100f) / total).roundToInt()

        b.tvResultFraction.text = "$correctCount / $total"
        b.tvResultAccuracy.text = "$accuracy% accuracy"

        if (lastRunXpGranted > 0) {
            b.tvResultXpBadge.text = "+$lastRunXpGranted XP"
            b.tvResultXpBadge.visibility = View.VISIBLE
        } else {
            b.tvResultXpBadge.visibility = View.GONE
        }

        // Answer Review List
        val container = b.aptitudeReviewContainer
        container.removeAllViews()
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)

        questions.forEachIndexed { i, q ->
            val pickedIdx = selectedAnswers[i]
            val isCorrect = pickedIdx == q.correctIndex
            val pickedText = q.options.getOrNull(pickedIdx) ?: "Skipped"
            val rightText = q.options.getOrNull(q.correctIndex).orEmpty()

            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_s4_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (i < questions.lastIndex) bottomMargin = (10 * density).toInt()
                }
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(TextView(ctx).apply {
                text = "Q${i + 1}  ${q.category.trim().uppercase()}"
                textSize = 11f
                letterSpacing = 0.07f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#94A3B8"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(ctx).apply {
                text = if (isCorrect) "Correct" else "Incorrect"
                textSize = 11f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isCorrect) "#22C55E" else "#EF4444"))
                setBackgroundResource(
                    if (isCorrect) R.drawable.bg_s4_option_correct
                    else R.drawable.bg_s4_option_wrong
                )
                setPadding((10 * density).toInt(), (3 * density).toInt(), (10 * density).toInt(), (3 * density).toInt())
            })
            card.addView(topRow)

            card.addView(TextView(ctx).apply {
                text = preventUnitBreak(q.question)
                textSize = 14f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
            })

            card.addView(TextView(ctx).apply {
                text = "Your answer: ${preventUnitBreak(pickedText)}"
                textSize = 13f
                typeface = bodyFont ?: Typeface.DEFAULT
                setTextColor(Color.parseColor(if (isCorrect) "#22C55E" else "#EF4444"))
            })

            if (!isCorrect && rightText.isNotEmpty()) {
                card.addView(TextView(ctx).apply {
                    text = "Correct answer: ${preventUnitBreak(rightText)}"
                    textSize = 13f
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#22C55E"))
                    setPadding(0, (4 * density).toInt(), 0, 0)
                })
            }

            container.addView(card)
        }
    }

    /**
     * Prevents awkward line breaks inside unit ratios like `km/hr?` without mutating model strings.
     */
    private fun preventUnitBreak(raw: String): String =
        raw.replace(Regex("([A-Za-z]+)/([A-Za-z]+)"), "$1\u2060/\u2060$2")

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val XP_PER_CORRECT = 25
        private const val COINS_FOR_PASS = 15
    }
}
