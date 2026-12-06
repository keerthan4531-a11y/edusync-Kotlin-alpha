package com.edusync.feature.stage2.quest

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
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.model.QuestWorld
import com.edusync.feature.stage2.databinding.FragmentCodeQuestBinding
import kotlinx.coroutines.launch

class CodeQuestFragment : Fragment() {

    private var _binding: FragmentCodeQuestBinding? = null
    private val binding get() = _binding!!

    private var selectedWorld: QuestWorld = Stage2Repository.questWorlds.first()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeQuestBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackQuest.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnRunQuest.setOnClickListener {
            val code = binding.etQuestCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                if (_binding == null) return@launch
                binding.tvQuestOutput.text = "Execution: ${res.statusText}"
                val passed = code.isNotBlank() && !res.statusText.contains("error", ignoreCase = true) &&
                    !res.statusText.contains("fail", ignoreCase = true)
                if (passed) {
                    binding.tvQuestOutput.setTextColor(
                        ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.stage_3_color)
                    )
                    PageMotionBlueprint.animateRightPop(binding.tvQuestOutput, binding.btnRunQuest)
                } else {
                    binding.tvQuestOutput.setTextColor(
                        ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.color_danger_action)
                    )
                    PageMotionBlueprint.animateWrongShake(binding.tvQuestOutput)
                }
            }
        }

        renderWorldPills()
        bindWorld()
    }

    private fun renderWorldPills() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.questWorldPills.removeAllViews()
        Stage2Repository.questWorlds.forEach { w ->
            val selected = w.id == selectedWorld.id
            val pill = TextView(ctx).apply {
                text = "Lv ${w.level}: ${w.name}"
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    selectedWorld = w
                    renderWorldPills()
                    bindWorld()
                }
            }
            binding.questWorldPills.addView(pill)
        }
    }

    private fun bindWorld() {
        val mission = selectedWorld.missions.firstOrNull() ?: return
        binding.tvMissionTitle.text = "${mission.title} (+${mission.rewardXp} XP)"
        binding.tvMissionStory.text = "${mission.story}\n\nTask: ${mission.task}"
        binding.etQuestCode.setText(mission.initialCode)
        binding.tvQuestOutput.text = "Status: Ready"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
