package com.edusync.feature.stage1.vocabulary

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage1.databinding.FragmentVocabularyBinding

/**
 * Unified 2x2 Vocabulary Hub: Daily Word | Word List | Flashcards | Quiz.
 * Replaces duplicate headers, detached Flashcards pill, and 3-tab segmented bar.
 */
class VocabularyFragment : Fragment() {

    private var _binding: FragmentVocabularyBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentVocabularyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackVocab)

        val destinations = listOf(
            binding.cardVocabDaily to { DailyWordFragment() },
            binding.cardVocabList to { WordListFragment() },
            binding.cardVocabFlashcards to { FlashcardsFragment() },
            binding.cardVocabQuiz to { VocabQuizFragment() }
        )
        destinations.forEach { (card, factory) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val target = factory()
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, target)
                    .addToBackStack(target::class.java.simpleName)
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
