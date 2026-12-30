package com.edusync.feature.stage1.reading

import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.databinding.FragmentReadingHubBinding

/**
 * Clean Reading difficulty selection hub opened when tapping "Reading" in Stage 1.
 * Strictly waits for the user to choose Easy, Normal, or Hard before generating any passage.
 */
class ReadingHubFragment : Fragment() {

    private var _binding: FragmentReadingHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReadingHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackReadingHub)

        val density = resources.displayMetrics.density
        val radius = 12f * density
        val strokeColor = if (ThemeManager.isLightNeumorphism(requireContext())) 0x240B1220 else 0x26FFFFFF
        listOf(binding.ivReadEasy, binding.ivReadNormal, binding.ivReadHard).forEach { iv ->
            iv.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, radius)
                }
            }
            iv.clipToOutline = true
            iv.foreground = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(0x00000000)
                setStroke((0.85f * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }

        val options = listOf(
            binding.cardReadingEasy to Stage1Difficulty.EASY,
            binding.cardReadingNormal to Stage1Difficulty.MEDIUM,
            binding.cardReadingHard to Stage1Difficulty.HARD
        )
        options.forEach { (card, difficulty) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, ReadingFragment.newInstance(difficulty))
                    .addToBackStack("reading_${difficulty.name}")
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
