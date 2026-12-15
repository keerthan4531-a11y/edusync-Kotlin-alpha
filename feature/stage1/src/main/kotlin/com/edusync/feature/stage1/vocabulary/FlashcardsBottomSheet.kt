package com.edusync.feature.stage1.vocabulary

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.VocabWord
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.BottomSheetFlashcardsBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class FlashcardsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetFlashcardsBinding? = null
    private val binding get() = _binding!!

    private lateinit var speech: Stage1SpeechHelper
    private var filterMode = "all"
    private var currentIndex = 0
    private var isFlipped = false
    private var filteredWords: List<VocabWord> = emptyList()

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetFlashcardsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { _binding != null && isAdded }
        speech = Stage1SpeechHelper(requireContext())

        binding.filterAll.setOnClickListener { setFilter("all") }
        binding.filterFlagged.setOnClickListener { setFilter("flagged") }
        binding.filterUnlearned.setOnClickListener { setFilter("unlearned") }
        binding.filterLearned.setOnClickListener { setFilter("learned") }

        val advanceNext: () -> Unit = {
            if (filteredWords.isNotEmpty()) {
                isFlipped = false
                currentIndex = (currentIndex + 1) % filteredWords.size
                renderCurrentCard()
            }
        }

        val markGotItAndAdvance: (View) -> Unit = { anchor ->
            val word = filteredWords.getOrNull(currentIndex)
            if (word != null) {
                Haptics.confirm(anchor)
                ConfettiBurstView.trigger(anchor)
                Stage1Repository.updateWordMastery(word.id, correctIncrement = true)
                isFlipped = false
                if (filteredWords.isNotEmpty()) {
                    currentIndex = (currentIndex + 1) % filteredWords.size
                }
                renderCurrentCard()
                UiMotionKit.animateBadgePop(binding.flashcardSurface)
            }
        }

        binding.flashcardSurface.setOnClickListener { card ->
            Haptics.nav(card, dragging = false)
            UiMotionKit.flipCard3D(card) {
                isFlipped = !isFlipped
                renderCurrentCard()
            }
        }

        UiMotionKit.attachSwipeCardGesture(
            card = binding.flashcardSurface,
            onSwipeLeft = { advanceNext() },
            onSwipeRight = { markGotItAndAdvance(binding.flashcardSurface) }
        )

        binding.btnCardPrev.setOnClickListener {
            if (filteredWords.isNotEmpty()) {
                Haptics.nav(it, dragging = false)
                isFlipped = false
                currentIndex = (currentIndex - 1 + filteredWords.size) % filteredWords.size
                renderCurrentCard()
                UiMotionKit.animateBadgePop(binding.flashcardSurface)
            }
        }

        binding.btnCardNext.setOnClickListener {
            Haptics.nav(it, dragging = false)
            advanceNext()
            UiMotionKit.animateBadgePop(binding.flashcardSurface)
        }

        binding.btnCardSpeak.setOnClickListener {
            filteredWords.getOrNull(currentIndex)?.let { speech.speak(it.word) }
        }

        binding.btnCardFlag.setOnClickListener {
            val word = filteredWords.getOrNull(currentIndex) ?: return@setOnClickListener
            Stage1Repository.updateWordMastery(word.id, flagged = !word.flagged)
            GlassToast.show(requireContext(), if (!word.flagged) "Flagged" else "Unflagged")
        }

        binding.btnCardGotIt.setOnClickListener {
            markGotItAndAdvance(it)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.vocabWords.collect { allWords ->
                    applyFilter(allWords)
                }
            }
        }
    }

    private fun setFilter(mode: String) {
        filterMode = mode
        currentIndex = 0
        isFlipped = false

        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.filterAll to "all",
            binding.filterFlagged to "flagged",
            binding.filterUnlearned to "unlearned",
            binding.filterLearned to "learned"
        ).forEach { (view, key) ->
            val selected = key == mode
            view.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            view.setTextColor(if (selected) onInverse else onSurface)
        }
        applyFilter(Stage1Repository.vocabWords.value)
    }

    private fun applyFilter(allWords: List<VocabWord>) {
        filteredWords = when (filterMode) {
            "flagged" -> allWords.filter { it.flagged }
            "unlearned" -> allWords.filter {
                val mastery = it.correct.toFloat() / maxOf(it.seen, 1)
                mastery < 0.75f
            }
            "learned" -> allWords.filter {
                val mastery = it.correct.toFloat() / maxOf(it.seen, 1)
                mastery >= 0.75f && it.seen > 0
            }
            else -> allWords
        }
        if (currentIndex >= filteredWords.size) currentIndex = 0
        renderCurrentCard()
    }

    private fun renderCurrentCard() {
        val word = filteredWords.getOrNull(currentIndex)
        if (word == null) {
            binding.tvFlashcardCount.text = "0 / 0"
            binding.tvCardMain.text = "No cards in this filter"
            binding.tvCardSub.text = "Try switching filter"
            return
        }
        binding.tvFlashcardCount.text = "${currentIndex + 1} / ${filteredWords.size}"
        if (!isFlipped) {
            binding.tvCardMain.text = word.word
            binding.tvCardSub.text = "Tap to 3D flip  •  Swipe → Got It"
        } else {
            binding.tvCardMain.text = word.meaning
            binding.tvCardSub.text = "Tamil: ${word.tamil}\n\"${word.example}\""
        }
    }

    override fun onDestroyView() {
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
