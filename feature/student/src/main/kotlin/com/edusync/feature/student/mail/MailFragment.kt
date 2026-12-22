package com.edusync.feature.student.mail

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.MailSwipeTouchHelper
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.MailFolder
import com.edusync.feature.student.databinding.FragmentMailBinding
import com.edusync.feature.student.notifications.NotificationAdapter
import kotlinx.coroutines.launch

/**
 * Unified Mail & Alerts Hub for all roles (Student, Faculty, HOD, AI Admin).
 * Eliminates the split notification entry point while showing live unread counts on both tabs.
 */
class MailFragment : Fragment() {

    private var _binding: FragmentMailBinding? = null
    private val binding get() = _binding!!

    private var showAlertsTab = false
    private var activeFolder = MailFolder.INBOX
    private var searchQuery = ""

    private val adapter = MailAdapter(
        onClick = { mail ->
            MailAndNotifRepository.markRead(mail.id)
            MailDetailBottomSheet.newInstance(mail.id).show(parentFragmentManager, "mail_detail")
        },
        onToggleStar = { mail ->
            MailAndNotifRepository.toggleStar(mail.id)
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
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        showAlertsTab = savedInstanceState?.getBoolean(ARG_SHOW_ALERTS)
            ?: arguments?.getBoolean(ARG_SHOW_ALERTS, false)
            ?: false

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
            onSwipeRightStar = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                MailAndNotifRepository.toggleStar(item.id)
                GlassToast.show(requireContext(), if (item.isStarred) "Removed star" else "Starred ★")
            },
            onSwipeLeftArchive = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                MailAndNotifRepository.toggleTrash(item.id)
                GlassToast.show(requireContext(), if (item.isTrash) "Restored to Inbox" else "Archived / Moved to Trash")
            }
        )

        binding.ptrMail.setOnRefreshListener {
            syncHub(showToast = true)
        }

        binding.btnComposeMail.setOnClickListener {
            ComposeMailBottomSheet.newInstance().show(parentFragmentManager, "compose_mail")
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

        selectHubTab(alerts = showAlertsTab)
        syncHub(showToast = false)
    }

    override fun onResume() {
        super.onResume()
        syncHub(showToast = false)
    }

    private fun updateHubTabCounts() {
        if (_binding == null) return
        val unreadMail = MailAndNotifRepository.mails.value.count { !it.isTrash && !it.isSentByMe && !it.isRead }
        val unreadAlerts = MailAndNotifRepository.notifications.value.count { it.isNew }
        binding.hubTabMail.text = if (unreadMail > 0) "Mail ($unreadMail)" else "Mail"
        binding.hubTabAlerts.text = if (unreadAlerts > 0) "Alerts ($unreadAlerts)" else "Alerts"
    }

    private fun selectHubTab(alerts: Boolean) {
        showAlertsTab = alerts
        ThemeManager.applySelectableTab(binding.hubTabMail, selected = !alerts)
        ThemeManager.applySelectableTab(binding.hubTabAlerts, selected = alerts)
        updateHubTabCounts()

        binding.tvHubTitle.text = if (alerts) "Alerts" else "Mail"
        binding.btnComposeMail.visibility = if (alerts) View.GONE else View.VISIBLE
        binding.btnMarkAllAlertsRead.visibility = if (alerts) View.VISIBLE else View.GONE
        binding.mailFoldersRow.visibility = if (alerts) View.GONE else View.VISIBLE
        binding.rvMails.visibility = if (alerts) View.GONE else View.VISIBLE
        binding.rvHubAlerts.visibility = if (alerts) View.VISIBLE else View.GONE
        binding.etSearchMail.hint = if (alerts) {
            "Search alerts, classrooms, grades..."
        } else {
            "Search messages, faculty, subjects..."
        }
        refreshCurrentTab()
    }

    private fun syncHub(showToast: Boolean) {
        if (!isAdded || _binding == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MailAndNotifRepository.syncFromBackend()
            if (_binding == null || !isAdded) return@launch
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
        activeFolder = folder
        listOf(
            binding.tabInbox to MailFolder.INBOX,
            binding.tabSent to MailFolder.SENT,
            binding.tabStarred to MailFolder.STARRED,
            binding.tabTrash to MailFolder.TRASH
        ).forEach { (tabView, f) ->
            ThemeManager.applySelectableTab(tabView, selected = f == folder)
        }
        refreshCurrentTab()
    }

    private fun refreshCurrentTab() {
        if (_binding == null) return
        if (showAlertsTab) {
            val q = searchQuery.trim().lowercase()
            val items = MailAndNotifRepository.notifications.value.filter { n ->
                q.isEmpty() ||
                    n.title.lowercase().contains(q) ||
                    n.message.lowercase().contains(q) ||
                    n.category.lowercase().contains(q)
            }
            notifAdapter.submitList(items)
            binding.emptyMailState.configure(
                badge = "ALL CAUGHT UP",
                title = "No alerts yet",
                subtitle = "Classroom updates, classwork, grades, and approvals appear here instantly."
            )
            binding.emptyMailState.setEmptyVisible(items.isEmpty())
        } else {
            val items = MailAndNotifRepository.mailsInFolder(activeFolder, searchQuery)
            adapter.submitList(items)
            binding.emptyMailState.configure(
                badge = "CAMPUS MAIL",
                title = "No messages here",
                subtitle = "Try another folder, clear your search, or compose a new campus message.",
                actionLabel = "+ Compose"
            ) {
                ComposeMailBottomSheet.newInstance().show(parentFragmentManager, "compose_mail")
            }
            binding.emptyMailState.setEmptyVisible(items.isEmpty())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_SHOW_ALERTS = "arg_show_alerts"

        fun newInstance(showAlerts: Boolean = false) = MailFragment().apply {
            arguments = bundleOf(ARG_SHOW_ALERTS to showAlerts)
        }
    }
}
