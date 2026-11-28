package com.edusync.feature.hod.ai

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
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.UserRole
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodAiBinding
import kotlinx.coroutines.launch

class HodAiFragment : Fragment() {

    private var _binding: FragmentHodAiBinding? = null
    private val binding get() = _binding!!

    private data class ChatEntry(val isUser: Boolean, val text: String)

    private val messages = mutableListOf(
        ChatEntry(
            false,
            "HOD Co-Pilot ready. I can summarize department health, prioritize approvals, or suggest workload actions."
        )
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
        _binding = FragmentHodAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        } else {
            binding.btnBack.visibility = View.GONE
        }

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
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask the HOD Co-Pilot...")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
                GlassToast.show(requireContext(), "Speech recognizer unavailable on device")
            }
        }
    }

    private fun departmentSnapshot(): String {
        val settings = HodRepository.settings
        val faculty = HodRepository.faculty()
        val pending = HodRepository.pendingApprovals()
        val urgent = pending.count { it.priority == ApprovalPriority.URGENT }
        val syllabus = HodRepository.syllabusProgress()
        val resources = HodRepository.resourceStatusCounts()
        return "Department: ${settings.deptName} (${settings.deptCode}), ${settings.academicYear}. " +
            "Faculty: ${faculty.size}, average rating ${String.format("%.1f", HodRepository.averageFacultyRating())}, " +
            "${HodRepository.inactiveFacultyCount()} inactive. Courses: ${HodRepository.courses().size}. " +
            "Pending approvals: ${pending.size} ($urgent urgent). " +
            "Syllabus: ${syllabus.first}/${syllabus.second} topics complete. " +
            "Assets: ${resources.first} available, ${resources.second} in use, ${resources.third} in maintenance."
    }

    private fun renderQuickCommands() {
        val ctx = requireContext()
        binding.quickCommandsContainer.removeAllViews()
        val commands = listOf(
            "Department summary" to "Give me a concise health summary of this department.",
            "Prioritize approvals" to "Rank the pending approvals by urgency and recommend the order to clear them.",
            "Workload balance" to "Identify overloaded faculty and suggest a fair redistribution.",
            "Weekly actions" to "Suggest three concrete actions for the HOD this week."
        )
        commands.forEach { (label, instruction) ->
            binding.quickCommandsContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = false) {
                    sendCommand("${departmentSnapshot()}\n\n$instruction")
                }
            )
        }
    }

    private fun sendCommand(rawPrompt: String) {
        val prompt = if (rawPrompt.contains("Department:")) {
            rawPrompt
        } else {
            "${departmentSnapshot()}\n\n$rawPrompt"
        }
        messages.add(ChatEntry(true, rawPrompt))
        renderMessages()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = AiServiceLocator.gateway.generate(
                    AiRequest(
                        stage = "HOD",
                        feature = AiFeature.HOD_COMMAND,
                        role = UserRole.HOD,
                        prompt = prompt
                    )
                )
                messages.add(ChatEntry(false, response.message))
            } catch (e: Exception) {
                messages.add(
                    ChatEntry(false, "AI gateway is unavailable right now (${e.message ?: "unknown error"}).")
                )
            }
            if (_binding != null) renderMessages()
        }
    }

    private fun renderMessages() {
        val ctx = requireContext()
        binding.chatContainer.removeAllViews()
        messages.forEach { msg ->
            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(
                    if (msg.isUser) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_card
                )
                setPadding(
                    HodUiHelpers.dp(ctx, 14),
                    HodUiHelpers.dp(ctx, 10),
                    HodUiHelpers.dp(ctx, 14),
                    HodUiHelpers.dp(ctx, 10)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = HodUiHelpers.dp(ctx, 8)
                    if (msg.isUser) marginStart = HodUiHelpers.dp(ctx, 48)
                    else marginEnd = HodUiHelpers.dp(ctx, 48)
                }
            }
            bubble.addView(TextView(ctx).apply {
                text = msg.text
                textSize = 13f
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (msg.isUser) DesignR.color.mobile_color_on_inverse_surface
                        else DesignR.color.mobile_color_on_surface
                    )
                )
            })
            binding.chatContainer.addView(bubble)
        }
        binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
