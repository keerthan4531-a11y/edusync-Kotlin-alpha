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
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.UserRole
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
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
            speech.speak(targetSentence)
            if (mode == "shadowing") startWordByWordReveal()
        }

        binding.btnSpeakMic.setOnClickListener {
            if (mode == "shadowing") startWordByWordReveal()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak clearly in English")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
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
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabSpeakIt to "speak_it",
            binding.tabListenSpeak to "shadowing",
            binding.tabPracticeSpeak to "practice"
        ).forEach { (tab, key) ->
            val selected = key == mode
            tab.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            tab.setTextColor(if (selected) onInverse else onSurface)
        }

        targetSentence = when (mode) {
            "speak_it" -> Stage1Repository.speakingSentences[0]
            "shadowing" -> Stage1Repository.speakingSentences[1]
            else -> "Introduce yourself and describe your favorite technical project in 3 sentences."
        }
        binding.tvSpeakTarget.text = if (mode == "shadowing") {
            "[${difficulty.label}] Tap Listen or Speak Now to reveal text word-by-word..."
        } else {
            "[${difficulty.label}] $targetSentence"
        }
        binding.etSpokenText.text?.clear()
        binding.tvSpeakingResult.visibility = View.GONE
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

        if (mode == "practice") {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-1", AiFeature.SPEAKING_GRADE, UserRole.STUDENT, spoken)
                )
                binding.tvSpeakingResult.visibility = View.VISIBLE
                binding.tvSpeakingResult.text = "AI Evaluation: ${res.message}"
            }
            return
        }

        val targetWords = targetSentence.lowercase().replace(Regex("[^a-z0-9 ]"), "").split(" ").filter { it.isNotBlank() }
        val spokenWords = spoken.lowercase().replace(Regex("[^a-z0-9 ]"), "").split(" ").filter { it.isNotBlank() }.toSet()
        val matched = targetWords.count { it in spokenWords }
        val accuracy = if (targetWords.isEmpty()) 0 else (matched * 100) / targetWords.size
        val xp = 20 + (accuracy / 5)
        Stage1Repository.recordStage1Completion(currentDifficulty, xp, 10)

        binding.tvSpeakingResult.visibility = View.VISIBLE
        binding.tvSpeakingResult.text = "Accuracy: $accuracy% • Earned +$xp XP & +10 Coins!"
        GlassToast.show(requireContext(), "Accuracy $accuracy% (+$xp XP)")
    }

    override fun onDestroyView() {
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
