package com.edusync.feature.stage4.aptitude

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.stage4.databinding.FragmentAptitudeTestsBinding

class AptitudeTestsFragment : Fragment() {

    private var _binding: FragmentAptitudeTestsBinding? = null
    private val binding get() = _binding!!

    private var qIdx = 0
    private var correctCount = 0
    private var rewardedThisSession = false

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

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackAptitude)
        renderQuestion()
    }

    private fun renderQuestion() {
        val list = Stage4Repository.aptitudeQuestions
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.aptitudeCard.removeAllViews()
        if (qIdx >= list.size) {
            binding.tvAptitudeScore.text = "Done"
            val xp = correctCount * 25
            val coins = if (correctCount > 0) 15 else 0
            if (!rewardedThisSession && xp > 0) {
                rewardedThisSession = true
                SessionRepository.awardXpAndCoins(xp, coins)
            }
            binding.aptitudeCard.addView(TextView(ctx).apply {
                text = "Aptitude Complete!\nScore: $correctCount / ${list.size} (+$xp XP)"
                textSize = 16.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            binding.aptitudeCard.addView(Button(ctx).apply {
                text = "Retake Test"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * density).toInt() }
                setOnClickListener {
                    qIdx = 0
                    correctCount = 0
                    rewardedThisSession = false
                    renderQuestion()
                }
            })
            return
        }

        val q = list[qIdx]
        binding.tvAptitudeScore.text = "${qIdx + 1} / ${list.size}"
        binding.aptitudeCard.addView(TextView(ctx).apply {
            text = q.category
            textSize = 11.5f
            setTextColor(secondary)
        })
        binding.aptitudeCard.addView(TextView(ctx).apply {
            text = q.question
            textSize = 15.5f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, (4 * density).toInt(), 0, (10 * density).toInt())
        })

        var picked = -1
        val rg = RadioGroup(ctx)
        q.options.forEachIndexed { idx, opt ->
            rg.addView(RadioButton(ctx).apply {
                text = opt
                setTextColor(onSurface)
                setOnClickListener { picked = idx }
            })
        }
        binding.aptitudeCard.addView(rg)
        binding.aptitudeCard.addView(Button(ctx).apply {
            text = if (qIdx == list.lastIndex) "Finish Test" else "Next →"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * density).toInt() }
            setOnClickListener {
                if (picked == -1) {
                    GlassToast.show(ctx, "Select an option")
                    return@setOnClickListener
                }
                if (picked == q.correctIndex) correctCount++
                qIdx++
                renderQuestion()
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
