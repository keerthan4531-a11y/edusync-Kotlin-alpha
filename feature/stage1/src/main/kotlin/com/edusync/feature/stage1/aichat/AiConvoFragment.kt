package com.edusync.feature.stage1.aichat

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentAiConvoBinding
import kotlinx.coroutines.launch

class AiConvoFragment : Fragment() {

    private var _binding: FragmentAiConvoBinding? = null
    private val binding get() = _binding!!

    private val adapter = ChatMessageAdapter()
    private var isSending = false

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && _binding != null) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (text.isNotEmpty()) {
                binding.etChatMessage.setText(text)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiConvoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackAiConvo)
        binding.btnClearChat.setOnClickListener {
            if (!isSending) {
                Stage1Repository.clearChat()
                GlassToast.show(requireContext(), "Conversation cleared")
            }
        }

        binding.rvChatMessages.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@AiConvoFragment.adapter
        }

        renderQuickStarters()

        binding.btnChatMic.setOnClickListener {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in English...")
            }
            try {
                micLauncher.launch(intent)
            } catch (_: Exception) {
                GlassToast.show(requireContext(), "Voice input unavailable on this device")
            }
        }

        binding.btnSendChat.setOnClickListener {
            if (isSending) {
                GlassToast.show(requireContext(), "Wait for the current reply...")
                return@setOnClickListener
            }
            val text = binding.etChatMessage.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                binding.etChatMessage.text?.clear()
                sendMessage(text)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.chatMessages.collect { list ->
                    adapter.submitList(list)
                    if (list.isNotEmpty()) {
                        binding.rvChatMessages.scrollToPosition(list.size - 1)
                    }
                }
            }
        }
    }

    private fun renderQuickStarters() {
        val starters = listOf(
            "Correct my English grammar",
            "Teach me new vocabulary",
            "Let's have a conversation",
            "Help me with pronunciation"
        )
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)

        binding.quickStartersRow.removeAllViews()
        starters.forEach { text ->
            val pill = TextView(ctx).apply {
                this.text = text
                textSize = 12f
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener { sendMessage(text) }
            }
            binding.quickStartersRow.addView(pill)
        }
        binding.quickStartersRow.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.quickStartersRow)
                GlassRimHelper.applyToTree(binding.quickStartersRow)
            }
        }
    }

    private fun sendMessage(prompt: String) {
        if (isSending) return
        isSending = true
        binding.btnSendChat.isEnabled = false
        val contextualPrompt = Stage1AiHarness.buildConvoPrompt(Stage1Repository.chatMessages.value, prompt)
        Stage1Repository.appendChatMessage(isUser = true, content = prompt)
        val aiMsgId = Stage1Repository.appendChatMessage(isUser = false, content = "Thinking...")
        binding.tvAiTyping.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val res = AiServiceLocator.gateway.generateStream(
                    AiRequest(
                        stage = "stage-1",
                        feature = AiFeature.CHAT,
                        role = UserRole.STUDENT,
                        prompt = contextualPrompt,
                        systemContext = Stage1AiHarness.CHAT_SYSTEM_PROMPT
                    )
                ) { live ->
                    Stage1Repository.updateChatMessage(aiMsgId, live)
                }
                Stage1Repository.updateChatMessage(aiMsgId, res.message)
            } finally {
                isSending = false
                _binding?.tvAiTyping?.visibility = View.GONE
                _binding?.btnSendChat?.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
