package com.edusync.feature.stage1.vocabulary

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.VocabWord
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentFlashcardsBinding
import kotlinx.coroutines.launch

/**
 * Full dedicated dark-glass Flashcards screen (replaces opaque grey bottom sheet):
 * - Filters: All | Flagged | Unlearned | Learned
 * - Clean 3D Flip (front: word + single bottom cue; back: MEANING / TAMIL / EXAMPLE)
 * - Swipe right for Got It + high-contrast Got It / Learned state pill
 * - Monochrome speaker icon with live loading/playing state (no music note!)
 */
class FlashcardsFragment : Fragment() {

    private var _binding: FragmentFlashcardsBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var isSpeaking = false
    private var filterMode = "all"
    private var currentIndex = 0
    private var isFlipped = false
    private var filteredWords: List<VocabWord> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFlashcardsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val baseBottomPx = (120 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.flashcardsRoot) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.updatePadding(bottom = baseBottomPx + nav)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackFlashcards.visibility = View.GONE
        } else {
            binding.btnBackFlashcards.visibility = View.VISIBLE
            binding.btnBackFlashcards.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        speech = Stage1SpeechHelper(requireContext()).apply {
            setOnPlaybackStateListener { playing ->
                if (_binding == null) return@setOnPlaybackStateListener
                isSpeaking = playing
                updateSpeakerIcon()
            }
        }

        binding.filterAll.setOnClickListener { setFilter("all") }
        binding.filterFlagged.setOnClickListener { setFilter("flagged") }
        binding.filterUnlearned.setOnClickListener { setFilter("unlearned") }
        binding.filterLearned.setOnClickListener { setFilter("learned") }

        val advanceNext: () -> Unit = {
            if (filteredWords.isNotEmpty()) {
                speech?.stop()
                isFlipped = false
                currentIndex = (currentIndex + 1) % filteredWords.size
                renderCurrentCard()
            }
        }

        val toggleGotIt: (View) -> Unit = { anchor ->
            val word = filteredWords.getOrNull(currentIndex)
            if (word != null) {
                val alreadyLearned = isWordLearned(word)
                Haptics.confirm(anchor)
                if (!alreadyLearned) {
                    ConfettiBurstView.trigger(anchor)
                }
                Stage1Repository.updateWordMastery(word.id, correctIncrement = !alreadyLearned)
                isFlipped = false
                if (!alreadyLearned && filteredWords.size > 1) {
                    currentIndex = (currentIndex + 1) % filteredWords.size
                }
                renderCurrentCard()
                UiMotionKit.animateBadgePop(binding.flashcardSurface)
            }
        }

        binding.flashcardSurface.setOnClickListener { card ->
            if (filteredWords.isEmpty()) return@setOnClickListener
            Haptics.nav(card, dragging = false)
            UiMotionKit.flipCard3D(card) {
                isFlipped = !isFlipped
                renderCardFaces(filteredWords.getOrNull(currentIndex))
            }
        }

        UiMotionKit.attachSwipeCardGesture(
            card = binding.flashcardSurface,
            onSwipeLeft = { advanceNext() },
            onSwipeRight = { toggleGotIt(binding.flashcardSurface) }
        )

        binding.btnCardPrev.setOnClickListener {
            if (filteredWords.isNotEmpty()) {
                speech?.stop()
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
            val word = filteredWords.getOrNull(currentIndex) ?: return@setOnClickListener
            val engine = speech ?: return@setOnClickListener
            Haptics.nav(it, dragging = false)
            if (isSpeaking) {
                engine.stop()
            } else if (!engine.isReady) {
                binding.pbCardAudioLoading.visibility = View.VISIBLE
                binding.ivCardSpeakIcon.visibility = View.GONE
                engine.setOnReadyListener {
                    if (_binding != null) {
                        binding.pbCardAudioLoading.visibility = View.GONE
                        binding.ivCardSpeakIcon.visibility = View.VISIBLE
                        engine.speak(word.word)
                    }
                }
            } else {
                engine.speak(word.word)
            }
        }

        binding.btnCardFlag.setOnClickListener {
            val word = filteredWords.getOrNull(currentIndex) ?: return@setOnClickListener
            val nextFlag = !word.flagged
            Stage1Repository.updateWordMastery(word.id, flagged = nextFlag)
            GlassToast.show(requireContext(), if (nextFlag) "Starred" else "Removed star")
        }

        binding.btnCardGotIt.setOnClickListener { toggleGotIt(it) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.vocabWords.collect { allWords ->
                    applyFilter(allWords)
                }
            }
        }
    }

    private fun isWordLearned(word: VocabWord): Boolean =
        word.seen > 0 && (word.correct.toFloat() / maxOf(word.seen, 1)) >= 0.75f

    private fun setFilter(mode: String) {
        filterMode = mode
        currentIndex = 0
        isFlipped = false
        speech?.stop()

        val ctx = context ?: return
        val onSecondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        listOf(
            binding.filterAll to "all",
            binding.filterFlagged to "flagged",
            binding.filterUnlearned to "unlearned",
            binding.filterLearned to "learned"
        ).forEach { (view, key) ->
            val selected = key == mode
            view.setBackgroundResource(
                if (selected) DesignR.drawable.bg_primary_pill else android.R.color.transparent
            )
            view.setTextColor(if (selected) onInverse else onSecondary)
        }
        applyFilter(Stage1Repository.vocabWords.value)
    }

    private fun applyFilter(allWords: List<VocabWord>) {
        filteredWords = when (filterMode) {
            "flagged" -> allWords.filter { it.flagged }
            "unlearned" -> allWords.filter { !isWordLearned(it) }
            "learned" -> allWords.filter { isWordLearned(it) }
            else -> allWords
        }
        if (currentIndex >= filteredWords.size) currentIndex = 0
        renderCurrentCard()
    }

    private fun renderCurrentCard() {
        val b = _binding ?: return
        val word = filteredWords.getOrNull(currentIndex)
        if (word == null) {
            b.tvFlashcardCount.text = "0 / 0"
            b.flashcardSurface.visibility = View.GONE
            b.flashcardEmptyState.visibility = View.VISIBLE
            b.flashcardActionsRow.alpha = 0.45f
            b.flashcardActionsRow.isEnabled = false
            return
        }
        b.flashcardSurface.visibility = View.VISIBLE
        b.flashcardEmptyState.visibility = View.GONE
        b.flashcardActionsRow.alpha = 1f
        b.flashcardActionsRow.isEnabled = true
        b.tvFlashcardCount.text = "${currentIndex + 1} / ${filteredWords.size}"

        renderCardFaces(word)
        updateStarIcon(word.flagged)
        updateGotItPill(isWordLearned(word))
        updateSpeakerIcon()
    }

    private fun renderCardFaces(word: VocabWord?) {
        val b = _binding ?: return
        if (word == null) return
        val isDark = ThemeManager.isDarkMode(requireContext())
        val bodyColor = if (isDark) Color.parseColor("#E2E8F0") else ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface)
        val exampleColor = if (isDark) Color.parseColor("#CBD5E1") else ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface_secondary)

        if (!isFlipped) {
            b.flashcardFront.visibility = View.VISIBLE
            b.flashcardBack.visibility = View.GONE
            b.tvCardFrontWord.text = word.word
        } else {
            b.flashcardFront.visibility = View.GONE
            b.flashcardBack.visibility = View.VISIBLE
            b.tvCardBackMeaning.setTextColor(bodyColor)
            b.tvCardBackMeaning.text = word.meaning

            val tamilClean = word.tamil.trim()
            if (tamilClean.isNotEmpty() && tamilClean != "-") {
                b.cardBackTamilGroup.visibility = View.VISIBLE
                b.tvCardBackTamil.setTextColor(bodyColor)
                b.tvCardBackTamil.text = tamilClean
            } else {
                b.cardBackTamilGroup.visibility = View.GONE
            }

            val exampleClean = word.example.trim()
            if (exampleClean.isNotEmpty()) {
                b.cardBackExampleGroup.visibility = View.VISIBLE
                b.tvCardBackExample.setTextColor(exampleColor)
                b.tvCardBackExample.text = "\"$exampleClean\""
            } else {
                b.cardBackExampleGroup.visibility = View.GONE
            }
        }
    }

    private fun updateSpeakerIcon() {
        val b = _binding ?: return
        b.pbCardAudioLoading.visibility = View.GONE
        b.ivCardSpeakIcon.visibility = View.VISIBLE
        if (isSpeaking) {
            b.ivCardSpeakIcon.setImageResource(DesignR.drawable.ic_stop_rounded)
            b.ivCardSpeakIcon.setColorFilter(Color.parseColor("#38BDF8"))
        } else {
            b.ivCardSpeakIcon.setImageResource(DesignR.drawable.ic_volume_up_rounded)
            b.ivCardSpeakIcon.setColorFilter(Color.WHITE)
        }
    }

    private fun updateStarIcon(flagged: Boolean) {
        val b = _binding ?: return
        if (flagged) {
            b.ivCardFlagIcon.setImageResource(DesignR.drawable.ic_star_filled_rounded)
            b.ivCardFlagIcon.setColorFilter(Color.parseColor("#F59E0B"))
        } else {
            b.ivCardFlagIcon.setImageResource(DesignR.drawable.ic_star_outline_rounded)
            b.ivCardFlagIcon.setColorFilter(Color.parseColor("#CBD5E1"))
        }
    }

    private fun updateGotItPill(learned: Boolean) {
        val b = _binding ?: return
        val d = resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * d
            if (learned) {
                setColor(Color.parseColor("#2822C55E"))
                setStroke((1.2f * d).toInt(), Color.parseColor("#734ADE80"))
            } else {
                setColor(Color.parseColor("#2B38BDF8"))
                setStroke((1.2f * d).toInt(), Color.parseColor("#8038BDF8"))
            }
        }
        b.btnCardGotIt.background = bg
        if (learned) {
            b.btnCardGotIt.text = "Learned  ✓"
            b.btnCardGotIt.setTextColor(Color.parseColor("#86EFAC"))
        } else {
            b.btnCardGotIt.text = "Got It  ✓"
            b.btnCardGotIt.setTextColor(Color.WHITE)
        }
    }

    override fun onStop() {
        speech?.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        speech?.release()
        speech = null
        super.onDestroyView()
        _binding = null
    }
}
