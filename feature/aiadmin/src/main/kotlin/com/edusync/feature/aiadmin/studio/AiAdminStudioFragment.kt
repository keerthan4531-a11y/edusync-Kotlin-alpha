package com.edusync.feature.aiadmin.studio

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
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.aiadmin.common.AiAdminUiHelpers
import com.edusync.feature.aiadmin.databinding.FragmentAiAdminStudioBinding
import kotlinx.coroutines.launch
import java.util.Locale

class AiAdminStudioFragment : Fragment() {

    private var _binding: FragmentAiAdminStudioBinding? = null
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
            text = "AI Admin Prompt Studio ready with live tier, routing & latency telemetry. Test prompts below or tap Run Evals for Stage 1–4 verification."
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
                if (!isSending) submitInput()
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
        _binding = FragmentAiAdminStudioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.visibility = View.GONE

        ViewCompat.setOnApplyWindowInsetsListener(binding.adminAiRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val dockOffset = AiAdminUiHelpers.dp(v.context, 82)
            val targetBottom = if (ime.bottom > 0) {
                ime.bottom + AiAdminUiHelpers.dp(v.context, 6)
            } else {
                bars.bottom + dockOffset
            }
            v.updatePadding(bottom = targetBottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.adminAiRoot)
        LowRamRenderGuard.optimizeScrollTree(binding.chatScroll)

        renderQuickCommands()
        renderMessages()

        binding.btnRunBenchmarks.setOnClickListener {
            Haptics.nav(it, dragging = false)
            runAllBenchmarks()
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
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak Admin Studio command...")
            }
            try {
                speechLauncher.launch(intent)
            } catch (_: Exception) {
                GlassToast.show(requireContext(), "Live mic unavailable — pick an audio clip")
                pickAudioLauncher.launch(arrayOf("audio/*"))
            }
        }
    }

    private fun runAllBenchmarks() {
        if (isSending) {
            GlassToast.show(requireContext(), "Wait for the current run to finish...")
            return
        }
        val cases = AiAdminRepository.benchmarks()
        if (cases.isEmpty()) return

        isSending = true
        binding.btnRunBenchmarks.isEnabled = false
        binding.btnSend.isEnabled = false

        messages.add(ChatEntry(isUser = true, text = "Run Stage 1–4, Faculty & HOD Evaluation Suite (${cases.size} cases)"))
        val reportEntry = ChatEntry(isUser = false, text = "Running evaluation suite (0/${cases.size})...")
        messages.add(reportEntry)
        renderMessages()

        viewLifecycleOwner.lifecycleScope.launch {
            val summary = StringBuilder("### Evaluation Suite Results\n")
            try {
                cases.forEachIndexed { idx, bm ->
                    val res = AiAdminRepository.runBenchmarkCase(bm.id)
                    if (res != null) {
                        summary.appendLine("- **${res.stage} (${res.feature.label})**: ${res.lastStatus} via `${res.lastModelUsed}` (${res.lastLatencyMs} ms)")
                    }
                    reportEntry.text = "${summary}\nProgress: ${idx + 1}/${cases.size} completed..."
                    if (_binding != null && isAdded) {
                        activeReplyTextView?.text = MarkdownFormatter.format(
                            reportEntry.text,
                            ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
                        )
                        scrollToLatest()
                    }
                }
                reportEntry.text = summary.toString().trim()
                reportEntry.modelLabel = "Stage 1–4 Benchmark Suite"
            } catch (e: Exception) {
                reportEntry.text = "Benchmark error: ${e.message ?: "unknown"}"
            } finally {
                isSending = false
                if (_binding != null && isAdded) {
                    binding.btnRunBenchmarks.isEnabled = true
                    binding.btnSend.isEnabled = true
                    renderMessages()
                }
            }
        }
    }

    private fun renderQuickCommands() {
        val ctx = requireContext()
        binding.quickCommandsContainer.removeAllViews()
        val commands = listOf(
            "Gateway health" to "Audit current tier health, success rates, and disabled providers.",
            "Routing audit" to "Inspect our Stage 1–4, Faculty, and HOD routing matrix and recommend improvements.",
            "Latency report" to "Summarize P50/P95 latencies and identify slowest provider bottlenecks.",
            "Guardrail check" to "Verify privacy, API key masking, and prompt safety policy status."
        )
        commands.forEach { (label, prompt) ->
            binding.quickCommandsContainer.addView(
                AiAdminUiHelpers.createPill(ctx, label, selected = false) {
                    sendCommand(prompt)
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
        binding.btnRunBenchmarks.isEnabled = false

        val recentHistory = messages.takeLast(6).joinToString("\n") {
            val who = if (it.isUser) "Admin" else "Studio"
            "$who: ${it.text}"
        }
        val prompt = buildString {
            appendLine(AiAdminRepository.buildAiAdminSnapshotContext())
            appendLine()
            if (recentHistory.isNotBlank()) {
                appendLine("Recent session:")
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
            append("Admin prompt: $userPrompt")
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
                        stage = "AI Admin",
                        feature = AiFeature.ADMIN_COMMAND,
                        role = UserRole.AI_ADMIN,
                        prompt = prompt,
                        systemContext = "You are INIXA AI Admin Control Plane Assistant. Use concise Markdown headings and bulleted telemetry lines. Never use Markdown pipe tables or emojis."
                    )
                ) { live ->
                    aiEntry.text = live
                    if (_binding != null && isAdded) {
                        activeReplyTextView?.text = MarkdownFormatter.format(live, accentColor)
                        scrollToLatest()
                    }
                }
                aiEntry.text = response.message
                aiEntry.modelLabel = "${response.modelLabel} (${response.latencyMs} ms)"
            } catch (e: Exception) {
                aiEntry.text = "AI gateway is unavailable right now (${e.message ?: "unknown error"})."
            } finally {
                isSending = false
                if (_binding != null && isAdded) {
                    binding.btnSend.isEnabled = true
                    binding.btnRunBenchmarks.isEnabled = true
                    renderMessages()
                }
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
            binding.adminAiRoot,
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
            val textPreview = if (!isImage && shouldReadText(mime, displayName)) readTextPreview(uri) else null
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
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in setOf("txt", "md", "csv", "json", "kt", "java", "py", "js", "ts", "xml", "html", "sql")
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
        else String.format(Locale.US, "%.1f MB", kb / 1024.0)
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
                    AiAdminUiHelpers.dp(ctx, 10), AiAdminUiHelpers.dp(ctx, 6),
                    AiAdminUiHelpers.dp(ctx, 10), AiAdminUiHelpers.dp(ctx, 6)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = AiAdminUiHelpers.dp(ctx, 8) }
                setOnClickListener {
                    pendingAttachments.removeAt(idx)
                    renderPendingAttachments()
                }
            }
            if (att.isImage) {
                loadThumbnail(att.uri, AiAdminUiHelpers.dp(ctx, 20))?.let { bmp ->
                    chip.addView(ImageView(ctx).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = LinearLayout.LayoutParams(
                            AiAdminUiHelpers.dp(ctx, 20),
                            AiAdminUiHelpers.dp(ctx, 20)
                        ).apply { marginEnd = AiAdminUiHelpers.dp(ctx, 6) }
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
        val displayPrompt = if (typed.isNotEmpty()) typed else {
            val names = pendingAttachments.joinToString(", ") { it.name }
            "Analyze attached: $names"
        }
        binding.etPrompt.setText("")
        sendCommand(displayPrompt)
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
                ).apply { bottomMargin = AiAdminUiHelpers.dp(ctx, 10) }
            }
            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(if (msg.isUser) DesignR.drawable.bg_chat_user_bubble else DesignR.drawable.bg_glass_card)
                setPadding(
                    AiAdminUiHelpers.dp(ctx, 15), AiAdminUiHelpers.dp(ctx, 11),
                    AiAdminUiHelpers.dp(ctx, 15), AiAdminUiHelpers.dp(ctx, 11)
                )
                layoutParams = if (msg.isUser) {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = AiAdminUiHelpers.dp(ctx, 48) }
                } else {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = AiAdminUiHelpers.dp(ctx, 20) }
                }
            }
            if (!msg.isUser) {
                bubble.addView(TextView(ctx).apply {
                    text = "INIXA ADMIN"
                    textSize = 10f
                    letterSpacing = 0.08f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accentColor)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = AiAdminUiHelpers.dp(ctx, 4) }
                })
            }
            if (msg.attachments.isNotEmpty()) {
                msg.attachments.forEach { att ->
                    if (att.isImage) {
                        loadThumbnail(att.uri, AiAdminUiHelpers.dp(ctx, 160))?.let { bmp ->
                            bubble.addView(ImageView(ctx).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                layoutParams = LinearLayout.LayoutParams(
                                    AiAdminUiHelpers.dp(ctx, 160),
                                    AiAdminUiHelpers.dp(ctx, 110)
                                ).apply { bottomMargin = AiAdminUiHelpers.dp(ctx, 6) }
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
                        ).apply { bottomMargin = AiAdminUiHelpers.dp(ctx, 4) }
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
            if (!msg.isUser && idx == messages.lastIndex) activeReplyTextView = tv
            bubble.addView(tv)

            val label = msg.modelLabel
            if (!msg.isUser && !label.isNullOrBlank()) {
                bubble.addView(TextView(ctx).apply {
                    text = label
                    textSize = 10f
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = AiAdminUiHelpers.dp(ctx, 6) }
                })
            }
            row.addView(bubble)
            binding.chatContainer.addView(row)
        }
        AiAdminUiHelpers.applyLuxuryMaterial(binding.chatContainer)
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
