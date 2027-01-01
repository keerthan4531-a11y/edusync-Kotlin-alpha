package com.edusync.feature.stage3.chat

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage3SyncHelper
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.Stage3WsClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ProjectItem
import com.edusync.core.model.TeamMessageItem
import com.edusync.feature.stage3.R
import com.edusync.feature.stage3.databinding.FragmentTeamChatBinding
import com.edusync.feature.stage3.teams.TeamsFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "Squad Chat" screen.
 *
 * - Top bar shows `< | Squad Chat | {activeSquadName}` (zero green dot, hidden when no squad exists).
 * - Multi-squad picker opens when tapping the top-bar channel pill if > 1 squads exist.
 * - Mutually exclusive `Loading | Error | Empty (No Squad) | Empty (No Messages) | Messages`.
 * - Composer lifts cleanly right above the soft keyboard via local IME insets handling; bottom dock clearance when closed.
 * - Send button stays muted disabled when text is blank or no squad exists; sends via real REST endpoint
 *   (`StageRemoteApi.sendProjectMessage`) when authenticated and surfaces inline error on failure (never fakes delivery).
 */
class TeamChatFragment : Fragment() {

    private var _binding: FragmentTeamChatBinding? = null
    private val binding get() = _binding!!

    private var selectedProjectId: String? = null
    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var isSending: Boolean = false
    private var lastRenderedMessageCount: Int = 0
    private var inputWatcher: TextWatcher? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTeamChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Hide redundant in-fragment back button when global top bar renders Back
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackTeamChat.visibility = View.GONE
        } else {
            binding.btnBackTeamChat.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }
        LowRamRenderGuard.optimizeScrollTree(binding.root)

        // Keep composer clear above floating bottom dock when IME is closed, and tight above keyboard when open
        val density = resources.displayMetrics.density
        val closedBottomPx = (104 * density).toInt()
        val openBottomPx = (10 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom
            val targetBottom = if (keyboardVisible) openBottomPx else closedBottomPx
            if (v.paddingBottom != targetBottom) {
                v.updatePadding(bottom = targetBottom)
            }
            if (keyboardVisible) {
                _binding?.scrollTeamChatMessages?.post {
                    _binding?.scrollTeamChatMessages?.fullScroll(View.FOCUS_DOWN)
                }
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                _binding?.tvChatSendError?.visibility = View.GONE
                updateSendButtonState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        inputWatcher = watcher
        binding.etTeamChatInput.addTextChangedListener(watcher)
        binding.etTeamChatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                attemptSend()
                true
            } else {
                false
            }
        }

        binding.btnSendTeamChat.setOnClickListener { attemptSend() }
        binding.btnOpenSquadsFromChat.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val containerId = (requireView().parent as ViewGroup).id
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(containerId, TeamsFragment())
                .addToBackStack(TeamsFragment::class.java.simpleName)
                .commit()
        }
        binding.btnRetryChat.setOnClickListener { loadActiveChannel(showSkeleton = true) }
        binding.tvChatSyncStatus.setOnClickListener {
            loadActiveChannel(showSkeleton = false)
        }
        binding.ptrTeamChat.setOnRefreshListener {
            loadActiveChannel(showSkeleton = false, finishPtr = true)
        }

        val initialProjects = Stage3Repository.projects.value
        selectedProjectId = initialProjects.firstOrNull()?.id
        if (selectedProjectId != null) {
            loadActiveChannel(
                showSkeleton = EduSyncApiClient.hasToken() &&
                    Stage3Repository.teamMessages.value.none { it.projectId == selectedProjectId }
            )
        } else {
            renderState(initialProjects, Stage3Repository.teamMessages.value)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage3Repository.projects,
                    Stage3Repository.teamMessages
                ) { projs, msgs -> projs to msgs }.collect { (projs, msgs) ->
                    if (_binding == null) return@collect
                    if (selectedProjectId == null || projs.none { it.id == selectedProjectId }) {
                        val nextId = projs.firstOrNull()?.id
                        if (nextId != selectedProjectId) {
                            selectedProjectId = nextId
                            if (nextId != null) Stage3Repository.connectLiveChat(nextId)
                        }
                    }
                    renderState(projs, msgs)
                }
            }
        }

        // Live WebSocket & Sync status indicator pill
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage3WsClient.connectionState,
                    Stage3Repository.syncState
                ) { ws, sync -> ws to sync }.collect { (ws, sync) ->
                    val b = _binding ?: return@collect
                    val ctx = context ?: return@collect
                    if (selectedProjectId == null || !EduSyncApiClient.hasToken()) {
                        b.tvChatSyncStatus.visibility = View.GONE
                        return@collect
                    }
                    b.tvChatSyncStatus.visibility = View.VISIBLE
                    when {
                        sync == Stage3SyncHelper.SyncState.SYNCING -> {
                            b.tvChatSyncStatus.text = "↻ Syncing…"
                            b.tvChatSyncStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                        }
                        sync == Stage3SyncHelper.SyncState.ERROR -> {
                            b.tvChatSyncStatus.text = "Retry ↻"
                            b.tvChatSyncStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, DesignR.color.streak_flame))
                        }
                        ws == Stage3WsClient.ConnectionState.LIVE -> {
                            b.tvChatSyncStatus.text = "● Live"
                            b.tvChatSyncStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, DesignR.color.stage_3_color))
                        }
                        ws == Stage3WsClient.ConnectionState.RECONNECTING ||
                            ws == Stage3WsClient.ConnectionState.CONNECTING -> {
                            b.tvChatSyncStatus.text = "○ Reconnecting…"
                            b.tvChatSyncStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, DesignR.color.xp_gold))
                        }
                        else -> {
                            b.tvChatSyncStatus.text = "Saved ✓"
                            b.tvChatSyncStatus.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                        }
                    }
                }
            }
        }
    }

    private fun loadActiveChannel(showSkeleton: Boolean, finishPtr: Boolean = false) {
        val projId = selectedProjectId ?: run {
            if (finishPtr) _binding?.ptrTeamChat?.finishRefreshing()
            return
        }
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            renderState(Stage3Repository.projects.value, Stage3Repository.teamMessages.value)
        }
        Stage3Repository.connectLiveChat(projId)
        if (!EduSyncApiClient.hasToken()) {
            isColdLoading = false
            hasColdError = false
            if (finishPtr) _binding?.ptrTeamChat?.finishRefreshing()
            renderState(Stage3Repository.projects.value, Stage3Repository.teamMessages.value)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val uid = SessionRepository.session.value?.id.orEmpty()
            val res = StageRemoteApi.fetchProjectMessages(projId, uid)
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrTeamChat.finishRefreshing()
            res.onSuccess {
                hasColdError = false
                renderState(Stage3Repository.projects.value, Stage3Repository.teamMessages.value)
            }.onFailure {
                val empty = Stage3Repository.teamMessages.value.none { it.projectId == projId }
                hasColdError = empty
                renderState(Stage3Repository.projects.value, Stage3Repository.teamMessages.value)
            }
        }
    }

    private fun attemptSend() {
        val b = _binding ?: return
        val projId = selectedProjectId ?: return
        val text = b.etTeamChatInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty() || isSending) return

        Haptics.nav(b.btnSendTeamChat, dragging = false)
        b.tvChatSendError.visibility = View.GONE

        if (!EduSyncApiClient.hasToken()) {
            Stage3Repository.sendTeamMessage(projId, text)
            b.etTeamChatInput.text?.clear()
            updateSendButtonState()
            return
        }

        isSending = true
        updateSendButtonState()
        viewLifecycleOwner.lifecycleScope.launch {
            val res = StageRemoteApi.sendProjectMessage(projId, text)
            if (_binding == null || !isAdded) return@launch
            isSending = false
            res.onSuccess {
                _binding?.etTeamChatInput?.text?.clear()
                Stage3Repository.connectLiveChat(projId)
                updateSendButtonState()
            }.onFailure {
                _binding?.tvChatSendError?.apply {
                    this.text = "Failed to send message — tap Send to retry"
                    visibility = View.VISIBLE
                }
                updateSendButtonState()
            }
        }
    }

    private fun updateSendButtonState() {
        val b = _binding ?: return
        val hasSquad = selectedProjectId != null
        val hasText = !b.etTeamChatInput.text.isNullOrBlank()
        val enabled = hasSquad && hasText && !isSending

        b.etTeamChatInput.isEnabled = hasSquad && !isSending
        b.etTeamChatInput.alpha = if (hasSquad) 1f else 0.55f
        b.etTeamChatInput.hint = if (hasSquad) "Message squad" else "Join a squad to chat"

        b.btnSendTeamChat.isEnabled = enabled
        b.btnSendTeamChat.isClickable = enabled
        if (enabled) {
            b.btnSendTeamChat.setBackgroundResource(R.drawable.bg_squad_send_active)
            b.btnSendTeamChat.setTextColor(Color.parseColor("#090D16"))
        } else {
            b.btnSendTeamChat.setBackgroundResource(R.drawable.bg_squad_send_disabled)
            b.btnSendTeamChat.setTextColor(Color.parseColor("#9994A3B8"))
        }
    }

    private fun renderState(projs: List<ProjectItem>, allMessages: List<TeamMessageItem>) {
        val b = _binding ?: return
        val activeProj = selectedProjectId?.let { id -> projs.find { it.id == id } }
        val filtered = if (activeProj == null) emptyList() else allMessages.filter { it.projectId == activeProj.id }

        // Top-bar Channel Pill (ZERO green dot; hidden when no squad exists)
        if (activeProj == null) {
            b.tvSquadChannelPill.visibility = View.GONE
            b.tvSquadChannelPill.setOnClickListener(null)
        } else {
            val channelLabel = cleanDots(activeProj.teamName).ifEmpty { "Squad Channel" }
            if (projs.size > 1) {
                b.tvSquadChannelPill.text = "$channelLabel  ▾"
                b.tvSquadChannelPill.setBackgroundResource(R.drawable.bg_brief_chip_unselected)
                b.tvSquadChannelPill.setTextColor(Color.parseColor("#CBD5E1"))
                b.tvSquadChannelPill.isClickable = true
                b.tvSquadChannelPill.isFocusable = true
                b.tvSquadChannelPill.setOnClickListener {
                    GlassOptionPickerBottomSheet.newInstance(
                        title = "Switch Squad Channel",
                        subtitle = "Choose a squad chat",
                        options = projs.map { cleanDots(it.teamName).ifEmpty { it.name } }
                    ).apply {
                        onOptionSelected = { idx, _ ->
                            val picked = projs.getOrNull(idx)
                            if (picked != null && picked.id != selectedProjectId) {
                                selectedProjectId = picked.id
                                lastRenderedMessageCount = 0
                                loadActiveChannel(showSkeleton = true)
                            }
                        }
                    }.show(parentFragmentManager, "squad_channel_picker")
                }
            } else {
                b.tvSquadChannelPill.text = channelLabel
                b.tvSquadChannelPill.background = null
                b.tvSquadChannelPill.setTextColor(Color.parseColor("#94A3B8"))
                b.tvSquadChannelPill.isClickable = false
                b.tvSquadChannelPill.setOnClickListener(null)
            }
            b.tvSquadChannelPill.visibility = View.VISIBLE
        }

        val showLoading = isColdLoading && filtered.isEmpty() && activeProj != null
        val showError = !showLoading && hasColdError && filtered.isEmpty() && activeProj != null
        val showNoSquad = !showLoading && !showError && activeProj == null
        val showEmptyMsgs = !showLoading && !showError && activeProj != null && filtered.isEmpty()
        val showStream = !showLoading && !showError && activeProj != null && filtered.isNotEmpty()

        b.chatSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.chatErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.chatNoSquadCard.visibility = if (showNoSquad) View.VISIBLE else View.GONE
        b.chatEmptyMessagesCard.visibility = if (showEmptyMsgs) View.VISIBLE else View.GONE
        b.ptrTeamChat.visibility = if (showStream) View.VISIBLE else View.GONE

        updateSendButtonState()

        if (!showStream) {
            lastRenderedMessageCount = 0
            return
        }

        renderMessageBubbles(filtered)
    }

    private fun renderMessageBubbles(messages: List<TeamMessageItem>) {
        val b = _binding ?: return
        val container = b.teamChatContainer
        container.removeAllViews()

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val maxBubbleWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()

        var prevSender: String? = null
        messages.forEach { msg ->
            val wrapper = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (msg.isMe) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = if (!msg.isMe && msg.senderName != prevSender && prevSender != null) {
                        (10 * density).toInt()
                    } else {
                        (4 * density).toInt()
                    }
                }
            }

            if (!msg.isMe && msg.senderName != prevSender) {
                wrapper.addView(TextView(ctx).apply {
                    text = cleanDots(msg.senderName)
                    textSize = 11.5f
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#38BDF8"))
                    setPadding((6 * density).toInt(), 0, 0, (3 * density).toInt())
                })
            }

            val bubble = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(if (msg.isMe) R.drawable.bg_chat_bubble_out else R.drawable.bg_chat_bubble_in)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            bubble.addView(TextView(ctx).apply {
                text = msg.content
                textSize = 14f
                maxWidth = maxBubbleWidth
                typeface = bodyFont ?: Typeface.DEFAULT
                setTextColor(Color.WHITE)
                setLineSpacing(2f * density, 1f)
            })
            val timeStr = cleanDots(msg.timeLabel)
            if (timeStr.isNotEmpty()) {
                bubble.addView(TextView(ctx).apply {
                    text = timeStr
                    textSize = 10.5f
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor(if (msg.isMe) "#CBD5E1" else "#94A3B8"))
                    gravity = Gravity.END
                    setPadding(0, (3 * density).toInt(), 0, 0)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { gravity = Gravity.END }
                })
            }

            wrapper.addView(bubble)
            container.addView(wrapper)
            prevSender = if (msg.isMe) null else msg.senderName
        }

        if (messages.size > lastRenderedMessageCount) {
            b.scrollTeamChatMessages.post {
                _binding?.scrollTeamChatMessages?.fullScroll(View.FOCUS_DOWN)
            }
        }
        lastRenderedMessageCount = messages.size
    }

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        inputWatcher?.let { _binding?.etTeamChatInput?.removeTextChangedListener(it) }
        inputWatcher = null
        Stage3Repository.disconnectLiveChat()
        super.onDestroyView()
        _binding = null
    }
}
