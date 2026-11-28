package com.edusync.feature.faculty.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyAiBinding
import kotlinx.coroutines.launch

class FacultyAiFragment : Fragment() {

    private var _binding: FragmentFacultyAiBinding? = null
    private val binding get() = _binding!!

    private data class ChatEntry(val isUser: Boolean, val text: String)
    private val messages = mutableListOf(
        ChatEntry(false, "Faculty AI Co-Pilot ready. Tap a quick command or ask about classrooms, submissions, or analytics.")
    )

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                binding.etPrompt.setText(spoken)
                sendCommand(spoken)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        renderQuickCommands()
        renderMessages()

        binding.btnSend.setOnClickListener {
            val text = binding.etPrompt.text.toString().trim()
            if (text.isNotEmpty()) {
                binding.etPrompt.setText("")
                sendCommand(text)
            }
        }

        binding.btnMic.setOnClickListener {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak faculty command...")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
                GlassToast.show(requireContext(), "Speech recognizer unavailable on device")
            }
        }
    }

    private fun renderQuickCommands() {
        val ctx = requireContext()
        binding.quickCommandsContainer.removeAllViews()
        val commands = listOf(
            "Classrooms" to "Summarize my active classrooms and student counts",
            "Submissions" to "List pending assignment submissions to grade",
            "Analytics" to "Analyze class average grades and attendance trends",
            "Daily Tip" to "Give me a teaching productivity tip for today"
        )
        commands.forEach { (label, prompt) ->
            binding.quickCommandsContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = false) {
                    sendCommand(prompt)
                }
            )
        }
    }

    private fun sendCommand(prompt: String) {
        messages.add(ChatEntry(true, prompt))
        renderMessages()

        viewLifecycleOwner.lifecycleScope.launch {
            val response = AiServiceLocator.gateway.generate(
                AiRequest(
                    stage = "Faculty",
                    feature = AiFeature.FACULTY_COMMAND,
                    role = UserRole.FACULTY,
                    prompt = prompt
                )
            )
            messages.add(ChatEntry(false, response.message))
            if (_binding != null) renderMessages()
        }
    }

    private fun renderMessages() {
        val ctx = requireContext()
        binding.chatContainer.removeAllViews()
        messages.forEach { msg ->
            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(if (msg.isUser) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_card)
                setPadding(
                    FacultyUiHelpers.dp(ctx, 14),
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 14),
                    FacultyUiHelpers.dp(ctx, 10)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = FacultyUiHelpers.dp(ctx, 8)
                    if (msg.isUser) marginStart = FacultyUiHelpers.dp(ctx, 48)
                    else marginEnd = FacultyUiHelpers.dp(ctx, 48)
                }
            }
            bubble.addView(TextView(ctx).apply {
                text = msg.text
                textSize = 13f
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (msg.isUser) DesignR.color.mobile_color_on_inverse_surface else DesignR.color.mobile_color_on_surface
                    )
                )
            })
            binding.chatContainer.addView(bubble)
        }
        binding.chatScroll.post {
            binding.chatScroll.fullScroll(View.FOCUS_DOWN)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
