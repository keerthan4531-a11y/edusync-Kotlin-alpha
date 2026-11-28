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
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.databinding.FragmentReadingBinding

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
        val difficulty = Stage1Difficulty.valueOf(diffName)
        challenge = Stage1Repository.readingChallengeFor(difficulty)

        binding.btnBackReading.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.tvPassageTitle.text = "${challenge.title} (${difficulty.label})"
        binding.tvPassageBody.text = challenge.passage

        binding.btnReadyQuestions.setOnClickListener { showQuestions() }
        binding.btnSubmitReading.setOnClickListener { gradeReading() }

        startTimer(difficulty.readingSeconds)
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
    }

    private fun gradeReading() {
        var correctCount = 0
        challenge.questions.forEach { q ->
            if (selectedAnswers[q.id] == q.correctIndex) correctCount++
        }
        val total = challenge.questions.size
        val scorePct = (correctCount * 100) / total
        val xp = 30 + (correctCount * 20)
        Stage1Repository.recordStage1Completion(challenge.difficulty, xp, 15)

        binding.tvReadingResult.visibility = View.VISIBLE
        binding.tvReadingResult.text = "Score: $correctCount/$total ($scorePct%) • Earned +$xp XP & +15 Coins!"
        binding.btnSubmitReading.isEnabled = false
        GlassToast.show(requireContext(), "+$xp XP earned!")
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
