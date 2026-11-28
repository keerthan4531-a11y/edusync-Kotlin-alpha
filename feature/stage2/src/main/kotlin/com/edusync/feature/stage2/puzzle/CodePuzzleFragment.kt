package com.edusync.feature.stage2.puzzle

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage2Repository
import com.edusync.feature.stage2.databinding.FragmentCodePuzzleBinding
import kotlinx.coroutines.launch

class CodePuzzleFragment : Fragment() {

    private var _binding: FragmentCodePuzzleBinding? = null
    private val binding get() = _binding!!
    private var selectedIdx = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodePuzzleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackPuzzle.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnUnlockPuzzle.setOnClickListener {
            val code = binding.etPuzzleCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                binding.tvPuzzleStatus.text = "Execution: ${res.statusText}"
            }
        }

        renderDoorPills()
        bindPuzzle()
    }

    private fun renderDoorPills() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.puzzleDoorPills.removeAllViews()
        Stage2Repository.puzzleItems.forEachIndexed { idx, p ->
            val selected = idx == selectedIdx
            val pill = TextView(ctx).apply {
                text = "Door #${idx + 1}"
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
                setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    selectedIdx = idx
                    renderDoorPills()
                    bindPuzzle()
                }
            }
            binding.puzzleDoorPills.addView(pill)
        }
    }

    private fun bindPuzzle() {
        val puzzle = Stage2Repository.puzzleItems[selectedIdx]
        binding.tvPuzzleTitle.text = puzzle.doorTitle
        binding.tvPuzzleClues.text = "${puzzle.story}\n\n" + puzzle.clues.joinToString("\n") { "• $it" }
        binding.etPuzzleCode.setText(puzzle.initialCode)
        binding.tvPuzzleStatus.text = "Status: Locked"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
