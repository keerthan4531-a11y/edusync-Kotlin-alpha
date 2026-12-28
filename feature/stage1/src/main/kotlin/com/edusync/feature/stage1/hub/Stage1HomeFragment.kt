package com.edusync.feature.stage1.hub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.feature.stage1.aichat.AiConvoFragment
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.databinding.FragmentStage1HomeBinding
import com.edusync.feature.stage1.listening.ListeningHubFragment
import com.edusync.feature.stage1.reading.ReadingHubFragment
import com.edusync.feature.stage1.speaking.SpeakingHubFragment
import com.edusync.feature.stage1.vocabulary.VocabularyFragment
import com.edusync.feature.stage1.writing.WritingHubFragment

class Stage1HomeFragment : Fragment() {

    private var _binding: FragmentStage1HomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage1HomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.stage1FluencyRing.setStrokeWidthDp(6.5f)
        binding.stage1FluencyRing.setShowTipDot(false)
        binding.stage1FluencyRing.setProgressPercent(76, animate = true)

        val baseBottomPx = (140 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.updatePadding(bottom = baseBottomPx + nav)
            insets
        }

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackFromStage1)
        binding.btnHeroAiConvo.setOnClickListener { openModule(AiConvoFragment()) }

        binding.cardListening.setOnClickListener { openModule(ListeningHubFragment()) }
        binding.cardReading.setOnClickListener { openModule(ReadingHubFragment()) }
        binding.cardWriting.setOnClickListener { openModule(WritingHubFragment()) }
        binding.cardSpeaking.setOnClickListener { openModule(SpeakingHubFragment()) }
        binding.cardVocabulary.setOnClickListener { openModule(VocabularyFragment()) }
        binding.cardAiConvo.setOnClickListener { openModule(AiConvoFragment()) }
    }

    private fun openModule(fragment: Fragment) {
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
