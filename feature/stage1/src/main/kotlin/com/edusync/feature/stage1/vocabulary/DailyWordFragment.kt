package com.edusync.feature.stage1.vocabulary

import android.graphics.Color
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
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentDailyWordBinding
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Centered Daily Word screen with clear MEANING / TAMIL / EXAMPLE separation,
 * speaker icon with explicit audio states (IDLE / LOADING / PLAYING / ERROR),
 * and smooth Next Word fade/slide transitions.
 */
class DailyWordFragment : Fragment() {

    private enum class AudioState { IDLE, LOADING, PLAYING, ERROR }

    private var _binding: FragmentDailyWordBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var audioState: AudioState = AudioState.IDLE
    private var wordIndex: Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDailyWordBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val baseBottomPx = (132 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollDailyWord) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.updatePadding(bottom = baseBottomPx + nav)
            insets
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackDailyWord.visibility = View.GONE
        } else {
            binding.btnBackDailyWord.visibility = View.VISIBLE
            binding.btnBackDailyWord.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        speech = Stage1SpeechHelper(requireContext()).apply {
            setOnReadyListener {
                if (_binding != null && audioState == AudioState.LOADING) {
                    applyAudioState(AudioState.IDLE)
                }
            }
            setOnPlaybackStateListener { playing ->
                if (_binding != null) {
                    applyAudioState(if (playing) AudioState.PLAYING else AudioState.IDLE)
                }
            }
        }

        PageMotionBlueprint.attachTactileScalePress(binding.btnDailyPronounce)
        PageMotionBlueprint.attachTactileScalePress(binding.btnDailyNextWord)

        binding.btnDailyPronounce.setOnClickListener {
            val words = Stage1Repository.vocabWords.value
            val current = words.getOrNull(wordIndex % words.size.coerceAtLeast(1)) ?: return@setOnClickListener
            val engine = speech ?: return@setOnClickListener
            Haptics.nav(it, dragging = false)
            when (audioState) {
                AudioState.PLAYING -> engine.stop()
                AudioState.LOADING -> Unit
                AudioState.IDLE, AudioState.ERROR -> {
                    binding.tvDailyAudioError.visibility = View.GONE
                    if (!engine.isReady) {
                        applyAudioState(AudioState.LOADING)
                        engine.setOnReadyListener {
                            if (_binding != null) {
                                engine.speak(current.word)
                            }
                        }
                    } else {
                        try {
                            applyAudioState(AudioState.PLAYING)
                            engine.speak(current.word)
                        } catch (_: Exception) {
                            applyAudioState(AudioState.ERROR)
                        }
                    }
                }
            }
        }

        binding.btnDailyNextWord.setOnClickListener {
            speech?.stop()
            applyAudioState(AudioState.IDLE)
            Haptics.nav(it, dragging = false)
            wordIndex += 1
            animateAndBindWord()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.vocabWords.collect { bindWord() }
            }
        }
    }

    private fun applyAudioState(state: AudioState) {
        audioState = state
        val b = _binding ?: return
        when (state) {
            AudioState.IDLE -> {
                b.pbDailyAudioLoading.visibility = View.GONE
                b.ivDailyAudioIcon.visibility = View.VISIBLE
                b.ivDailyAudioIcon.setImageResource(DesignR.drawable.ic_volume_up_rounded)
                b.tvDailyAudioLabel.text = "Pronounce"
                b.tvDailyAudioError.visibility = View.GONE
            }
            AudioState.LOADING -> {
                b.pbDailyAudioLoading.visibility = View.VISIBLE
                b.ivDailyAudioIcon.visibility = View.GONE
                b.tvDailyAudioLabel.text = "Loading..."
                b.tvDailyAudioError.visibility = View.GONE
            }
            AudioState.PLAYING -> {
                b.pbDailyAudioLoading.visibility = View.GONE
                b.ivDailyAudioIcon.visibility = View.VISIBLE
                b.ivDailyAudioIcon.setImageResource(DesignR.drawable.ic_stop_rounded)
                b.tvDailyAudioLabel.text = "Playing..."
                b.tvDailyAudioError.visibility = View.GONE
            }
            AudioState.ERROR -> {
                b.pbDailyAudioLoading.visibility = View.GONE
                b.ivDailyAudioIcon.visibility = View.VISIBLE
                b.ivDailyAudioIcon.setImageResource(DesignR.drawable.ic_volume_up_rounded)
                b.tvDailyAudioLabel.text = "Pronounce"
                b.tvDailyAudioError.visibility = View.VISIBLE
            }
        }
    }

    private fun animateAndBindWord() {
        val card = binding.dailyWordCard
        card.animate().alpha(0f).translationX(-18f).setDuration(110L).withEndAction {
            if (_binding == null) return@withEndAction
            bindWord()
            card.translationX = 18f
            card.animate().alpha(1f).translationX(0f).setDuration(180L).start()
        }.start()
    }

    private fun bindWord() {
        val b = _binding ?: return
        val words = Stage1Repository.vocabWords.value
        if (words.isEmpty()) {
            b.dailyWordCard.visibility = View.GONE
            b.dailyEmptyCard.visibility = View.VISIBLE
            return
        }
        b.dailyWordCard.visibility = View.VISIBLE
        b.dailyEmptyCard.visibility = View.GONE

        val idx = ((wordIndex % words.size) + words.size) % words.size
        val item = words[idx]
        val isDark = ThemeManager.isDarkMode(requireContext())
        val bodyColor = if (isDark) Color.parseColor("#E2E8F0") else ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface)
        val exampleColor = if (isDark) Color.parseColor("#CBD5E1") else ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface_secondary)

        b.tvDailyWordTitle.text = item.word
        b.tvDailyWordCounter.text = "${idx + 1} / ${words.size}"
        b.tvDailyMeaning.setTextColor(bodyColor)
        b.tvDailyMeaning.text = item.meaning

        val tamilClean = item.tamil.trim()
        if (tamilClean.isNotEmpty() && tamilClean != "-") {
            b.dailyTamilGroup.visibility = View.VISIBLE
            b.tvDailyTamil.setTextColor(bodyColor)
            b.tvDailyTamil.text = tamilClean
        } else {
            b.dailyTamilGroup.visibility = View.GONE
        }

        val exampleClean = item.example.trim()
        if (exampleClean.isNotEmpty()) {
            b.dailyExampleGroup.visibility = View.VISIBLE
            b.tvDailyExample.setTextColor(exampleColor)
            b.tvDailyExample.text = "\"$exampleClean\""
        } else {
            b.dailyExampleGroup.visibility = View.GONE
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
