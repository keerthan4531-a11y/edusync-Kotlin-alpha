package com.edusync.feature.stage4.linkedin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.feature.stage4.databinding.FragmentStage4ListBinding
import kotlinx.coroutines.launch

class LinkedInChecklistFragment : Fragment() {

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

        binding.tvStage4ListTitle.text = "LinkedIn Optimization"
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackStage4List)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage4Repository.linkedInItems.collect { items ->
                val ctx = requireContext()
                val density = resources.displayMetrics.density
                val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
                val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
                val green = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color)

                binding.stage4ListContainer.removeAllViews()
                val pct = if (items.isEmpty()) 0 else (items.count { it.checked } * 100) / items.size
                binding.stage4ListContainer.addView(TextView(ctx).apply {
                    text = "Profile Completeness: $pct%"
                    textSize = 14.5f
                    setTextColor(green)
                    setPadding(0, 0, 0, (12 * density).toInt())
                })

                items.forEach { item ->
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                        setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                        alpha = if (item.checked) 0.72f else 1f
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = (8 * density).toInt()
                        }
                        setOnClickListener { Stage4Repository.toggleLinkedInItem(item.id) }
                    }
                    card.addView(TextView(ctx).apply {
                        text = if (item.checked) "${item.title}" else "○ ${item.title}"
                        textSize = 15f
                        setTextColor(if (item.checked) green else onSurface)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    card.addView(TextView(ctx).apply {
                        text = item.tip
                        textSize = 12.5f
                        setTextColor(secondary)
                        setPadding(0, (3 * density).toInt(), 0, 0)
                    })
                    binding.stage4ListContainer.addView(card)
                }
            }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
