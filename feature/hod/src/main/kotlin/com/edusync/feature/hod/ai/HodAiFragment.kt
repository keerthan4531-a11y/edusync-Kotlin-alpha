package com.edusync.feature.hod.ai

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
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

    private var isSending = false
    private var activeReplyTextView: TextView? = null
    private val pendingAttachments = mutableListOf<ChatAttachment>()
    private val messages = mutableListOf(
        ChatEntry(
            isUser = false,
            text = "HOD Co-Pilot ready. I can summarize department health, prioritize approvals, or suggest workload actions."
        )
    )

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && _binding != null) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                val existing = binding.etPrompt.text?.toString()?.trim().orEmpty()
                val combined = if (existing.isEmpty()) spoken else "$existing $spoken"
                binding.etPrompt.setText(combined)
                binding.etPrompt.setSelection(combined.length)
                if (!isSending) {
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

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.visibility = View.GONE

        ViewCompat.setOnApplyWindowInsetsListener(binding.hodAiRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val dockOffset = HodUiHelpers.dp(v.context, 82)
            val targetBottom = if (ime.bottom > 0) {
                ime.bottom + HodUiHelpers.dp(v.context, 6)
            } else {
                bars.bottom + dockOffset
            }
            v.updatePadding(bottom = targetBottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.hodAiRoot)

        renderQuickCommands()
        renderMessages()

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

        binding.btnSend.setOnClickListener {
            if (isSending) {
                GlassToast.show(requireContext(), "Wait for the current response...")
                return@setOnClickListener
            }
            submitInput()
        }

        binding.etPrompt.setOnEditorActionListener { _, actionId, event ->
            val isSend = actionId == EditorInfo.IME_ACTION_SEND ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isSend) {
                if (!isSending) submitInput()
                true
            } else {
                false
            }
        }

        binding.etPrompt.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                setAttachmentTrayVisible(false)
                scrollToLatest()
            }
        }

        binding.chatScroll.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (oldBottom > 0 && bottom < oldBottom) {
                scrollToLatest()
            }
        }

        binding.btnMic.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setAttachmentTrayVisible(false)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask the HOD Co-Pilot...")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
                GlassToast.show(requireContext(), "Live mic unavailable — pick an audio clip")
                pickAudioLauncher.launch(arrayOf("audio/*"))
            }
        }
    }

    private fun toggleAttachmentTray() {
        setAttachmentTrayVisible(binding.attachmentTray.visibility != View.VISIBLE)
    }

    private fun setAttachmentTrayVisible(visible: Boolean) {
        if (_binding == null) return
        val currentlyVisible = binding.attachmentTray.visibility == View.VISIBLE
        if (currentlyVisible == visible) return
        TransitionManager.beginDelayedTransition(
            binding.hodAiRoot,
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
            scrollToLatest()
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
                setPadding(
                    HodUiHelpers.dp(ctx, 10), HodUiHelpers.dp(ctx, 6),
                    HodUiHelpers.dp(ctx, 10), HodUiHelpers.dp(ctx, 6)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = HodUiHelpers.dp(ctx, 8)
                }
                setOnClickListener {
                    pendingAttachments.removeAt(idx)
                    renderPendingAttachments()
                }
            }
            if (att.isImage) {
                loadThumbnail(att.uri, HodUiHelpers.dp(ctx, 20))?.let { bmp ->
                    chip.addView(ImageView(ctx).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = LinearLayout.LayoutParams(
                            HodUiHelpers.dp(ctx, 20),
                            HodUiHelpers.dp(ctx, 20)
                        ).apply {
                            marginEnd = HodUiHelpers.dp(ctx, 6)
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
        val typed = binding.etPrompt.text?.toString()?.trim().orEmpty()
        if (typed.isEmpty() && pendingAttachments.isEmpty()) return
        val displayPrompt = if (typed.isNotEmpty()) {
            typed
        } else {
            val names = pendingAttachments.joinToString(", ") { it.name }
            "Analyze attached: $names"
        }
        binding.etPrompt.setText("")
        sendCommand(displayPrompt)
    }

    private fun departmentSnapshot(): String {
        val settings = HodRepository.settings
        val faculty = HodRepository.faculty()
        val pending = HodRepository.pendingApprovals()
        val urgent = pending.count { it.priority == ApprovalPriority.URGENT }
        val syllabus = HodRepository.syllabusProgress()
        val resources = HodRepository.resourceStatusCounts()
        return "Department: ${settings.deptName} (${settings.deptCode}), ${settings.academicYear}. " +
            "Faculty: ${faculty.size}, average rating ${String.format(java.util.Locale.US, "%.1f", HodRepository.averageFacultyRating())}, " +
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
                    sendCommand(instruction)
                }
            )
        }
    }

    private fun sendCommand(userPrompt: String) {
        if (isSending) {
            GlassToast.show(requireContext(), "Wait for the current response...")
            return
        }
        setAttachmentTrayVisible(false)
        val attachedCopy = pendingAttachments.toList()
        pendingAttachments.clear()
        renderPendingAttachments()

        isSending = true
        binding.btnSend.isEnabled = false

        val recentHistory = messages.takeLast(6).joinToString("\n") {
            val who = if (it.isUser) "HOD" else "Co-Pilot"
            "$who: ${it.text}"
        }
        val prompt = buildString {
            appendLine(departmentSnapshot())
            appendLine()
            if (recentHistory.isNotBlank()) {
                appendLine("Recent conversation:")
                appendLine(recentHistory)
                appendLine()
            }
            if (attachedCopy.isNotEmpty()) {
                appendLine("Attached ${attachedCopy.size} item(s):")
                attachedCopy.forEach { att ->
                    appendLine("- ${att.name} (${att.mimeType}, ${att.sizeLabel})")
                    if (!att.textPreview.isNullOrBlank()) {
                        appendLine("  Excerpt:\n${att.textPreview}")
                    }
                }
                appendLine()
            }
            append("HOD question: $userPrompt")
        }

        messages.add(ChatEntry(isUser = true, text = userPrompt, attachments = attachedCopy))
        val aiEntry = ChatEntry(isUser = false, text = "Thinking...")
        messages.add(aiEntry)
        renderMessages()

        val accentColor = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = AiServiceLocator.gateway.generateStream(
                    AiRequest(
                        stage = "HOD",
                        feature = AiFeature.HOD_COMMAND,
                        role = UserRole.HOD,
                        prompt = prompt,
                        systemContext = "You are INIXA HOD Intelligence, an executive academic assistant. Use concise Markdown headings and bulleted key-value lines. Never use Markdown pipe tables or emojis."
                    )
                ) { live ->
                    aiEntry.text = live
                    if (_binding != null && isAdded) {
                        activeReplyTextView?.text = MarkdownFormatter.format(live, accentColor)
                        scrollToLatest()
                    }
                }
                aiEntry.text = response.message
                aiEntry.modelLabel = response.modelLabel
            } catch (e: Exception) {
                aiEntry.text = "AI gateway is unavailable right now (${e.message ?: "unknown error"})."
            } finally {
                isSending = false
                _binding?.btnSend?.isEnabled = true
                if (_binding != null && isAdded) renderMessages()
            }
        }
    }

    private fun renderMessages() {
        val ctx = requireContext()
        val accentColor = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        binding.chatContainer.removeAllViews()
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
                    bottomMargin = HodUiHelpers.dp(ctx, 10)
                }
            }

            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(
                    if (msg.isUser) DesignR.drawable.bg_chat_user_bubble else DesignR.drawable.bg_glass_card
                )
                setPadding(
                    HodUiHelpers.dp(ctx, 15),
                    HodUiHelpers.dp(ctx, 11),
                    HodUiHelpers.dp(ctx, 15),
                    HodUiHelpers.dp(ctx, 11)
                )
                layoutParams = if (msg.isUser) {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = HodUiHelpers.dp(ctx, 48)
                    }
                } else {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = HodUiHelpers.dp(ctx, 20)
                    }
                }
            }

            if (!msg.isUser) {
                bubble.addView(TextView(ctx).apply {
                    text = "INIXA HOD"
                    textSize = 10f
                    letterSpacing = 0.08f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accentColor)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = HodUiHelpers.dp(ctx, 4)
                    }
                })
            }

            if (msg.attachments.isNotEmpty()) {
                msg.attachments.forEach { att ->
                    if (att.isImage) {
                        loadThumbnail(att.uri, HodUiHelpers.dp(ctx, 160))?.let { bmp ->
                            bubble.addView(ImageView(ctx).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                layoutParams = LinearLayout.LayoutParams(
                                    HodUiHelpers.dp(ctx, 160),
                                    HodUiHelpers.dp(ctx, 110)
                                ).apply {
                                    bottomMargin = HodUiHelpers.dp(ctx, 6)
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
                            bottomMargin = HodUiHelpers.dp(ctx, 4)
                        }
                    })
                }
            }

            val tv = TextView(ctx).apply {
                text = if (msg.isUser) msg.text else MarkdownFormatter.format(msg.text, accentColor)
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
                activeReplyTextView = tv
            }
            bubble.addView(tv)

            val label = msg.modelLabel
            if (!msg.isUser && !label.isNullOrBlank()) {
                bubble.addView(TextView(ctx).apply {
                    text = label
                    textSize = 10f
                    setTextColor(
                        ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = HodUiHelpers.dp(ctx, 6)
                    }
                })
            }

            row.addView(bubble)
            binding.chatContainer.addView(row)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.chatContainer)
        scrollToLatest()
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
        binding.chatScroll.post {
            _binding?.chatScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    override fun onDestroyView() {
        _binding?.btnAttach?.animate()?.cancel()
        activeReplyTextView = null
        isSending = false
        super.onDestroyView()
        _binding = null
    }
}
