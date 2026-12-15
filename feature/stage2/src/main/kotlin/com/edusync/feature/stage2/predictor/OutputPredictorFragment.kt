package com.edusync.feature.stage2.predictor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.stage2.databinding.FragmentOutputPredictorBinding

class OutputPredictorFragment : Fragment() {

    private var _binding: FragmentOutputPredictorBinding? = null
    private val binding get() = _binding!!

    private var currentIdx = 0
    private var streak = 0
    private var answered = false
    private val rewardedQuestionIds = mutableSetOf<String>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOutputPredictorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackPredictor)
        binding.btnNextPredict.setOnClickListener {
            currentIdx = (currentIdx + 1) % Stage2Repository.outputQuestions.size
            renderQuestion()
        }
        renderQuestion()
    }

    private fun renderQuestion() {
        answered = false
        val q = Stage2Repository.outputQuestions[currentIdx]
        binding.tvCodeSnippet.text = q.codeSnippet
        binding.tvPredictStreak.text = "Streak: $streak"
        binding.tvPredictorFeedback.visibility = View.GONE
        binding.btnNextPredict.visibility = View.GONE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)

        binding.predictorOptions.removeAllViews()
        q.options.forEachIndexed { idx, opt ->
            val btn = Button(ctx).apply {
                text = opt
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (44 * density).toInt()
                ).apply { bottomMargin = (8 * density).toInt() }
                setOnClickListener {
                    if (answered) return@setOnClickListener
                    answered = true
                    if (idx == q.correctIndex) {
                        streak++
                        if (rewardedQuestionIds.add(q.id)) {
                            SessionRepository.awardXpAndCoins(25, 10)
                            GlassToast.show(ctx, "Correct! +25 XP")
                        } else {
                            GlassToast.show(ctx, "Correct!")
                        }
                    } else {
                        streak = 0
                        GlassToast.show(ctx, "Incorrect!")
                    }
                    binding.tvPredictStreak.text = "Streak: $streak"
                    binding.tvPredictorFeedback.visibility = View.VISIBLE
                    binding.tvPredictorFeedback.text = q.explanation
                    binding.btnNextPredict.visibility = View.VISIBLE
                }
            }
            binding.predictorOptions.addView(btn)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
