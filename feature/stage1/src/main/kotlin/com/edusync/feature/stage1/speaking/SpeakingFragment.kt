package com.edusync.feature.stage1.speaking

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentSpeakingBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SpeakingFragment : Fragment() {

    private var _binding: FragmentSpeakingBinding? = null
    private val binding get() = _binding!!

    private lateinit var speech: Stage1SpeechHelper
    private var mode = "speak_it"
    private var currentDifficulty = Stage1Difficulty.MEDIUM
    private var targetSentence = Stage1Repository.speakingSentences.first()
    private var isRevealing = false

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            if (spoken.isNotEmpty()) {
                binding.etSpokenText.setText(spoken)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSpeakingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        speech = Stage1SpeechHelper(requireContext())

        binding.btnBackSpeaking.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.tabSpeakIt.setOnClickListener { pickDifficulty("speak_it", "Speak It") }
        binding.tabListenSpeak.setOnClickListener { pickDifficulty("shadowing", "Listen & Speak") }
        binding.tabPracticeSpeak.setOnClickListener { pickDifficulty("practice", "Practice Speaking") }

        binding.btnSpeakListenModel.setOnClickListener {
            binding.speakingWaveform.setActive(true)
            viewLifecycleOwner.lifecycleScope.launch {
                delay(3200L)
                _binding?.speakingWaveform?.setActive(false)
            }
            speech.speak(targetSentence)
            if (mode == "shadowing") startWordByWordReveal()
        }

        binding.btnSpeakMic.setOnClickListener {
            binding.speakingWaveform.setActive(true)
            PageMotionBlueprint.startMicPulseRing(binding.btnSpeakMic)
            viewLifecycleOwner.lifecycleScope.launch {
                delay(4000L)
                _binding?.let { b ->
                    b.speakingWaveform.setActive(false)
                    PageMotionBlueprint.stopPulse(b.btnSpeakMic)
                }
            }
            if (mode == "shadowing") startWordByWordReveal()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak clearly in English")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
                binding.speakingWaveform.setActive(false)
                PageMotionBlueprint.stopPulse(binding.btnSpeakMic)
                GlassToast.show(requireContext(), "Mic unavailable — type your text below")
            }
        }

        binding.btnSubmitSpeaking.setOnClickListener { evaluateSpeech() }
        selectMode("speak_it", Stage1Difficulty.MEDIUM)
    }

    private fun pickDifficulty(nextMode: String, title: String) {
        val picker = DifficultyPickerBottomSheet.newInstance(title)
        picker.onSelect = { diff -> selectMode(nextMode, diff) }
        picker.show(parentFragmentManager, "diff_speak_$nextMode")
    }

    private fun selectMode(nextMode: String, difficulty: Stage1Difficulty) {
        mode = nextMode
        currentDifficulty = difficulty
        isRevealing = false
        val ctx = requireContext()
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabSpeakIt to "speak_it",
            binding.tabListenSpeak to "shadowing",
            binding.tabPracticeSpeak to "practice"
        ).forEach { (tab, key) ->
            val selected = key == mode
            tab.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else android.R.color.transparent
            )
            tab.setTextColor(if (selected) onInverse else secondary)
        }

        binding.tvSpeakTarget.text = "[${difficulty.label}] Generating AI speaking prompt..."
        binding.etSpokenText.text?.clear()
        binding.tvSpeakingResult.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val generated = Stage1AiHarness.generateSpeakingSentence(nextMode, difficulty)
            if (_binding == null || mode != nextMode) return@launch
            targetSentence = generated
            binding.tvSpeakTarget.text = if (mode == "shadowing") {
                "[${difficulty.label}] Tap Listen or Speak Now to reveal text word-by-word..."
            } else {
                "[${difficulty.label}] $targetSentence"
            }
        }
    }

    private fun startWordByWordReveal() {
        if (isRevealing) return
        isRevealing = true
        val words = targetSentence.split(" ")
        viewLifecycleOwner.lifecycleScope.launch {
            val sb = StringBuilder()
            for (word in words) {
                if (_binding == null) break
                if (sb.isNotEmpty()) sb.append(" ")
                sb.append(word)
                binding.tvSpeakTarget.text = sb.toString()
                delay(220L)
            }
            isRevealing = false
        }
    }

    private fun evaluateSpeech() {
        val spoken = binding.etSpokenText.text?.toString()?.trim().orEmpty()
        if (spoken.isEmpty()) {
            GlassToast.show(requireContext(), "Speak or type something first")
            return
        }

        binding.tvSpeakingResult.visibility = View.VISIBLE
        binding.tvSpeakingResult.text = "Analyzing speech & preparing English + தமிழ் feedback..."
        val accentColor = ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.edusync_accent)
        viewLifecycleOwner.lifecycleScope.launch {
            val evaluation = Stage1AiHarness.evaluateSpeaking(mode, targetSentence, spoken)
            if (_binding == null) return@launch
            Stage1Repository.recordStage1Completion(currentDifficulty, 30, 10)
            binding.tvSpeakingResult.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                "$evaluation\n\n(+30 XP & +10 Coins earned!)",
                accentColor
            )
            PageMotionBlueprint.animateRightPop(binding.tvSpeakingResult, binding.btnSubmitSpeaking)
            GlassToast.show(requireContext(), "+30 XP earned!")
        }
    }

    override fun onDestroyView() {
        _binding?.btnSpeakMic?.let { PageMotionBlueprint.stopPulse(it) }
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
