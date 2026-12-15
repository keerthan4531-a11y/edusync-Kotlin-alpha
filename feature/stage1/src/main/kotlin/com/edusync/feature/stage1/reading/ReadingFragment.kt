package com.edusync.feature.stage1.reading

import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentReadingBinding
import kotlinx.coroutines.launch

class ReadingFragment : Fragment() {

    private var _binding: FragmentReadingBinding? = null
    private val binding get() = _binding!!

    private var timer: CountDownTimer? = null
    private val selectedAnswers = mutableMapOf<String, Int>()
    private lateinit var challenge: ReadingChallenge

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReadingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val diffName = arguments?.getString(ARG_DIFF) ?: Stage1Difficulty.MEDIUM.name
        val difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)
        challenge = Stage1Repository.readingChallengeFor(difficulty)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackReading)
        binding.tvPassageTitle.text = "Generating AI Passage (${difficulty.label})..."
        binding.tvPassageBody.text = "Creating a fresh comprehension exercise with AI..."
        binding.btnReadyQuestions.isEnabled = false

        binding.btnReadyQuestions.setOnClickListener { showQuestions() }
        binding.btnSubmitReading.setOnClickListener { gradeReading() }

        viewLifecycleOwner.lifecycleScope.launch {
            val generated = Stage1AiHarness.generateReadingChallenge(difficulty)
            if (_binding == null) return@launch
            challenge = generated
            binding.tvPassageTitle.text = "${challenge.title} (${difficulty.label})"
            binding.tvPassageBody.text = challenge.passage
            binding.btnReadyQuestions.isEnabled = true
            startTimer(difficulty.readingSeconds)
        }
    }

    private fun startTimer(seconds: Int) {
        timer?.cancel()
        timer = object : CountDownTimer(seconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                _binding?.tvReadingTimer?.text = "${millisUntilFinished / 1000}s"
            }

            override fun onFinish() {
                if (_binding != null) showQuestions()
            }
        }.start()
    }

    private fun showQuestions() {
        timer?.cancel()
        binding.passageCard.visibility = View.GONE
        binding.tvReadingTimer.text = "Quiz"
        binding.questionsContainer.visibility = View.VISIBLE
        binding.btnSubmitReading.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        binding.questionsContainer.removeAllViews()

        challenge.questions.forEachIndexed { qIdx, q ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = "${qIdx + 1}. ${q.question}"
                textSize = 14.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })

            val rg = RadioGroup(ctx).apply {
                orientation = RadioGroup.VERTICAL
                setPadding(0, (8 * density).toInt(), 0, 0)
            }
            q.options.forEachIndexed { oIdx, opt ->
                val rb = RadioButton(ctx).apply {
                    text = opt
                    textSize = 13.5f
                    setTextColor(onSurface)
                    id = View.generateViewId()
                    setOnClickListener { selectedAnswers[q.id] = oIdx }
                }
                rg.addView(rb)
            }
            card.addView(rg)
            binding.questionsContainer.addView(card)
        }
        binding.questionsContainer.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.questionsContainer)
                GlassRimHelper.applyToTree(binding.questionsContainer)
            }
        }
    }

    private fun gradeReading() {
        var correctCount = 0
        challenge.questions.forEach { q ->
            if (selectedAnswers[q.id] == q.correctIndex) correctCount++
        }
        val total = challenge.questions.size
        val scorePct = (correctCount * 100) / total.coerceAtLeast(1)
        val xp = 30 + (correctCount * 20)
        Stage1Repository.recordStage1Completion(challenge.difficulty, xp, 15)

        binding.tvReadingResult.visibility = View.VISIBLE
        binding.tvReadingResult.text = "Score: $correctCount/$total ($scorePct%) • Earned +$xp XP & +15 Coins!\n\nChecking mistakes with AI (English & தமிழ்)..."
        binding.btnSubmitReading.isEnabled = false
        GlassToast.show(requireContext(), "+$xp XP earned!")

        val accentColor = ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.edusync_accent)
        viewLifecycleOwner.lifecycleScope.launch {
            val explanation = Stage1AiHarness.explainMcqMistakesStream(
                moduleName = "Reading",
                passageOrScript = challenge.passage,
                questions = challenge.questions,
                selectedIndices = selectedAnswers
            ) { live ->
                if (_binding != null) {
                    binding.tvReadingResult.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                        "**Score: $correctCount/$total ($scorePct%)** • +$xp XP\n\n$live",
                        accentColor
                    )
                }
            }
            if (_binding == null) return@launch
            binding.tvReadingResult.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                "**Score: $correctCount/$total ($scorePct%)** • +$xp XP\n\n$explanation",
                accentColor
            )
        }
    }

    override fun onDestroyView() {
        timer?.cancel()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_DIFF = "arg_diff"
        fun newInstance(difficulty: Stage1Difficulty) = ReadingFragment().apply {
            arguments = bundleOf(ARG_DIFF to difficulty.name)
        }
    }
}
