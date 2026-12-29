package com.edusync.feature.stage1.aichat

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.AudioWaveformView
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.voice.EduSyncSpeechSession
import com.edusync.core.designsystem.voice.SpeechErrorHelper
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.Stage1ChatMessage
import com.edusync.core.model.UserRole
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentAiConvoBinding
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Clean, distraction-free AI English Coach chat screen:
 * - Single unified top bar (< | AI English Coach | Reset icon lifted via TopBarActionsController)
 * - Centered fresh-session empty state with wrapping quick-prompt chips (zero clipping!)
 * - Distinct User (#38BDF8 tint) and AI Coach (dark glass) bubbles with Listen/Copy/Typing/Retry
 * - Spacious composer with expanding input + circular Mic/Stop & Send arrow icons
 * - Smooth keyboard & floating bottom nav clearance (zero double IME padding)
 */
class AiConvoFragment : Fragment() {

    private var _binding: FragmentAiConvoBinding? = null
    private val binding get() = _binding!!

    private var speech: Stage1SpeechHelper? = null
    private var speechSession: EduSyncSpeechSession? = null
    private var isListening = false
    private var isSending = false
    private var activeSpeakingId: String? = null
    private val failedMessageIds = mutableSetOf<String>()
    private var micPulseAnim: ObjectAnimator? = null
    private var confirmDialog: Dialog? = null
    private var userScrolledUp = false
    private var baseInputText = ""

    private val adapter = ChatMessageAdapter(
        onListenClick = { msg -> toggleSpeakMessage(msg) },
        onCopyClick = { msg -> copyMessage(msg.content) },
        onRetryClick = { msg -> retryMessage(msg) }
    )

    private val recordAudioLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (_binding == null || !isAdded) return@registerForActivityResult
        if (granted) {
            binding.tvChatMicNotice.visibility = View.GONE
            startVoiceInput()
        } else {
            binding.tvChatMicNotice.text = "Microphone permission denied — tap to open permissions or type below."
            binding.tvChatMicNotice.visibility = View.VISIBLE
            binding.tvChatMicNotice.setOnClickListener {
                context?.let { c -> SpeechErrorHelper.openAppPermissionSettings(c) }
            }
        }
    }

    private val speechFallbackLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (_binding == null || !isAdded) return@registerForActivityResult
        applyListeningUi(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                binding.tvChatMicNotice.visibility = View.GONE
                val combined = if (baseInputText.isEmpty()) text else "$baseInputText $text"
                binding.etChatMessage.setText(combined)
                binding.etChatMessage.setSelection(combined.length)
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

        // Dynamic top/bottom clearance without double-applying IME padding
        // (MainActivity already sets fragmentContainer.paddingBottom = ime.bottom when keyboard opens)
        val d = resources.displayMetrics.density
        val titleH = resources.getDimensionPixelSize(DesignR.dimen.mobile_title_bar_height)
        val navH = resources.getDimensionPixelSize(DesignR.dimen.meetube_nav_height)
        val navBottom = resources.getDimensionPixelSize(DesignR.dimen.meetube_nav_bottom_margin)
        ViewCompat.setOnApplyWindowInsetsListener(binding.aiConvoRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardOpen = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom
            val topPad = bars.top + titleH + (8 * d).toInt()
            val bottomPad = if (keyboardOpen) {
                (10 * d).toInt()
            } else {
                bars.bottom + navH + navBottom + (12 * d).toInt()
            }
            v.updatePadding(top = topPad, bottom = bottomPad)
            insets
        }

        // Style circular Send button
        binding.btnSendChat.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#38BDF8"))
        }

        // Setup TTS helper for AI Coach Listen button
        speech = Stage1SpeechHelper(requireContext()).apply {
            setOnPlaybackStateListener { playing ->
                if (!playing && _binding != null) {
                    activeSpeakingId = null
                    adapter.submitList(Stage1Repository.chatMessages.value, null, failedMessageIds)
                }
            }
        }

        // Reset / New Chat icon (lifted into unified global top bar by TopBarActionsController)
        binding.btnClearChat.setOnClickListener {
            if (isSending) return@setOnClickListener
            if (!hasUserMessages(Stage1Repository.chatMessages.value)) return@setOnClickListener
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }

        // Bottom-anchored RecyclerView + scroll-to-bottom floating chip
        val lm = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        binding.rvChatMessages.apply {
            layoutManager = lm
            adapter = this@AiConvoFragment.adapter
            itemAnimator = null
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val canScrollDown = rv.canScrollVertically(1)
                    userScrolledUp = canScrollDown
                    _binding?.btnScrollToBottom?.visibility =
                        if (canScrollDown && rv.visibility == View.VISIBLE) View.VISIBLE else View.GONE
                }
            })
        }

        binding.btnScrollToBottom.setOnClickListener {
            val count = adapter.itemCount
            if (count > 0) {
                binding.rvChatMessages.smoothScrollToPosition(count - 1)
            }
        }

        renderWrappingStarters()

        binding.etChatMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding != null) updateSendButtonState()
            }
        })
        updateSendButtonState()

        binding.btnChatMic.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (isListening) {
                stopVoiceInput()
            } else {
                requestPermissionAndListen()
            }
        }

        binding.btnSendChat.setOnClickListener {
            if (isSending) return@setOnClickListener
            val text = binding.etChatMessage.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return@setOnClickListener
            Haptics.confirm(it)
            if (isListening) stopVoiceInput()
            binding.etChatMessage.text?.clear()
            sendMessage(text)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage1Repository.chatMessages.collect { list ->
                    val showLiveChat = hasUserMessages(list)
                    binding.aiEmptyState.visibility = if (showLiveChat) View.GONE else View.VISIBLE
                    binding.rvChatMessages.visibility = if (showLiveChat) View.VISIBLE else View.GONE
                    binding.btnClearChat.alpha = if (showLiveChat && !isSending) 1f else 0.35f
                    binding.btnClearChat.isEnabled = showLiveChat && !isSending

                    adapter.submitList(list, activeSpeakingId, failedMessageIds)
                    if (showLiveChat && !userScrolledUp && list.isNotEmpty()) {
                        binding.rvChatMessages.post {
                            _binding?.rvChatMessages?.scrollToPosition(list.size - 1)
                        }
                    }
                    if (!showLiveChat) {
                        binding.btnScrollToBottom.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun hasUserMessages(list: List<Stage1ChatMessage>): Boolean =
        list.any { it.isUser }

    private fun renderWrappingStarters() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val starters = listOf(
            "Correct my English grammar",
            "Teach me new vocabulary",
            "Help me speak fluently",
            "Let's have a conversation",
            "Help me with pronunciation"
        )

        val wrap = binding.quickStartersWrap
        wrap.removeAllViews()

        val maxRowWidthPx = (resources.displayMetrics.widthPixels - (56 * d).toInt()).coerceAtLeast((220 * d).toInt())
        var currentRow = newStarterRow()
        var currentRowWidth = 0
        val gap = (8 * d).toInt()

        starters.forEach { label ->
            val pill = TextView(ctx).apply {
                text = label
                textSize = 13f
                typeface = displayFont
                setTextColor(Color.parseColor("#E2E8F0"))
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                isClickable = true
                isFocusable = true
                setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    sendMessage(label)
                }
            }
            pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val chipWidth = pill.measuredWidth + gap

            if (currentRow.childCount > 0 && currentRowWidth + chipWidth > maxRowWidthPx) {
                wrap.addView(currentRow)
                currentRow = newStarterRow()
                currentRowWidth = 0
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (4 * d).toInt()
                marginEnd = (4 * d).toInt()
            }
            pill.layoutParams = lp
            currentRow.addView(pill)
            currentRowWidth += chipWidth
        }
        if (currentRow.childCount > 0) {
            wrap.addView(currentRow)
        }
    }

    private fun newStarterRow(): LinearLayout = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (8 * resources.displayMetrics.density).toInt() }
    }

    private fun updateSendButtonState() {
        val hasText = binding.etChatMessage.text?.toString()?.trim().orEmpty().isNotEmpty()
        val enabled = hasText && !isSending
        binding.btnSendChat.isEnabled = enabled
        binding.btnSendChat.alpha = if (enabled) 1f else 0.35f
    }

    private fun sendMessage(prompt: String, retryFromId: String? = null) {
        if (isSending) return
        isSending = true
        updateSendButtonState()
        userScrolledUp = false

        val contextualPrompt = Stage1AiHarness.buildConvoPrompt(Stage1Repository.chatMessages.value, prompt)
        val userMsgId = if (retryFromId != null) {
            failedMessageIds.remove(retryFromId)
            retryFromId
        } else {
            Stage1Repository.appendChatMessage(isUser = true, content = prompt)
        }
        val aiMsgId = Stage1Repository.appendChatMessage(isUser = false, content = "Thinking...")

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
                if (res.message.isBlank()) {
                    throw IllegalStateException("Empty reply")
                }
                Stage1Repository.updateChatMessage(aiMsgId, res.message)
            } catch (_: Throwable) {
                failedMessageIds.add(userMsgId)
                Stage1Repository.updateChatMessage(aiMsgId, "Couldn't reach the coach right now. Tap Retry on your message to try again.")
            } finally {
                isSending = false
                if (_binding != null) {
                    updateSendButtonState()
                    val showLiveChat = hasUserMessages(Stage1Repository.chatMessages.value)
                    binding.btnClearChat.alpha = if (showLiveChat) 1f else 0.35f
                    binding.btnClearChat.isEnabled = showLiveChat
                    adapter.submitList(Stage1Repository.chatMessages.value, activeSpeakingId, failedMessageIds)
                }
            }
        }
    }

    private fun retryMessage(failedUserMsg: Stage1ChatMessage) {
        if (isSending) return
        sendMessage(failedUserMsg.content, retryFromId = failedUserMsg.id)
    }

    private fun toggleSpeakMessage(msg: Stage1ChatMessage) {
        val engine = speech ?: return
        if (activeSpeakingId == msg.id) {
            activeSpeakingId = null
            engine.stop()
            adapter.submitList(Stage1Repository.chatMessages.value, null, failedMessageIds)
            return
        }
        activeSpeakingId = msg.id
        adapter.submitList(Stage1Repository.chatMessages.value, activeSpeakingId, failedMessageIds)
        if (!engine.isReady) {
            engine.setOnReadyListener {
                if (_binding != null && activeSpeakingId == msg.id) {
                    engine.speak(msg.content)
                }
            }
        } else {
            engine.speak(msg.content)
        }
    }

    private fun copyMessage(text: String) {
        val ctx = context ?: return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("AI Coach", text))
        GlassToast.show(ctx, "Copied")
    }

    private fun requestPermissionAndListen() {
        val ctx = context ?: return
        val hasPerm = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startVoiceInput()
        } else {
            recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceInput() {
        val ctx = context ?: return
        val wasSpeaking = activeSpeakingId != null
        speech?.stop()
        activeSpeakingId = null

        // Hide soft keyboard cleanly before activating the microphone
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(binding.etChatMessage.windowToken, 0)
        binding.etChatMessage.clearFocus()

        baseInputText = binding.etChatMessage.text?.toString()?.trim().orEmpty()

        if (speechSession == null) {
            speechSession = EduSyncSpeechSession(object : EduSyncSpeechSession.Callbacks {
                override fun onListeningStarted() {
                    if (_binding != null && isAdded) {
                        binding.tvListeningStatus.text = "Listening... tap stop when done"
                        applyListeningUi(true)
                    }
                }

                override fun onTranscribing() {
                    if (_binding != null && isAdded) {
                        binding.tvListeningStatus.text = "Processing speech..."
                        binding.chatMicWaveform.setWaveMode(AudioWaveformView.WaveMode.LOADING)
                    }
                }

                override fun onRmsChanged(rmsDb: Float) {
                    if (_binding != null && isListening) {
                        binding.chatMicWaveform.setLiveAmplitude(rmsDb)
                    }
                }

                override fun onPartialResult(text: String) {
                    if (_binding != null && isAdded) {
                        val combined = if (baseInputText.isEmpty()) text else "$baseInputText $text"
                        binding.etChatMessage.setText(combined)
                        binding.etChatMessage.setSelection(combined.length)
                    }
                }

                override fun onFinalResult(text: String) {
                    if (_binding == null || !isAdded) return
                    applyListeningUi(false)
                    binding.tvChatMicNotice.visibility = View.GONE
                    val combined = if (baseInputText.isEmpty()) text else "$baseInputText $text"
                    binding.etChatMessage.setText(combined)
                    binding.etChatMessage.setSelection(combined.length)
                }

                override fun onError(message: String, isPermissionError: Boolean) {
                    if (_binding == null || !isAdded) return
                    applyListeningUi(false)
                    binding.tvChatMicNotice.text = message
                    binding.tvChatMicNotice.visibility = View.VISIBLE
                    if (isPermissionError) {
                        binding.tvChatMicNotice.setOnClickListener {
                            context?.let { c -> SpeechErrorHelper.openAppPermissionSettings(c) }
                        }
                    } else {
                        binding.tvChatMicNotice.setOnClickListener(null)
                    }
                }

                override fun onFallbackToSystemPrompt() {
                    launchSystemSpeechFallback()
                }
            })
        }
        val langTag = if (VoicePreferences.getLanguageSetting(ctx) == VoicePreferences.LANG_TAMIL) {
            VoicePreferences.LANG_TAMIL
        } else {
            "en-IN"
        }
        speechSession?.start(
            context = ctx,
            languageOverride = langTag,
            prompt = "Speak in English...",
            settleDelayMs = if (wasSpeaking) 280L else 180L
        )
    }

    private fun launchSystemSpeechFallback() {
        val ctx = context ?: return
        val langTag = if (VoicePreferences.getLanguageSetting(ctx) == VoicePreferences.LANG_TAMIL) {
            VoicePreferences.LANG_TAMIL
        } else {
            "en-IN"
        }
        val intent = SpeechErrorHelper.buildRecognizeIntent(ctx, "Speak in English...", langTag)
        try {
            speechFallbackLauncher.launch(intent)
        } catch (_: Exception) {
            applyListeningUi(false)
            binding.tvChatMicNotice.text = "Voice input unavailable — please type below."
            binding.tvChatMicNotice.visibility = View.VISIBLE
        }
    }

    private fun stopVoiceInput() {
        val session = speechSession
        if (session == null) {
            applyListeningUi(false)
            return
        }
        session.stop()
    }

    private fun applyListeningUi(active: Boolean) {
        isListening = active
        val b = _binding ?: return
        micPulseAnim?.cancel()
        micPulseAnim = null

        if (active) {
            b.tvChatMicNotice.visibility = View.GONE
            b.listeningStatusBar.visibility = View.VISIBLE
            b.chatMicWaveform.setWaveMode(AudioWaveformView.WaveMode.PLAYING)
            b.btnChatMic.setImageResource(DesignR.drawable.ic_stop_rounded)
            b.btnChatMic.setColorFilter(Color.WHITE)
            b.btnChatMic.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#DC2626"))
            }
            micPulseAnim = ObjectAnimator.ofFloat(b.btnChatMic, View.ALPHA, 1f, 0.65f).apply {
                duration = 600L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        } else {
            b.btnChatMic.alpha = 1f
            b.listeningStatusBar.visibility = View.GONE
            b.chatMicWaveform.setWaveMode(AudioWaveformView.WaveMode.IDLE)
            b.btnChatMic.setImageResource(DesignR.drawable.ic_mic_vec)
            b.btnChatMic.setColorFilter(Color.parseColor("#E2E8F0"))
            b.btnChatMic.setBackgroundResource(DesignR.drawable.bg_glass_pill)
        }
    }

    private fun showResetConfirmDialog() {
        val ctx = context ?: return
        confirmDialog?.dismiss()
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val wrap = FrameLayout(ctx).apply {
            setPadding((22 * d).toInt(), (18 * d).toInt(), (22 * d).toInt(), (18 * d).toInt())
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((22 * d).toInt(), (22 * d).toInt(), (22 * d).toInt(), (22 * d).toInt())
        }
        box.addView(TextView(ctx).apply {
            text = "Start a new session?"
            textSize = 18f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(ctx).apply {
            text = "Your current chat history will be cleared."
            textSize = 13f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(0, (8 * d).toInt(), 0, (18 * d).toInt())
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Clear"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                Haptics.confirm(it)
                speech?.stop()
                activeSpeakingId = null
                failedMessageIds.clear()
                Stage1Repository.clearChat()
                dialog.dismiss()
            }
        })
        box.addView(row)
        wrap.addView(box)

        dialog.setContentView(wrap)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }
        confirmDialog = dialog
        dialog.show()
    }

    private fun releaseRecognizer() {
        speechSession?.cancel()
    }

    override fun onStop() {
        if (isListening) {
            releaseRecognizer()
            applyListeningUi(false)
        }
        speech?.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        micPulseAnim?.cancel()
        micPulseAnim = null
        confirmDialog?.dismiss()
        confirmDialog = null
        releaseRecognizer()
        speech?.release()
        speech = null
        super.onDestroyView()
        _binding = null
    }
}
