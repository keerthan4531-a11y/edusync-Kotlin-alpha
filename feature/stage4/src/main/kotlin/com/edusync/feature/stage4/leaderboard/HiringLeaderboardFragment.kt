package com.edusync.feature.stage4.leaderboard

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.Stage4Repository
import com.edusync.feature.stage4.databinding.FragmentStage4ListBinding

class HiringLeaderboardFragment : Fragment() {

    private var _binding: FragmentStage4ListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage4ListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvStage4ListTitle.text = "Hiring Leaderboard"
        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackStage4List)

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val gold = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.xp_gold)

        Stage4Repository.hiringLeaderboard.forEach { c ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = "#${c.rank}  ${c.name}"
                textSize = 15f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "${c.department} • ${c.xp} XP"
                textSize = 12.5f
                setTextColor(secondary)
            })
            val tvReady = TextView(ctx).apply {
                text = "${c.readinessPct}% Ready"
                textSize = 13.5f
                setTextColor(gold)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            card.addView(col)
            card.addView(tvReady)
            binding.stage4ListContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
