package com.edusync.feature.student.mail

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.MailSwipeTouchHelper
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.ScrollStateRegistry
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.MailFolder
import com.edusync.core.model.MailItem
import com.edusync.feature.student.databinding.FragmentMailBinding
import com.edusync.feature.student.notifications.NotificationAdapter
import kotlinx.coroutines.launch

/**
 * Unified Mail & Alerts Hub for all roles (Student, Faculty, HOD, AI Admin).
 * Supports toggled search, labeled swipe actions (Right = Trash/Restore, Left = Star/Unstar),
 * long-press permanent delete across all 4 mail folders, and multi-select bulk actions.
 */
class MailFragment : Fragment() {

    private var _binding: FragmentMailBinding? = null
    private val binding get() = _binding!!

    private var showAlertsTab = false
    private var activeFolder = MailFolder.INBOX
    private var searchQuery = ""
    private var isSearchOpen = false
    private var isDeletingPermanently = false
    private var hasSyncedOnce = false
    private var isInitialSyncInFlight = false

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            adapter.clearSelection()
        }
    }

    private val adapter = MailAdapter(
        onClick = { mail ->
            MailAndNotifRepository.markRead(mail.id)
            MailDetailBottomSheet.newInstance(mail.id).show(parentFragmentManager, "mail_detail")
        },
        onToggleStar = { mail ->
            MailAndNotifRepository.toggleStar(mail.id)
        },
        onLongClick = { mail ->
            showMailLongPressMenu(mail)
        },
        onSelectionChanged = {
            updateSelectionBar()
        }
    )

    private val notifAdapter = NotificationAdapter { item ->
        if (item.isNew) {
            MailAndNotifRepository.markNotificationRead(item.id)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ARG_SHOW_ALERTS, showAlertsTab)
        outState.putBoolean(ARG_SEARCH_OPEN, isSearchOpen)
        outState.putString(ARG_ACTIVE_FOLDER, activeFolder.name)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        showAlertsTab = false
        isSearchOpen = savedInstanceState?.getBoolean(ARG_SEARCH_OPEN, false) ?: false
        savedInstanceState?.getString(ARG_ACTIVE_FOLDER)?.let { name ->
            activeFolder = runCatching { MailFolder.valueOf(name) }.getOrDefault(MailFolder.INBOX)
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backPressedCallback)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (116 * density).toInt()
        )

        binding.rvMails.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@MailFragment.adapter
        }
        binding.rvHubAlerts.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@MailFragment.notifAdapter
        }

        MailSwipeTouchHelper.attach(
            recyclerView = binding.rvMails,
            onSwipeRight = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                val wasTrash = item.isTrash
                MailAndNotifRepository.toggleTrash(item.id)
                GlassToast.show(
                    requireContext(),
                    if (wasTrash) "Restored from Trash" else "Moved to Trash"
                )
            },
            onSwipeLeft = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                val wasStarred = item.isStarred
                MailAndNotifRepository.toggleStar(item.id)
                if (activeFolder != MailFolder.STARRED && pos < adapter.itemCount) {
                    adapter.notifyItemChanged(pos)
                }
                GlassToast.show(
                    requireContext(),
                    if (wasStarred) "Removed star" else "Starred ★"
                )
            },
            rightLabel = { pos ->
                if (adapter.getItemAt(pos)?.isTrash == true) "Restore →" else "Trash →"
            },
            leftLabel = { pos ->
                if (adapter.getItemAt(pos)?.isStarred == true) "← Unstar" else "← Starred"
            },
            isRightDestructive = { pos ->
                adapter.getItemAt(pos)?.isTrash != true
            },
            isSwipeEnabled = { !adapter.isSelectionMode() }
        )

        binding.ptrMail.setOnRefreshListener {
            syncHub(showToast = true)
        }

        binding.btnComposeMail.setOnClickListener {
            ComposeMailBottomSheet.newInstance().show(parentFragmentManager, "compose_mail")
        }

        binding.btnSearchMail.setOnClickListener {
            Haptics.nav(it, dragging = false)
            setSearchVisible(!isSearchOpen, focus = !isSearchOpen)
        }

        binding.btnMarkAllAlertsRead.setOnClickListener { btn ->
            val tv = btn as? android.widget.TextView
            if (!btn.isEnabled) return@setOnClickListener
            btn.isEnabled = false
            btn.alpha = 0.7f
            tv?.text = "Updating..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = MailAndNotifRepository.markAllNotificationsReadRemote()
                if (_binding == null || !isAdded) return@launch
                btn.isEnabled = true
                btn.alpha = 1f
                tv?.text = "Mark all read"
                res.onSuccess {
                    GlassToast.show(requireContext(), "All alerts marked read")
                }.onFailure {
                    GlassToast.show(requireContext(), "Could not update alerts")
                }
            }
        }

        binding.btnSelectAll.setOnClickListener {
            Haptics.nav(it, dragging = false)
            adapter.toggleSelectAllVisible()
        }

        binding.btnCancelSelection.setOnClickListener {
            Haptics.nav(it, dragging = false)
            adapter.clearSelection()
        }

        binding.btnBulkStar.setOnClickListener {
            val selected = adapter.getSelectedItems()
            if (selected.isEmpty()) return@setOnClickListener
            Haptics.confirm(it)
            val targetStar = !selected.all { m -> m.isStarred }
            MailAndNotifRepository.setMailsStar(selected.map { m -> m.id }, targetStar)
            GlassToast.show(
                requireContext(),
                if (targetStar) {
                    "Starred ${selected.size} ${pluralMessage(selected.size)}"
                } else {
                    "Removed star from ${selected.size} ${pluralMessage(selected.size)}"
                }
            )
            adapter.clearSelection()
        }

        binding.btnBulkTrash.setOnClickListener {
            val selected = adapter.getSelectedItems()
            if (selected.isEmpty()) return@setOnClickListener
            Haptics.confirm(it)
            val moveToTrash = activeFolder != MailFolder.TRASH
            MailAndNotifRepository.setMailsTrash(selected.map { m -> m.id }, moveToTrash)
            GlassToast.show(
                requireContext(),
                if (moveToTrash) {
                    "Moved ${selected.size} ${pluralMessage(selected.size)} to Trash"
                } else {
                    "Restored ${selected.size} ${pluralMessage(selected.size)}"
                }
            )
            adapter.clearSelection()
        }

        binding.btnBulkDelete.setOnClickListener {
            val ids = adapter.getSelectedIds()
            if (ids.isEmpty() || isDeletingPermanently) return@setOnClickListener
            confirmPermanentDelete(ids)
        }

        binding.hubTabMail.setOnClickListener { selectHubTab(alerts = false) }
        binding.hubTabAlerts.setOnClickListener { selectHubTab(alerts = true) }

        binding.tabInbox.setOnClickListener { selectFolder(MailFolder.INBOX) }
        binding.tabSent.setOnClickListener { selectFolder(MailFolder.SENT) }
        binding.tabStarred.setOnClickListener { selectFolder(MailFolder.STARRED) }
        binding.tabTrash.setOnClickListener { selectFolder(MailFolder.TRASH) }

        binding.etSearchMail.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                refreshCurrentTab()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    MailAndNotifRepository.mails.collect {
                        updateHubTabCounts()
                        if (!showAlertsTab) refreshCurrentTab()
                    }
                }
                launch {
                    MailAndNotifRepository.notifications.collect {
                        updateHubTabCounts()
                        if (showAlertsTab) refreshCurrentTab()
                    }
                }
            }
        }

        val hasSavedScroll = ScrollStateRegistry.hasSavedState(scrollKeyForFolder(activeFolder))
        adapter.setSkipEntranceAnimations(
            hasSavedScroll || MailAndNotifRepository.mails.value.isNotEmpty()
        )
        binding.hubSwitcherRow.visibility = View.GONE
        binding.btnMarkAllAlertsRead.visibility = View.GONE
        binding.rvHubAlerts.visibility = View.GONE
        setSearchVisible(isSearchOpen, focus = false)
        selectHubTab(alerts = false)
        if (hasSavedScroll) {
            ScrollStateRegistry.restoreTree(scrollKeyForFolder(activeFolder), binding.root)
        }
        syncHub(showToast = false)

        if (savedInstanceState == null) {
            val openMailId = arguments?.getString(ARG_OPEN_MAIL_ID).orEmpty().trim()
            if (openMailId.isNotBlank()) {
                view.post {
                    if (_binding != null && isAdded) {
                        MailAndNotifRepository.markRead(openMailId)
                        MailDetailBottomSheet.newInstance(openMailId)
                            .show(parentFragmentManager, "mail_detail")
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncHub(showToast = false)
    }

    private fun setSearchVisible(visible: Boolean, focus: Boolean) {
        isSearchOpen = visible
        if (_binding == null) return
        val ctx = requireContext()
        val btn = binding.btnSearchMail
        val et = binding.etSearchMail

        // Match Faculty / HOD / AI Admin header search visual state across all 5 themes
        btn.setTag(DesignR.id.tag_neu_dark_applied, null)
        btn.setTag(DesignR.id.tag_neu_light_applied, null)
        btn.setBackgroundResource(
            if (visible) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill
        )
        btn.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(
                ctx,
                if (visible) DesignR.color.mobile_color_on_inverse_surface else DesignR.color.mobile_color_on_surface
            )
        )
        ThemeManager.applyAppearanceToTree(btn)
        com.edusync.core.designsystem.glass.GlassRimHelper.applyToTree(btn)

        // Subtle GPU-only pop on the search icon when toggled
        btn.animate().cancel()
        btn.scaleX = 0.88f
        btn.scaleY = 0.88f
        btn.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
            .start()

        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        et.animate().cancel()
        if (visible) {
            if (et.visibility != View.VISIBLE) {
                val shiftPx = 8f * resources.displayMetrics.density
                et.alpha = 0f
                et.translationY = -shiftPx
                et.visibility = View.VISIBLE
                et.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
                    .start()
            } else {
                et.alpha = 1f
                et.translationY = 0f
            }
            if (focus) {
                et.requestFocus()
                et.post { imm?.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT) }
            }
        } else {
            imm?.hideSoftInputFromWindow(et.windowToken, 0)
            if (et.text.isNotEmpty()) {
                et.setText("")
            }
            searchQuery = ""
            if (et.visibility == View.VISIBLE) {
                val shiftPx = 6f * resources.displayMetrics.density
                et.animate()
                    .alpha(0f)
                    .translationY(-shiftPx)
                    .setDuration(140L)
                    .setInterpolator(com.edusync.core.designsystem.glass.Motion.EMPHASIZED_DECELERATE)
                    .withEndAction {
                        if (_binding != null && !isSearchOpen) {
                            et.visibility = View.GONE
                            et.alpha = 1f
                            et.translationY = 0f
                        }
                    }
                    .start()
            } else {
                et.visibility = View.GONE
            }
            refreshCurrentTab()
        }
    }

    private fun showMailLongPressMenu(mail: MailItem) {
        if (!isAdded) return
        val starOption = if (mail.isStarred) "Remove Star" else "Star Message"
        val trashOption = if (mail.isTrash) "Restore from Trash" else "Move to Trash"
        val options = listOf(
            "Select Multiple",
            starOption,
            trashOption,
            "Delete Permanently"
        )
        val preview = mail.subject.ifBlank { "Message" }
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = preview,
            subtitle = if (mail.isSentByMe) "To: ${mail.recipient.name}" else "From: ${mail.sender.name}",
            options = options
        ) { idx, _ ->
            if (!isAdded || _binding == null) return@show
            when (idx) {
                0 -> adapter.enterSelection(mail.id)
                1 -> {
                    MailAndNotifRepository.toggleStar(mail.id)
                    GlassToast.show(
                        requireContext(),
                        if (mail.isStarred) "Removed star" else "Starred ★"
                    )
                }
                2 -> {
                    MailAndNotifRepository.toggleTrash(mail.id)
                    GlassToast.show(
                        requireContext(),
                        if (mail.isTrash) "Restored from Trash" else "Moved to Trash"
                    )
                }
                3 -> confirmPermanentDelete(listOf(mail.id))
            }
        }
    }

    private fun confirmPermanentDelete(mailIds: List<String>) {
        if (!isAdded || mailIds.isEmpty()) return
        val count = mailIds.size
        val title = if (count == 1) "Delete Permanently?" else "Delete $count Messages?"
        val subtitle = "This removes ${if (count == 1) "the message" else "these messages"} permanently from your account and cannot be undone."
        val actionLabel = if (count == 1) "Yes, Delete Permanently" else "Yes, Delete $count Permanently"

        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = title,
            subtitle = subtitle,
            options = listOf(actionLabel)
        ) { _, _ ->
            executePermanentDelete(mailIds)
        }
    }

    private fun executePermanentDelete(mailIds: List<String>) {
        if (isDeletingPermanently || _binding == null || !isAdded) return
        isDeletingPermanently = true
        binding.btnBulkDelete.isEnabled = false
        binding.btnBulkDelete.alpha = 0.6f
        binding.btnBulkDelete.text = "Deleting..."

        viewLifecycleOwner.lifecycleScope.launch {
            val res = MailAndNotifRepository.deleteMailsPermanentlyRemote(mailIds)
            if (_binding == null || !isAdded) return@launch
            isDeletingPermanently = false
            binding.btnBulkDelete.isEnabled = true
            binding.btnBulkDelete.alpha = 1f
            binding.btnBulkDelete.text = "Delete Forever"

            res.onSuccess { deletedCount ->
                val noun = pluralMessage(deletedCount)
                val msg = if (deletedCount < mailIds.size) {
                    "Deleted $deletedCount of ${mailIds.size} ${pluralMessage(mailIds.size)}"
                } else {
                    "Permanently deleted $deletedCount $noun"
                }
                GlassToast.show(requireContext(), msg)
                adapter.clearSelection()
                refreshCurrentTab()
            }.onFailure { err ->
                val detail = err.message.orEmpty()
                val msg = if (detail.contains("HTTP 404")) {
                    "Permanent delete endpoint not deployed yet"
                } else {
                    "Could not delete message right now"
                }
                GlassToast.show(requireContext(), msg)
            }
        }
    }

    private fun updateSelectionBar() {
        if (_binding == null) return
        val active = !showAlertsTab && adapter.isSelectionMode()
        backPressedCallback.isEnabled = active
        binding.selectionActionBar.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) return

        val selected = adapter.getSelectedItems()
        val count = selected.size
        binding.tvSelectionCount.text = "$count selected"

        val visibleCount = adapter.itemCount
        binding.btnSelectAll.text = if (visibleCount > 0 && count == visibleCount) "Clear All" else "Select All"

        val allStarred = count > 0 && selected.all { it.isStarred }
        binding.btnBulkStar.text = if (allStarred) "☆ Unstar" else "★ Star"
        binding.btnBulkTrash.text = if (activeFolder == MailFolder.TRASH) "Restore" else "Trash"
    }

    private fun pluralMessage(count: Int): String = if (count == 1) "message" else "messages"

    private fun updateHubTabCounts() {
        if (_binding == null) return
        val unreadMail = MailAndNotifRepository.mails.value.count { !it.isTrash && !it.isSentByMe && !it.isRead }
        val unreadAlerts = MailAndNotifRepository.notifications.value.count { it.isNew }
        binding.hubTabMail.text = if (unreadMail > 0) "Mail ($unreadMail)" else "Mail"
        binding.hubTabAlerts.text = if (unreadAlerts > 0) "Alerts ($unreadAlerts)" else "Alerts"
    }

    private fun selectHubTab(alerts: Boolean) {
        showAlertsTab = false
        binding.hubSwitcherRow.visibility = View.GONE
        binding.btnMarkAllAlertsRead.visibility = View.GONE
        binding.mailFoldersRow.visibility = View.VISIBLE
        binding.rvMails.visibility = View.VISIBLE
        binding.rvHubAlerts.visibility = View.GONE
        binding.etSearchMail.hint = "Search messages, faculty, subjects..."
        updateFolderChrome()
        updateSelectionBar()
        refreshCurrentTab()
    }

    private fun updateFolderChrome() {
        if (_binding == null) return
        binding.tvHubTitle.text = when (activeFolder) {
            MailFolder.INBOX -> "Inbox"
            MailFolder.SENT -> "Sent"
            MailFolder.STARRED -> "Starred"
            MailFolder.TRASH -> "Trash"
        }
        val showCompose = activeFolder == MailFolder.INBOX || activeFolder == MailFolder.SENT
        binding.btnComposeMail.visibility = if (showCompose) View.VISIBLE else View.GONE
    }

    private fun syncHub(showToast: Boolean) {
        if (!isAdded || _binding == null) return
        val hasCachedAny = MailAndNotifRepository.mails.value.isNotEmpty()
        val hasCachedInFolder = MailAndNotifRepository.mailsInFolder(activeFolder, searchQuery).isNotEmpty()
        val showSkeleton = !showAlertsTab && !hasSyncedOnce && !hasCachedAny && !hasCachedInFolder
        if (showSkeleton) {
            isInitialSyncInFlight = true
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.mailSkeletonOverlay.root,
                emptyView = binding.emptyMailState,
                contentView = binding.rvMails
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MailAndNotifRepository.syncFromBackend()
            if (_binding == null || !isAdded) return@launch
            hasSyncedOnce = true
            isInitialSyncInFlight = false
            binding.ptrMail.finishRefreshing()
            updateHubTabCounts()
            refreshCurrentTab()
            if (showToast) {
                val msg = if (result.isSuccess) {
                    if (showAlertsTab) "Alerts synced" else "Inbox synced"
                } else {
                    "Could not sync right now"
                }
                GlassToast.show(requireContext(), msg)
            }
        }
    }

    private fun selectFolder(folder: MailFolder) {
        if (activeFolder != folder) {
            _binding?.root?.let { ScrollStateRegistry.saveTree(scrollKeyForFolder(activeFolder), it) }
            adapter.clearSelection()
            // New folder selection resets cleanly to top
            binding.rvMails.scrollToPosition(0)
        }
        activeFolder = folder
        listOf(
            binding.tabInbox to MailFolder.INBOX,
            binding.tabSent to MailFolder.SENT,
            binding.tabStarred to MailFolder.STARRED,
            binding.tabTrash to MailFolder.TRASH
        ).forEach { (tabView, f) ->
            ThemeManager.applySelectableTab(tabView, selected = f == folder)
        }
        updateFolderChrome()
        updateSelectionBar()
        refreshCurrentTab()
    }

    private fun refreshCurrentTab() {
        if (_binding == null) return
        val items = MailAndNotifRepository.mailsInFolder(activeFolder, searchQuery)
        if (isInitialSyncInFlight && items.isEmpty()) {
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.mailSkeletonOverlay.root,
                emptyView = binding.emptyMailState,
                contentView = binding.rvMails
            )
            return
        }
        adapter.submitList(items)
        updateSelectionBar()

        val hasSearch = searchQuery.isNotBlank()
        val (badge, title, subtitle) = when {
            hasSearch -> Triple(
                "SEARCH",
                "No matching messages",
                "Try a different keyword or clear the search bar."
            )
            activeFolder == MailFolder.INBOX -> Triple(
                "INBOX",
                "Your inbox is clear",
                "Messages and classroom invites from faculty will appear here."
            )
            activeFolder == MailFolder.SENT -> Triple(
                "SENT",
                "No sent messages yet",
                "Messages you send to faculty or classmates will show up here."
            )
            activeFolder == MailFolder.STARRED -> Triple(
                "STARRED",
                "No starred messages",
                "Swipe left on any message or tap ★ to keep important notes here."
            )
            else -> Triple(
                "TRASH",
                "Trash is empty",
                "Messages moved to Trash stay here until deleted permanently."
            )
        }
        binding.emptyMailState.configure(
            badge = badge,
            title = title,
            subtitle = subtitle
        )
        val state = if (items.isEmpty()) ScreenUiState.Empty else ScreenUiState.Success(items)
        ScreenStateRenderer.apply(
            state = state,
            loadingView = binding.mailSkeletonOverlay.root,
            emptyView = binding.emptyMailState,
            contentView = binding.rvMails
        )
    }

    private fun scrollKeyForFolder(folder: MailFolder): String = "student_mail_${folder.name}"

    override fun onDestroyView() {
        _binding?.root?.let { ScrollStateRegistry.saveTree(scrollKeyForFolder(activeFolder), it) }
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_SHOW_ALERTS = "arg_show_alerts"
        private const val ARG_SEARCH_OPEN = "arg_search_open"
        private const val ARG_ACTIVE_FOLDER = "arg_active_folder"
        private const val ARG_OPEN_MAIL_ID = "arg_open_mail_id"

        fun newInstance(showAlerts: Boolean = false, openMailId: String? = null) = MailFragment().apply {
            arguments = bundleOf(
                ARG_SHOW_ALERTS to showAlerts,
                ARG_OPEN_MAIL_ID to openMailId.orEmpty()
            )
        }
    }
}
