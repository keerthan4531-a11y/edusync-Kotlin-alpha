package com.edusync.feature.stage4.interview

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage4.databinding.FragmentMockInterviewBinding
import kotlinx.coroutines.launch

class MockInterviewFragment : Fragment() {

    private var _binding: FragmentMockInterviewBinding? = null
    private val binding get() = _binding!!
    private var qIdx = 0

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && _binding != null) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotEmpty()) binding.etInterviewAnswer.setText(spoken)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMockInterviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackInterview.setOnClickListener { parentFragmentManager.popBackStack() }
        val bindQuestion = {
            val total = Stage4Repository.mockInterviewQuestions.size
            binding.tvInterviewQuestion.text =
                "Q${qIdx + 1}/$total: ${Stage4Repository.mockInterviewQuestions[qIdx]}\n(Tap for next question)"
        }
        bindQuestion()
        binding.tvInterviewQuestion.setOnClickListener {
            qIdx = (qIdx + 1) % Stage4Repository.mockInterviewQuestions.size
            binding.etInterviewAnswer.text?.clear()
            bindQuestion()
        }

        binding.btnInterviewMic.setOnClickListener {
            binding.interviewWaveform.setActive(true)
            PageMotionBlueprint.startMicPulseRing(binding.btnInterviewMic)
            viewLifecycleOwner.lifecycleScope.launch {
                kotlinx.coroutines.delay(4000L)
                _binding?.let { b ->
                    b.interviewWaveform.setActive(false)
                    PageMotionBlueprint.stopPulse(b.btnInterviewMic)
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            }
            try {
                micLauncher.launch(intent)
            } catch (_: Exception) {
                binding.interviewWaveform.setActive(false)
                PageMotionBlueprint.stopPulse(binding.btnInterviewMic)
                GlassToast.show(requireContext(), "Voice unavailable — type your answer")
            }
        }

        binding.btnSubmitInterview.setOnClickListener {
            val answer = binding.etInterviewAnswer.text?.toString()?.trim().orEmpty()
            if (answer.isEmpty()) {
                PageMotionBlueprint.animateWrongShake(binding.etInterviewAnswer)
                GlassToast.show(requireContext(), "Provide an answer first")
                return@setOnClickListener
            }
            binding.btnSubmitInterview.isEnabled = false
            binding.tvInterviewFeedback.text = "AI Feedback: Evaluating your STAR response..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.generate(
                    AiRequest("stage-4", AiFeature.MOCK_INTERVIEW, UserRole.STUDENT, answer)
                )
                if (_binding == null) return@launch
                binding.btnSubmitInterview.isEnabled = true
                binding.tvInterviewFeedback.text = "AI Feedback: ${res.message}"
                PageMotionBlueprint.animateChatBubblePopIn(binding.tvInterviewFeedback)
            }
        }
    }

    override fun onDestroyView() {
        _binding?.btnInterviewMic?.let { PageMotionBlueprint.stopPulse(it) }
        super.onDestroyView()
        _binding = null
    }
}
