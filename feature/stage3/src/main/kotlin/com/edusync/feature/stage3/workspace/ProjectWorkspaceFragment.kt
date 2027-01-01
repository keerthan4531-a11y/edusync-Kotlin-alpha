package com.edusync.feature.stage3.workspace

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage3SyncHelper
import com.edusync.core.data.remote.Stage3WsClient
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.stage3.databinding.FragmentProjectWorkspaceBinding
import kotlinx.coroutines.launch

class ProjectWorkspaceFragment : Fragment() {

    private var _binding: FragmentProjectWorkspaceBinding? = null
    private val binding get() = _binding!!

    private var projectId: String = ""
    private var activeFileId: String? = null
    private val openFileIds = mutableListOf<String>()
    private var activePane = "editor"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProjectWorkspaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        projectId = arguments?.getString(ARG_PROJECT_ID).orEmpty()

        val project = Stage3Repository.projects.value.find { it.id == projectId }
        binding.tvWorkspaceTitle.text = project?.name ?: "Workspace"
        binding.tvTeamBar.text = "Team: ${project?.teamName ?: "Team"} (${project?.members?.size ?: 1} members)"
        activeFileId = Stage3Repository.files.value.firstOrNull { it.projectId == projectId }?.id
        activeFileId?.let { if (it !in openFileIds) openFileIds.add(it) }

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackWorkspace)
        applyVerificationUi(project?.status.orEmpty(), project?.verifiedByFaculty)
        binding.btnSubmitVerify.setOnClickListener { showFacultyAdvisorPicker() }

        binding.tabPaneEditor.setOnClickListener { selectPane("editor") }
        binding.tabPaneFiles.setOnClickListener { selectPane("files") }
        binding.tabPaneAi.setOnClickListener { selectPane("ai") }
        binding.tabPaneChat.setOnClickListener { selectPane("chat") }
        binding.tvWorkspaceSyncBadge.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = Stage3Repository.syncFromBackendResult()
                if (_binding != null && isAdded) {
                    res.onSuccess {
                        GlassToast.show(requireContext(), "Workspace synced ✓")
                    }.onFailure { err ->
                        GlassToast.show(requireContext(), Stage3SyncHelper.classify(err).userMessage)
                    }
                }
            }
        }

        // Observe real-time Sync & WebSocket state for inline badge
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    Stage3Repository.syncState.collect { state ->
                        val b = _binding ?: return@collect
                        val ctx = context ?: return@collect
                        when (state) {
                            Stage3SyncHelper.SyncState.SYNCING -> {
                                b.tvWorkspaceSyncBadge.text = "SYNCING…"
                                b.tvWorkspaceSyncBadge.setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                            }
                            Stage3SyncHelper.SyncState.ERROR -> {
                                b.tvWorkspaceSyncBadge.text = "RETRY ↻"
                                b.tvWorkspaceSyncBadge.setTextColor(ContextCompat.getColor(ctx, DesignR.color.streak_flame))
                            }
                            Stage3SyncHelper.SyncState.SYNCED -> {
                                b.tvWorkspaceSyncBadge.text = "SAVED ✓"
                                b.tvWorkspaceSyncBadge.setTextColor(ContextCompat.getColor(ctx, DesignR.color.stage_3_color))
                            }
                            Stage3SyncHelper.SyncState.IDLE -> {
                                b.tvWorkspaceSyncBadge.text = "READY"
                                b.tvWorkspaceSyncBadge.setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                            }
                        }
                    }
                }
                launch {
                    Stage3WsClient.connectionState.collect { ws ->
                        val b = _binding ?: return@collect
                        val ctx = context ?: return@collect
                        val dotColor = when (ws) {
                            Stage3WsClient.ConnectionState.LIVE -> DesignR.color.stage_3_color
                            Stage3WsClient.ConnectionState.CONNECTING,
                            Stage3WsClient.ConnectionState.RECONNECTING -> DesignR.color.xp_gold
                            Stage3WsClient.ConnectionState.DISCONNECTED -> DesignR.color.mobile_color_on_surface_secondary
                        }
                        b.dotWorkspaceSync.backgroundTintList =
                            android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, dotColor))
                    }
                }
                launch {
                    Stage3Repository.lastSyncError.collect { err ->
                        if (!err.isNullOrBlank() && isAdded) {
                            GlassToast.show(requireContext(), err)
                        }
                    }
                }
            }
        }

        selectPane("editor")

        binding.ptrWorkspace.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                Stage3Repository.syncFromBackendResult()
                if (_binding == null || !isAdded) return@launch
                binding.ptrWorkspace.finishRefreshing()
                val refreshed = Stage3Repository.projects.value.find { it.id == projectId }
                if (refreshed != null) {
                    binding.tvWorkspaceTitle.text = refreshed.name
                    binding.tvTeamBar.text = "Team: ${refreshed.teamName} (${refreshed.members.size} members)"
                    applyVerificationUi(refreshed.status, refreshed.verifiedByFaculty)
                    if (activePane == "editor" || activePane == "files" || activePane == "chat") {
                        selectPane(activePane)
                    }
                }
            }
        }

        // Sync fresh project files/status/messages on open so returning always shows latest persisted state
        viewLifecycleOwner.lifecycleScope.launch {
            Stage3Repository.syncFromBackendResult()
            if (_binding == null || !isAdded) return@launch
            val refreshed = Stage3Repository.projects.value.find { it.id == projectId }
            if (refreshed != null) {
                binding.tvWorkspaceTitle.text = refreshed.name
                binding.tvTeamBar.text = "Team: ${refreshed.teamName} (${refreshed.members.size} members)"
                applyVerificationUi(refreshed.status, refreshed.verifiedByFaculty)
                if (activeFileId == null) {
                    activeFileId = Stage3Repository.files.value.firstOrNull { it.projectId == projectId }?.id
                    activeFileId?.let { if (it !in openFileIds) openFileIds.add(it) }
                }
                if (activePane == "editor" || activePane == "files" || activePane == "chat") {
                    selectPane(activePane)
                }
            }
        }
    }

    private fun applyVerificationUi(status: String, advisor: String?) {
        val b = _binding ?: return
        val isVerified = status.uppercase().startsWith("VERIFIED") || status.uppercase().startsWith("SUBMITTED")
        if (isVerified) {
            b.btnSubmitVerify.text = "Verified"
            b.btnSubmitVerify.isEnabled = false
            b.btnSubmitVerify.isClickable = false
            b.btnSubmitVerify.setBackgroundResource(com.edusync.feature.stage3.R.drawable.bg_brief_pill_verified)
            b.btnSubmitVerify.setTextColor(android.graphics.Color.parseColor("#22C55E"))
            if (!advisor.isNullOrBlank()) {
                b.tvTeamBar.text = "Verified by $advisor"
            }
        } else {
            b.btnSubmitVerify.text = "Submit"
            b.btnSubmitVerify.isEnabled = true
            b.btnSubmitVerify.isClickable = true
            b.btnSubmitVerify.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            b.btnSubmitVerify.setTextColor(
                ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)
            )
        }
    }

    private fun showFacultyAdvisorPicker() {
        val current = Stage3Repository.projects.value.find { it.id == projectId }
        val alreadyVerified = current?.status?.uppercase()?.startsWith("VERIFIED") == true ||
            current?.status?.uppercase()?.startsWith("SUBMITTED") == true
        if (alreadyVerified) {
            GlassToast.show(requireContext(), "Project already verified")
            return
        }
        val advisors = Stage3Repository.facultyAdvisors
        GlassOptionPickerBottomSheet.newInstance(
            title = "Select Faculty Advisor",
            subtitle = "Submit workspace files for verification (+100 XP)",
            options = advisors
        ).apply {
            onOptionSelected = { idx, advisor ->
                val chosen = advisors.getOrElse(idx) { advisor }
                binding.btnSubmitVerify.isEnabled = false
                binding.btnSubmitVerify.text = "Verifying"
                viewLifecycleOwner.lifecycleScope.launch {
                    val res = Stage3Repository.submitForVerificationAsync(projectId, chosen)
                    if (_binding == null || !isAdded) return@launch
                    res.onSuccess {
                        applyVerificationUi("VERIFIED", chosen)
                        GlassToast.show(requireContext(), "Verified via $chosen! +100 XP")
                    }.onFailure { err ->
                        applyVerificationUi(current?.status.orEmpty(), current?.verifiedByFaculty)
                        GlassToast.show(
                            requireContext(),
                            err.message?.trim()?.ifEmpty { "Verification failed" } ?: "Verification failed"
                        )
                    }
                }
            }
        }.show(parentFragmentManager, "advisor_picker")
    }

    private fun selectPane(pane: String) {
        activePane = pane
        listOf(
            binding.tabPaneEditor to "editor",
            binding.tabPaneFiles to "files",
            binding.tabPaneAi to "ai",
            binding.tabPaneChat to "chat"
        ).forEach { (tab, key) ->
            ThemeManager.applySelectableTab(tab, selected = key == pane)
        }

        when (pane) {
            "editor" -> renderEditorPane()
            "files" -> renderFilesPane()
            "ai" -> renderAiPane()
            "chat" -> renderChatPane()
        }
        binding.workspacePaneContainer.post {
            if (_binding != null && isAdded) {
                ThemeManager.reapplyAppearance(binding.workspacePaneContainer)
            }
        }
    }

    private fun renderEditorPane() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.workspacePaneContainer.removeAllViews()
        val projFiles = Stage3Repository.files.value.filter { it.projectId == projectId }

        // Multi-file EditorTabs bar
        if (openFileIds.isNotEmpty()) {
            val tabScroll = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, 0, 0, (8 * density).toInt())
            }
            val tabRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            openFileIds.forEach { fid ->
                val f = projFiles.find { it.id == fid } ?: return@forEach
                val selected = fid == activeFileId
                val pill = TextView(ctx).apply {
                    text = "${f.path}  ×"
                    textSize = 11.5f
                    setTextColor(if (selected) onInverse else onSurface)
                    setBackgroundResource(
                        if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                        else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                    )
                    setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = (6 * density).toInt()
                    }
                    setOnClickListener {
                        if (selected) {
                            openFileIds.remove(fid)
                            activeFileId = openFileIds.lastOrNull()
                        } else {
                            activeFileId = fid
                        }
                        renderEditorPane()
                    }
                }
                tabRow.addView(pill)
            }
            tabScroll.addView(tabRow)
            binding.workspacePaneContainer.addView(tabScroll)
        }

        val file = projFiles.find { it.id == activeFileId }
        if (file == null) {
            binding.workspacePaneContainer.addView(TextView(ctx).apply {
                text = "No file open. Tap Files tab to open or create one."
                setTextColor(secondary)
            })
            return
        }

        val etCode = EditText(ctx).apply {
            setText(file.content)
            textSize = 12.5f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(onSurface)
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((14 * density).toInt(), (14 * density).toInt(), (14 * density).toInt(), (14 * density).toInt())
            minHeight = (190 * density).toInt()
        }

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * density).toInt(), 0, 0)
        }
        val btnSave = Button(ctx).apply {
            text = "Save File"
            setTextColor(onSurface)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f).apply { marginEnd = (8 * density).toInt() }
            setOnClickListener {
                Stage3Repository.saveFileContent(file.id, etCode.text?.toString().orEmpty())
                GlassToast.show(ctx, "Saved ${file.path}")
            }
        }
        val btnRun = Button(ctx).apply {
            text = "▶ Run"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f)
            setOnClickListener {
                viewLifecycleOwner.lifecycleScope.launch {
                    val res = AiServiceLocator.gateway.executeCodeStub(file.language, etCode.text?.toString().orEmpty())
                    if (_binding != null && isAdded) {
                        GlassToast.show(requireContext(), res.statusText)
                    }
                }
            }
        }
        btnRow.addView(btnSave)
        btnRow.addView(btnRun)
        binding.workspacePaneContainer.addView(etCode)
        binding.workspacePaneContainer.addView(btnRow)
    }

    private fun renderFilesPane() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.workspacePaneContainer.removeAllViews()
        val addRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, (10 * density).toInt())
        }
        val etNewFile = EditText(ctx).apply {
            hint = "New file (e.g. utils.py)"
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f).apply { marginEnd = (8 * density).toInt() }
        }
        val btnCreate = Button(ctx).apply {
            text = "+ File"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setOnClickListener {
                val path = etNewFile.text?.toString()?.trim().orEmpty()
                if (path.isNotEmpty()) {
                    Stage3Repository.createFile(projectId, path)
                    renderFilesPane()
                }
            }
        }
        addRow.addView(etNewFile)
        addRow.addView(btnCreate)
        binding.workspacePaneContainer.addView(addRow)

        Stage3Repository.files.value.filter { it.projectId == projectId }.forEach { f ->
            val row = TextView(ctx).apply {
                text = "${f.path} (${f.language})"
                textSize = 14.5f
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
                setOnClickListener {
                    activeFileId = f.id
                    if (f.id !in openFileIds) openFileIds.add(f.id)
                    selectPane("editor")
                }
            }
            binding.workspacePaneContainer.addView(row)
        }
    }

    private fun renderAiPane() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.workspacePaneContainer.removeAllViews()
        val tvReply = TextView(ctx).apply {
            text = "Select an AI mode: Review, Architecture, or Ideas"
            textSize = 13.5f
            setTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * density).toInt(), 0, 0)
        }
        var isAiLoading = false
        val accentColor = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent)
        listOf(
            "Review" to AiFeature.CODE_REVIEW,
            "Arch" to AiFeature.CHAT,
            "Ideas" to AiFeature.IDEA_GEN
        ).forEach { (label, feat) ->
            val btn = Button(ctx).apply {
                text = label
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener {
                    if (isAiLoading) return@setOnClickListener
                    isAiLoading = true
                    tvReply.text = "$label: Analyzing..."
                    viewLifecycleOwner.lifecycleScope.launch {
                        val result = runCatching {
                            AiServiceLocator.gateway.generate(
                                AiRequest("stage-3", feat, UserRole.STUDENT, label)
                            )
                        }
                        if (_binding == null || !isAdded) return@launch
                        isAiLoading = false
                        result.onSuccess { res ->
                            tvReply.text = MarkdownFormatter.format("**$label:**\n${res.message}", accentColor)
                        }.onFailure { err ->
                            tvReply.text = "$label error: ${err.message ?: "try again"}"
                        }
                    }
                }
            }
            row.addView(btn)
        }
        binding.workspacePaneContainer.addView(tvReply)
        binding.workspacePaneContainer.addView(row)
    }

    private fun renderChatPane() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.workspacePaneContainer.removeAllViews()
        Stage3Repository.teamMessages.value.filter { it.projectId == projectId }.forEach { msg ->
            val bubble = TextView(ctx).apply {
                text = "${msg.senderName}: ${msg.content} (${msg.timeLabel})"
                textSize = 13.5f
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * density).toInt()
                }
            }
            binding.workspacePaneContainer.addView(bubble)
        }

        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        val etMsg = EditText(ctx).apply {
            hint = "Message team..."
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, (44 * density).toInt(), 1f).apply { marginEnd = (8 * density).toInt() }
        }
        val btnSend = Button(ctx).apply {
            text = "Send"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setOnClickListener {
                val txt = etMsg.text?.toString()?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    Stage3Repository.sendTeamMessage(projectId, txt)
                    renderChatPane()
                }
            }
        }
        inputRow.addView(etMsg)
        inputRow.addView(btnSend)
        binding.workspacePaneContainer.addView(inputRow)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_PROJECT_ID = "arg_project_id"
        fun newInstance(projectId: String) = ProjectWorkspaceFragment().apply {
            arguments = bundleOf(ARG_PROJECT_ID to projectId)
        }
    }
}
