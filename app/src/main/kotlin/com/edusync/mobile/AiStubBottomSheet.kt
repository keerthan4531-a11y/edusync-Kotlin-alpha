package com.edusync.mobile

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.DesignTokens
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.voice.EduSyncVoiceController
import com.edusync.core.designsystem.voice.FloatingOrbTouchHelper
import com.edusync.core.designsystem.voice.OpenAiFmTtsEngine
import com.edusync.core.designsystem.voice.SpeechErrorHelper
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.mobile.agent.EduSyncAiAgent
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.BottomSheetAiBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class AiStubBottomSheet : BottomSheetDialogFragment() {

    private data class ChatAttachment(
        val uri: Uri,
        val name: String,
        val mimeType: String,
        val isImage: Boolean,
        val sizeLabel: String,
        val textPreview: String?
    )

    private data class ChatEntry(
        val isUser: Boolean,
        var text: String,
        var modelLabel: String? = null,
        val attachments: List<ChatAttachment> = emptyList()
    )

    private var _binding: BottomSheetAiBinding? = null
    private val binding get() = _binding!!

    private val messages = mutableListOf<ChatEntry>()
    private val pendingAttachments = mutableListOf<ChatAttachment>()
    private var isExpandedChat = false
    private var hasSuccessfulChat = false
    private var isSending = false
    private var isLiveVoiceMode = false
    private var lastTurnWasVoice = false
    private var lastPartialText = ""
    private var liveRetryCount = 0
    private var voiceErrorIsPermission = false
    private var activeReplyTextView: TextView? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var pulseAnimator: ObjectAnimator? = null

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && _binding != null) {
            hideVoiceErrorBubble()
            startLiveVoiceLoop()
        } else if (_binding != null) {
            showVoiceErrorBubble(
                "Microphone permission not granted — tap here to open app permissions.",
                isPermissionError = true
            )
        }
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && _binding != null) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                val existing = binding.etAiPrompt.text?.toString()?.trim().orEmpty()
                val combined = if (existing.isEmpty()) spoken else "$existing $spoken"
                binding.etAiPrompt.setText(combined)
                binding.etAiPrompt.setSelection(combined.length)
                if (!isSending) {
                    lastTurnWasVoice = true
                    submitInput()
                }
            }
        }
    }

    private val pickImagesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> addPickedAttachments(uris, forceImage = true) }

    private val pickFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> addPickedAttachments(uris, forceImage = false) }

    private val pickAudioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> addPickedAttachments(uris, forceImage = false) }

    override fun onStart() {
        super.onStart()
        @Suppress("DEPRECATION")
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.setBackgroundResource(android.R.color.transparent)
        sheet?.let {
            BottomSheetBehavior.from(it).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
                if (isExpandedChat) {
                    isDraggable = false
                }
            }
        }
        if (isExpandedChat) {
            applyFullScreenWindowBounds()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            ThemeManager.applyAppearanceToTree(view)
        }

        binding.btnCloseAi.setOnClickListener { dismiss() }
        binding.btnBackAi.setOnClickListener { dismiss() }
        binding.btnLiveVoiceMode.setOnClickListener {
            Haptics.nav(it, dragging = false)
            toggleLiveVoiceMode()
        }
        binding.btnLiveVoicePicker.text = "${VoicePreferences.getSelectedVoice(requireContext())} ▾"
        binding.btnLiveVoicePicker.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val ctx = requireContext()
            val voices = OpenAiFmTtsEngine.SUPPORTED_VOICES
            val current = VoicePreferences.getSelectedVoice(ctx)
            GlassOptionPickerBottomSheet.newInstance(
                title = "Choose AI Voice",
                subtitle = "Default: marin • 13 natural OpenAI.fm voices",
                options = voices.map { v ->
                    when {
                        v == current && v == OpenAiFmTtsEngine.DEFAULT_VOICE -> "$v (Active • Default)"
                        v == current -> "$v (Active)"
                        v == OpenAiFmTtsEngine.DEFAULT_VOICE -> "$v (Default)"
                        else -> v
                    }
                }
            ).apply {
                onOptionSelected = { idx, _ ->
                    val chosen = voices.getOrNull(idx)
                    if (chosen != null && _binding != null) {
                        VoicePreferences.setSelectedVoice(ctx, chosen)
                        binding.btnLiveVoicePicker.text = "$chosen ▾"
                        binding.tvLiveVoiceHint.text = "Voice: $chosen • Tap Stop to interrupt"
                        GlassToast.show(ctx, "Voice switched to $chosen")
                    }
                }
            }.show(parentFragmentManager, "live_voice_picker")
        }
        binding.btnLiveVoiceStop.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (EduSyncVoiceController.isSpeaking.value) {
                EduSyncVoiceController.stop()
                if (isLiveVoiceMode) {
                    startListeningInLiveMode()
                }
            } else {
                stopLiveVoiceMode()
            }
        }
        binding.tvVoiceErrorBubble.setOnClickListener {
            val openSettings = voiceErrorIsPermission
            hideVoiceErrorBubble()
            if (openSettings) {
                context?.let { SpeechErrorHelper.openAppPermissionSettings(it) }
            }
        }

        when (SessionRepository.session.value?.role) {
            UserRole.HOD -> {
                binding.tvAiSubtitle.text = "HOD Executive Co-Pilot • Live Dept Context"
                binding.chipPrompt1.text = "Dept Health"
                binding.chipPrompt2.text = "Approvals Queue"
                binding.chipPrompt3.text = "Workload Audit"
                binding.chipPrompt1.setOnClickListener { sendPrompt("Give me a concise executive health summary of the department right now.") }
                binding.chipPrompt2.setOnClickListener { sendPrompt("Prioritize pending approvals by urgency and recommend which to clear first.") }
                binding.chipPrompt3.setOnClickListener { sendPrompt("Audit faculty workload and unassigned courses, and suggest balanced reallocations.") }
            }
            UserRole.FACULTY -> {
                binding.tvAiSubtitle.text = "Faculty Co-Pilot • Live Class Context"
                binding.chipPrompt1.text = "Classrooms"
                binding.chipPrompt2.text = "Pending Grades"
                binding.chipPrompt3.text = "Leave & Roster"
                binding.chipPrompt1.setOnClickListener { sendPrompt("Summarize my active classrooms, join codes, and student counts.") }
                binding.chipPrompt2.setOnClickListener { sendPrompt("Prioritize pending assignment submissions to grade first.") }
                binding.chipPrompt3.setOnClickListener { sendPrompt("Summarize pending student leaves, attendance sessions, and teaching workload.") }
            }
            UserRole.AI_ADMIN -> {
                binding.tvAiSubtitle.text = "AI Admin Control • Live Gateway Telemetry"
                binding.chipPrompt1.text = "Gateway Health"
                binding.chipPrompt2.text = "Routing Audit"
                binding.chipPrompt3.text = "Latency Report"
                binding.chipPrompt1.setOnClickListener { sendPrompt("Give me a concise health summary of active tiers, failures, and guardrails.") }
                binding.chipPrompt2.setOnClickListener { sendPrompt("Audit our Stage 1–4, Faculty, and HOD routing rules and failover priorities.") }
                binding.chipPrompt3.setOnClickListener { sendPrompt("Analyze current P50 and P95 gateway latencies and error bottlenecks.") }
            }
            else -> {
                binding.chipPrompt1.text = "Check Mail"
                binding.chipPrompt2.text = "Accept Invite"
                binding.chipPrompt3.text = "My Progress"
                binding.chipPrompt1.setOnClickListener { sendPrompt("Check my mailbox for any new mail") }
                binding.chipPrompt2.setOnClickListener { sendPrompt("Accept classroom request") }
                binding.chipPrompt3.setOnClickListener { sendPrompt("Check my xp and streak") }
            }
        }

        binding.btnAttach.setOnClickListener {
            Haptics.nav(it, dragging = false)
            toggleAttachmentTray()
        }

        binding.btnAttachImage.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setAttachmentTrayVisible(false)
            pickImagesLauncher.launch(arrayOf("image/*"))
        }

        binding.btnAttachFile.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setAttachmentTrayVisible(false)
            pickFilesLauncher.launch(arrayOf("application/pdf", "text/*", "application/*", "*/*"))
        }

        binding.btnAttachAudio.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setAttachmentTrayVisible(false)
            pickAudioLauncher.launch(arrayOf("audio/*"))
        }

        binding.btnVoice.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setAttachmentTrayVisible(false)
            launchVoiceInput()
        }

        binding.btnSendPrompt.setOnClickListener { submitInput() }
        binding.etAiPrompt.setOnEditorActionListener { _, actionId, event ->
            val isSend = actionId == EditorInfo.IME_ACTION_SEND ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isSend) {
                submitInput()
                true
            } else {
                false
            }
        }
        binding.etAiPrompt.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                setAttachmentTrayVisible(false)
                if (isExpandedChat) scrollToLatest()
            }
        }

        // Keep the latest chat bubble visible cleanly when the soft keyboard resizes the sheet
        binding.svAiReply.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (isExpandedChat && oldBottom > 0 && bottom < oldBottom) {
                scrollToLatest()
            }
        }

        if (arguments?.getBoolean(ARG_START_LIVE_VOICE, false) == true) {
            view.post {
                if (_binding != null && isAdded) {
                    toggleLiveVoiceMode()
                }
            }
        }
    }

    private fun toggleAttachmentTray() {
        val show = binding.attachmentTray.visibility != View.VISIBLE
        setAttachmentTrayVisible(show)
    }

    private fun setAttachmentTrayVisible(visible: Boolean) {
        if (_binding == null) return
        val currentlyVisible = binding.attachmentTray.visibility == View.VISIBLE
        if (currentlyVisible == visible) return
        TransitionManager.beginDelayedTransition(
            binding.aiSheetRoot,
            AutoTransition().setDuration(180L)
        )
        binding.attachmentTray.visibility = if (visible) View.VISIBLE else View.GONE
        binding.btnAttach.animate()
            .rotation(if (visible) 45f else 0f)
            .setDuration(180L)
            .start()
        if (visible) {
            ThemeManager.applyAppearanceToTree(binding.attachmentTray)
            GlassRimHelper.applyToTree(binding.attachmentTray)
            if (isExpandedChat) scrollToLatest()
        }
    }

    private fun launchVoiceInput() {
        val ctx = context ?: return
        val intent = SpeechErrorHelper.buildRecognizeIntent(ctx, "Speak your question for INIXA...")
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            // Fallback to attaching a recorded audio file when offline speech recognizer is absent
            GlassToast.show(ctx, "Live mic unavailable — pick an audio recording")
            pickAudioLauncher.launch(arrayOf("audio/*"))
        }
    }

    private fun addPickedAttachments(uris: List<Uri>, forceImage: Boolean) {
        val ctx = context ?: return
        if (uris.isEmpty()) return
        val cr = ctx.contentResolver
        uris.forEach { uri ->
            val mime = cr.getType(uri).orEmpty()
            var displayName = "attachment"
            var sizeBytes = -1L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = c.getLong(sizeIdx)
                }
            }
            val isImage = forceImage || mime.startsWith("image/")
            val sizeLabel = formatSize(sizeBytes)
            val textPreview = if (!isImage && shouldReadText(mime, displayName)) {
                readTextPreview(uri)
            } else {
                null
            }
            pendingAttachments.add(
                ChatAttachment(
                    uri = uri,
                    name = displayName,
                    mimeType = mime.ifEmpty { if (isImage) "image/*" else "application/octet-stream" },
                    isImage = isImage,
                    sizeLabel = sizeLabel,
                    textPreview = textPreview
                )
            )
        }
        renderPendingAttachments()
    }

    private fun shouldReadText(mime: String, name: String): Boolean {
        if (mime.startsWith("text/") || mime == "application/json") return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("txt", "md", "csv", "json", "kt", "java", "py", "js", "ts", "xml", "html", "sql", "c", "cpp")
    }

    private fun readTextPreview(uri: Uri): String? {
        return try {
            requireContext().contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val maxChars = 5000
                val buffer = CharArray(1024)
                val sb = StringBuilder(minOf(maxChars, 1024))
                var truncated = false
                while (true) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    val remaining = maxChars - sb.length
                    if (read > remaining) {
                        sb.append(buffer, 0, remaining)
                        truncated = true
                        break
                    }
                    sb.append(buffer, 0, read)
                }
                if (truncated) "$sb\n...[truncated]" else sb.toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "File"
        val kb = bytes / 1024.0
        return if (kb < 1024.0) "${kb.toInt().coerceAtLeast(1)} KB"
        else String.format(java.util.Locale.US, "%.1f MB", kb / 1024.0)
    }

    private fun renderPendingAttachments() {
        val ctx = context ?: return
        val container = binding.attachmentsContainer
        container.removeAllViews()
        if (pendingAttachments.isEmpty()) {
            binding.hsAttachments.visibility = View.GONE
            return
        }
        binding.hsAttachments.visibility = View.VISIBLE
        pendingAttachments.forEachIndexed { idx, att ->
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    pendingAttachments.removeAt(idx)
                    renderPendingAttachments()
                }
            }
            if (att.isImage) {
                loadThumbnail(att.uri, dp(20))?.let { bmp ->
                    chip.addView(ImageView(ctx).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                            marginEnd = dp(6)
                        }
                    })
                }
            }
            chip.addView(TextView(ctx).apply {
                val tag = if (att.isImage) "IMG" else if (att.mimeType.startsWith("audio/")) "AUDIO" else "FILE"
                text = "$tag · ${att.name}  ×"
                textSize = 11.5f
                maxLines = 1
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
            })
            ThemeManager.applyAppearanceToTree(chip)
            GlassRimHelper.applyToTree(chip)
            container.addView(chip)
        }
    }

    private fun submitInput() {
        val typed = binding.etAiPrompt.text?.toString()?.trim().orEmpty()
        if (typed.isEmpty() && pendingAttachments.isEmpty()) return
        val displayPrompt = if (typed.isNotEmpty()) {
            typed
        } else {
            val names = pendingAttachments.joinToString(", ") { it.name }
            "Analyze attached: $names"
        }
        sendPrompt(displayPrompt)
    }

    private fun sendPrompt(prompt: String) {
        if (isSending) return
        isSending = true
        setAttachmentTrayVisible(false)

        val attachedCopy = pendingAttachments.toList()
        pendingAttachments.clear()
        renderPendingAttachments()

        expandToFullScreenChat()

        val role = SessionRepository.session.value?.role ?: UserRole.STUDENT
        val accent = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)

        binding.btnSendPrompt.isEnabled = false
        binding.tvAiSubtitle.text = "Thinking..."
        binding.etAiPrompt.text?.clear()

        val promptWithAttachments = buildString {
            appendLine(EduSyncAiAgent.buildLiveContextSnapshot())
            appendLine()
            when (role) {
                UserRole.HOD -> {
                    appendLine(hodDepartmentSnapshot())
                    appendLine()
                }
                UserRole.FACULTY -> {
                    appendLine(FacultyRepository.buildAiSnapshotContext())
                    appendLine()
                }
                UserRole.AI_ADMIN -> {
                    appendLine(AiAdminRepository.buildAiAdminSnapshotContext())
                    appendLine()
                }
                else -> Unit
            }
            if (attachedCopy.isNotEmpty()) {
                appendLine("User attached ${attachedCopy.size} item(s):")
                attachedCopy.forEach { att ->
                    appendLine("- ${att.name} (${att.mimeType}, ${att.sizeLabel})")
                    if (!att.textPreview.isNullOrBlank()) {
                        appendLine("  Excerpt:\n${att.textPreview}")
                    }
                }
                appendLine()
            }
            append(prompt)
        }

        messages.add(ChatEntry(isUser = true, text = prompt, attachments = attachedCopy))
        val aiEntry = ChatEntry(isUser = false, text = "Thinking...")
        messages.add(aiEntry)
        renderChatMessages()
        scrollToLatest()

        val stage = when (role) {
            UserRole.HOD -> "HOD"
            UserRole.FACULTY -> "Faculty"
            UserRole.AI_ADMIN -> "AI Admin"
            else -> "general"
        }
        val feature = when (role) {
            UserRole.HOD -> AiFeature.HOD_COMMAND
            UserRole.FACULTY -> AiFeature.FACULTY_COMMAND
            UserRole.AI_ADMIN -> AiFeature.ADMIN_COMMAND
            else -> AiFeature.CHAT
        }
        val systemContext = when (role) {
            UserRole.HOD -> "You are INIXA HOD Intelligence, an executive academic assistant. Use concise Markdown headings and bulleted key-value lines. Never use Markdown pipe tables or emojis."
            UserRole.FACULTY -> "You are INIXA Faculty Intelligence, an academic teaching assistant with live classroom, submission, attendance, and leave context. Use concise Markdown headings and bulleted key-value lines. Never use Markdown pipe tables or emojis."
            UserRole.AI_ADMIN -> "You are INIXA AI Admin Control Assistant with live gateway tier, routing, latency, and guardrail telemetry. Use concise Markdown headings and bulleted key-value lines. Never use Markdown pipe tables or emojis."
            else -> "You are INIXA Intelligence, EduSync's concise study & career co-pilot. Use clean Markdown headings and bulleted lists. Never use Markdown pipe tables or emojis."
        }

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // First try autonomous in-app Agent actions (Mail check/reply, Classroom invites, Alerts, Voice, Navigation)
                val agentResult = EduSyncAiAgent.tryExecute(
                    context = requireContext(),
                    rawPrompt = prompt,
                    onNavigate = { screen ->
                        parentFragmentManager.setFragmentResult(
                            "edusync_agent_navigate",
                            Bundle().apply { putString("screen", screen) }
                        )
                        dismissAllowingStateLoss()
                    }
                )
                if (agentResult != null) {
                    aiEntry.text = agentResult.replyText
                    aiEntry.modelLabel = agentResult.badgeLabel
                    if (_binding != null && isAdded) {
                        onFirstChatSuccess()
                        binding.btnLiveVoicePicker.text = "${VoicePreferences.getSelectedVoice(requireContext())} ▾"
                        val shouldSpeak = isLiveVoiceMode ||
                            (lastTurnWasVoice && VoicePreferences.isAutoSpeakEnabled(requireContext()))
                        lastTurnWasVoice = false
                        if (shouldSpeak) {
                            EduSyncVoiceController.speak(
                                context = requireContext(),
                                text = agentResult.spokenSummary,
                                onStatusChanged = { st ->
                                    if (_binding != null && isAdded) {
                                        binding.tvLiveVoiceState.text = st
                                        binding.tvAiSubtitle.text = st
                                    }
                                },
                                onFinished = {
                                    if (_binding != null && isAdded) {
                                        binding.tvAiSubtitle.text = "INIXA Live Agent"
                                        if (isLiveVoiceMode && !isSending) {
                                            startListeningInLiveMode()
                                        }
                                    }
                                }
                            )
                        } else {
                            binding.tvAiSubtitle.text = "INIXA Live Agent"
                        }
                    }
                    return@launch
                }

                val res = AiServiceLocator.gateway.generateStream(
                    AiRequest(
                        stage = stage,
                        feature = feature,
                        role = role,
                        prompt = promptWithAttachments,
                        systemContext = systemContext
                    )
                ) { live ->
                    aiEntry.text = live
                    if (_binding != null && isAdded) {
                        activeReplyTextView?.text = MarkdownFormatter.format(live, accent)
                        scrollToLatest()
                    }
                }
                aiEntry.text = res.message
                aiEntry.modelLabel = res.modelLabel
                if (_binding != null && isAdded) {
                    onFirstChatSuccess()
                    val shouldSpeak = isLiveVoiceMode ||
                        (lastTurnWasVoice && VoicePreferences.isAutoSpeakEnabled(requireContext()))
                    lastTurnWasVoice = false
                    if (shouldSpeak) {
                        val ctx = requireContext()
                        binding.tvAiSubtitle.text = "Speaking..."
                        binding.tvLiveVoiceState.text = "Speaking..."
                        EduSyncVoiceController.speak(
                            context = ctx,
                            text = res.message,
                            onStatusChanged = { st ->
                                if (_binding != null && isAdded) {
                                    binding.tvLiveVoiceState.text = st
                                    binding.tvAiSubtitle.text = st
                                }
                            },
                            onFinished = {
                                if (_binding != null && isAdded) {
                                    binding.tvAiSubtitle.text = "Live Multi-Tier Co-Pilot"
                                    if (isLiveVoiceMode && !isSending) {
                                        startListeningInLiveMode()
                                    }
                                }
                            }
                        )
                    } else {
                        binding.tvAiSubtitle.text = "Live Multi-Tier Co-Pilot"
                    }
                }
            } catch (e: Exception) {
                aiEntry.text = "AI gateway is unavailable right now (${e.message ?: "unknown error"})."
                if (_binding != null && isAdded) {
                    binding.tvAiSubtitle.text = "Tap Send to retry"
                }
            } finally {
                isSending = false
                if (_binding != null && isAdded) {
                    binding.btnSendPrompt.isEnabled = true
                    renderChatMessages()
                    scrollToLatest()
                }
            }
        }
    }

    private fun hodDepartmentSnapshot(): String {
        val settings = HodRepository.settings
        val faculty = HodRepository.faculty()
        val courses = HodRepository.courses()
        val unassigned = courses.count { it.faculty.equals("Unassigned", ignoreCase = true) }
        val pending = HodRepository.pendingApprovals()
        val urgent = pending.count { it.priority == ApprovalPriority.URGENT }
        val syllabus = HodRepository.syllabusProgress()
        val resources = HodRepository.resourceStatusCounts()
        return "Department: ${settings.deptName} (${settings.deptCode}), ${settings.academicYear}. " +
            "Faculty: ${faculty.size}, avg rating ${String.format(java.util.Locale.US, "%.1f", HodRepository.averageFacultyRating())}, " +
            "${HodRepository.inactiveFacultyCount()} inactive. Courses: ${courses.size} ($unassigned unassigned). " +
            "Pending approvals: ${pending.size} ($urgent urgent). " +
            "Syllabus: ${syllabus.first}/${syllabus.second} topics complete. " +
            "Assets: ${resources.first} available, ${resources.second} in use, ${resources.third} in maintenance."
    }

    private fun onFirstChatSuccess() {
        if (hasSuccessfulChat || _binding == null) return
        hasSuccessfulChat = true
        TransitionManager.beginDelayedTransition(
            binding.aiSheetRoot,
            AutoTransition().setDuration(180L)
        )
        binding.btnCloseAi.visibility = View.GONE
        binding.btnBackAi.visibility = View.VISIBLE
    }

    private fun expandToFullScreenChat() {
        if (isExpandedChat) return
        isExpandedChat = true

        TransitionManager.beginDelayedTransition(
            binding.aiSheetRoot,
            AutoTransition().setDuration(220L)
        )

        val canvasColor = resolveCanvasColor()
        applyFullScreenWindowBounds(canvasColor)

        binding.aiSheetRoot.apply {
            layoutParams = layoutParams?.apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.MATCH_PARENT
            } ?: ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(canvasColor)
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }

        binding.aiGrabHandle.visibility = View.GONE
        binding.hsQuickPrompts.visibility = View.GONE
        binding.tvAiReply.visibility = View.GONE

        binding.svAiReply.apply {
            background = null
            setPadding(0, dp(4), 0, dp(4))
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = 0
                weight = 1f
                topMargin = dp(10)
            }
        }

        binding.etAiPrompt.hint = "Message INIXA..."
        binding.btnSendPrompt.text = "Send"
    }

    private fun resolveCanvasColor(): Int {
        val ctx = requireContext()
        return when (ThemeManager.getUiStyle(ctx)) {
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> DesignTokens.CeramicLight.CANVAS
            ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens.CANVAS
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> DesignTokens.ObsidianDark.CANVAS
            ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> 0xFF000000.toInt()
            ThemeManager.UiStyle.LIQUID_GLASS -> ContextCompat.getColor(ctx, DesignR.color.mobile_color_background)
        }
    }

    private fun applyFullScreenWindowBounds(canvasColor: Int = resolveCanvasColor()) {
        dialog?.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(canvasColor))
            setDimAmount(0f)
        }
        val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.apply {
            layoutParams = layoutParams?.apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }
            requestLayout()
            BottomSheetBehavior.from(this).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
                isDraggable = false
            }
        }
    }

    private fun renderChatMessages() {
        val ctx = context ?: return
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val container = binding.chatMessagesContainer

        for (i in container.childCount - 1 downTo 0) {
            val child = container.getChildAt(i)
            if (child !== binding.tvAiReply) {
                container.removeViewAt(i)
            }
        }
        activeReplyTextView = null

        messages.forEachIndexed { idx, msg ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                clipToPadding = false
                gravity = if (msg.isUser) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            }

            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(
                    if (msg.isUser) DesignR.drawable.bg_chat_user_bubble else DesignR.drawable.bg_glass_card
                )
                setPadding(dp(15), dp(11), dp(15), dp(11))
                layoutParams = if (msg.isUser) {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = dp(48)
                    }
                } else {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = dp(20)
                    }
                }
            }

            if (!msg.isUser) {
                bubble.addView(TextView(ctx).apply {
                    text = "INIXA"
                    textSize = 10f
                    letterSpacing = 0.08f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accent)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(4)
                    }
                })
            }

            if (msg.attachments.isNotEmpty()) {
                msg.attachments.forEach { att ->
                    if (att.isImage) {
                        loadThumbnail(att.uri, dp(160))?.let { bmp ->
                            bubble.addView(ImageView(ctx).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                layoutParams = LinearLayout.LayoutParams(dp(160), dp(110)).apply {
                                    bottomMargin = dp(6)
                                }
                            })
                        }
                    }
                    bubble.addView(TextView(ctx).apply {
                        text = "[${if (att.isImage) "Image" else "File"}] ${att.name} (${att.sizeLabel})"
                        textSize = 11.5f
                        setTextColor(
                            ContextCompat.getColor(
                                ctx,
                                if (msg.isUser) DesignR.color.mobile_color_on_inverse_surface
                                else DesignR.color.mobile_color_on_surface_secondary
                            )
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            bottomMargin = dp(4)
                        }
                    })
                }
            }

            val messageTv = TextView(ctx).apply {
                text = if (msg.isUser) msg.text else MarkdownFormatter.format(msg.text, accent)
                textSize = 13.5f
                setLineSpacing(0f, 1.24f)
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (msg.isUser) DesignR.color.mobile_color_on_inverse_surface
                        else DesignR.color.mobile_color_on_surface
                    )
                )
            }
            if (!msg.isUser && idx == messages.lastIndex) {
                activeReplyTextView = messageTv
            }
            bubble.addView(messageTv)

            val label = msg.modelLabel
            if (!msg.isUser && msg.text != "Thinking...") {
                val footerRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(8)
                    }
                }
                val speakBtn = TextView(ctx).apply {
                    text = "Speak"
                    textSize = 10.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accent)
                    setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        val bCtx = context ?: return@setOnClickListener
                        if (EduSyncVoiceController.isSpeaking.value) {
                            EduSyncVoiceController.stop()
                            text = "Speak"
                        } else {
                            text = "Stop"
                            EduSyncVoiceController.speak(
                                context = bCtx,
                                text = msg.text,
                                onFinished = {
                                    if (_binding != null && isAdded) {
                                        text = "Speak"
                                    }
                                }
                            )
                        }
                    }
                }
                footerRow.addView(speakBtn)
                if (!label.isNullOrBlank()) {
                    footerRow.addView(TextView(ctx).apply {
                        text = label
                        textSize = 10f
                        setTextColor(
                            ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
                        )
                        setPadding(dp(8), 0, 0, 0)
                    })
                }
                bubble.addView(footerRow)
            }

            row.addView(bubble)
            ThemeManager.applyAppearanceToTree(row)
            GlassRimHelper.applyToTree(row)
            container.addView(row)
        }
    }

    private fun loadThumbnail(uri: Uri, targetPx: Int): Bitmap? {
        return try {
            val cr = context?.contentResolver ?: return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
            val sample = (maxDim / targetPx.coerceAtLeast(1)).coerceAtLeast(1)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: Exception) {
            null
        }
    }

    private fun scrollToLatest() {
        binding.svAiReply.post {
            _binding?.svAiReply?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun toggleLiveVoiceMode() {
        if (isLiveVoiceMode) {
            stopLiveVoiceMode()
            return
        }
        val ctx = context ?: return
        val granted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startLiveVoiceLoop()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startLiveVoiceLoop() {
        if (_binding == null || !isAdded) return
        isLiveVoiceMode = true
        lastTurnWasVoice = true
        lastPartialText = ""
        liveRetryCount = 0
        hideVoiceErrorBubble()
        binding.btnLiveVoiceMode.text = "End Live"
        binding.liveVoiceBar.visibility = View.VISIBLE
        binding.tvLiveVoiceState.text = "Listening..."
        binding.btnLiveVoicePicker.text = "${VoicePreferences.getSelectedVoice(requireContext())} ▾"
        binding.tvLiveVoiceHint.text = "STT: ${VoicePreferences.getActiveSttProviderLabel(requireContext())} • Voice: ${VoicePreferences.getSelectedVoice(requireContext())}"
        binding.tvLiveTranscript.text = ""
        binding.svLiveTranscript.visibility = View.GONE
        startOrbPulse()
        startListeningInLiveMode()
    }

    private fun stopLiveVoiceMode() {
        isLiveVoiceMode = false
        liveRetryCount = 0
        stopOrbPulse()
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Throwable) {
            // Safe cleanup
        }
        speechRecognizer = null
        EduSyncVoiceController.stop()
        if (_binding != null) {
            binding.btnLiveVoiceMode.text = "Live"
            binding.liveVoiceBar.visibility = View.GONE
            binding.svLiveTranscript.visibility = View.GONE
            binding.tvAiSubtitle.text = "Live Multi-Tier Co-Pilot"
        }
    }

    private fun showVoiceErrorBubble(message: String, isPermissionError: Boolean = false) {
        voiceErrorIsPermission = isPermissionError
        val b = _binding ?: return
        b.tvVoiceErrorBubble.text = message
        b.tvVoiceErrorBubble.visibility = View.VISIBLE
    }

    private fun hideVoiceErrorBubble() {
        voiceErrorIsPermission = false
        _binding?.tvVoiceErrorBubble?.visibility = View.GONE
    }

    private fun updateLiveTranscript(text: String) {
        val b = _binding ?: return
        if (text.isBlank()) {
            b.svLiveTranscript.visibility = View.GONE
            return
        }
        b.tvLiveTranscript.text = text
        b.svLiveTranscript.visibility = View.VISIBLE
        b.svLiveTranscript.scrollToBottom()
    }

    private fun startListeningInLiveMode() {
        val ctx = context ?: return
        if (!isLiveVoiceMode || !isAdded) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            stopLiveVoiceMode()
            launchVoiceInput()
            return
        }
        binding.tvLiveVoiceState.text = "Listening..."
        binding.tvAiSubtitle.text = "Listening..."

        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            val sr = SpeechErrorHelper.createSafeSpeechRecognizer(ctx)
            if (sr == null) {
                stopLiveVoiceMode()
                launchVoiceInput()
                return
            }
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (_binding != null && isLiveVoiceMode) {
                        binding.tvLiveVoiceState.text = "Listening..."
                    }
                }
                override fun onBeginningOfSpeech() {
                    if (_binding != null && isLiveVoiceMode) {
                        binding.tvLiveVoiceState.text = "Hearing you..."
                    }
                }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    if (_binding != null && isLiveVoiceMode) {
                        binding.tvLiveVoiceState.text = "Processing..."
                    }
                }
                override fun onError(error: Int) {
                    val safeCtx = context ?: return
                    if (_binding == null || !isAdded) return
                    val outcome = SpeechErrorHelper.handleError(safeCtx, error, lastPartialText)

                    // Preserve any valid partial speech already heard on NO_MATCH / TIMEOUT / NETWORK
                    if (outcome.preservedText.isNotEmpty()) {
                        updateLiveTranscript(outcome.preservedText)
                        binding.etAiPrompt.setText(outcome.preservedText)
                        binding.etAiPrompt.setSelection(outcome.preservedText.length)
                        showVoiceErrorBubble(outcome.message, isPermissionError = false)
                        stopLiveVoiceMode()
                        return
                    }

                    if (outcome.fellBackToFreeCloud) {
                        binding.tvLiveVoiceHint.text = "STT: ${VoicePreferences.getActiveSttProviderLabel(safeCtx)}"
                        showVoiceErrorBubble(outcome.message, isPermissionError = false)
                        stopLiveVoiceMode()
                        return
                    }

                    if (outcome.isPermissionError) {
                        showVoiceErrorBubble(outcome.message, isPermissionError = true)
                        stopLiveVoiceMode()
                        return
                    }

                    if (outcome.shouldTrySystemFallback) {
                        stopLiveVoiceMode()
                        launchVoiceInput()
                        return
                    }

                    if (outcome.shouldRetryInLiveMode && isLiveVoiceMode && !isSending &&
                        !EduSyncVoiceController.isSpeaking.value && liveRetryCount < 2
                    ) {
                        liveRetryCount += 1
                        binding.tvLiveVoiceState.text = "Listening... (retry $liveRetryCount/2)"
                        binding.liveVoiceBar.postDelayed({
                            if (isLiveVoiceMode && !isSending && !EduSyncVoiceController.isSpeaking.value && _binding != null) {
                                startListeningInLiveMode()
                            }
                        }, 600L)
                    } else {
                        showVoiceErrorBubble(outcome.message, isPermissionError = false)
                        stopLiveVoiceMode()
                    }
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .ifBlank { lastPartialText.trim() }
                    lastPartialText = ""
                    liveRetryCount = 0
                    if (spoken.isNotEmpty() && _binding != null && isLiveVoiceMode) {
                        updateLiveTranscript(spoken)
                        lastTurnWasVoice = true
                        binding.etAiPrompt.setText(spoken)
                        binding.etAiPrompt.setSelection(spoken.length)
                        if (!isSending) {
                            submitInput()
                        }
                    } else if (isLiveVoiceMode && !isSending && liveRetryCount < 2) {
                        liveRetryCount += 1
                        binding.liveVoiceBar.postDelayed({
                            if (isLiveVoiceMode && !isSending && _binding != null) {
                                startListeningInLiveMode()
                            }
                        }, 450L)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty() && _binding != null && isLiveVoiceMode) {
                        lastPartialText = partial
                        updateLiveTranscript(partial)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = SpeechErrorHelper.buildRecognizeIntent(ctx)
            binding.liveVoiceBar.postDelayed({
                if (isLiveVoiceMode && !isSending && _binding != null && speechRecognizer === sr) {
                    runCatching { sr.startListening(intent) }.onFailure {
                        stopLiveVoiceMode()
                        launchVoiceInput()
                    }
                }
            }, 220L)
        } catch (_: Throwable) {
            stopLiveVoiceMode()
            launchVoiceInput()
        }
    }

    private fun startOrbPulse() {
        stopOrbPulse()
        val ring = _binding?.liveVoicePulseRing ?: return
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.9f, 1.32f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.9f, 1.32f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 0.2f)
        ).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopOrbPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroyView() {
        stopLiveVoiceMode()
        _binding?.btnAttach?.animate()?.cancel()
        activeReplyTextView = null
        isSending = false
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_START_LIVE_VOICE = "start_live_voice"

        fun newInstance(startInLiveVoice: Boolean = false): AiStubBottomSheet =
            AiStubBottomSheet().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_START_LIVE_VOICE, startInLiveVoice)
                }
            }
    }
}
