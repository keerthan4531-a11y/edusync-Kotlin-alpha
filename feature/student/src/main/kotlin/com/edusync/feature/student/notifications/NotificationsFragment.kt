package com.edusync.feature.student.notifications

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.MailSwipeTouchHelper
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.FragmentNotificationsBinding
import kotlinx.coroutines.launch

class NotificationsFragment : Fragment() {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!

    private val adapter = NotificationAdapter { item ->
        if (item.isNew) {
            MailAndNotifRepository.markNotificationRead(item.id)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        binding.rvNotifications.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@NotificationsFragment.adapter
        }

        // Slide left or right to remove a notification cleanly
        MailSwipeTouchHelper.attach(
            recyclerView = binding.rvNotifications,
            onSwipeRight = { pos -> removeNotificationAt(pos) },
            onSwipeLeft = { pos -> removeNotificationAt(pos) },
            rightLabel = { "Remove →" },
            leftLabel = { "← Remove" },
            isRightDestructive = { true },
            isLeftDestructive = { true }
        )

        binding.emptyNotifState.configure(
            badge = "ALL CAUGHT UP",
            title = "No notifications yet",
            subtitle = "Classroom reminders, XP awards, and announcements will appear here."
        )

        binding.ptrNotifications.setOnRefreshListener {
            refreshNotifications(showToast = true)
        }

        binding.btnMarkAllRead.setOnClickListener { btn ->
            if (!btn.isEnabled) return@setOnClickListener
            Haptics.confirm(btn)
            btn.isEnabled = false
            btn.alpha = 0.65f
            binding.tvMarkAllReadLabel.text = "Updating..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = MailAndNotifRepository.markAllNotificationsReadRemote()
                if (_binding == null || !isAdded) return@launch
                binding.tvMarkAllReadLabel.text = "Mark all read"
                updateHeaderActions()
                res.onSuccess {
                    GlassToast.show(requireContext(), "All notifications marked read")
                }.onFailure {
                    GlassToast.show(requireContext(), "Could not update notifications")
                }
            }
        }

        binding.btnClearAllNotifs.setOnClickListener { btn ->
            if (MailAndNotifRepository.notifications.value.isEmpty()) return@setOnClickListener
            Haptics.nav(btn, dragging = false)
            GlassOptionPickerBottomSheet.show(
                fragmentManager = parentFragmentManager,
                title = "Clear All Notifications?",
                subtitle = "Remove all notifications from your list.",
                options = listOf("Clear All")
            ) { _, _ ->
                if (!isAdded || _binding == null) return@show
                MailAndNotifRepository.clearAllNotifications()
                GlassToast.show(requireContext(), "Notifications cleared")
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                MailAndNotifRepository.notifications.collect { items ->
                    adapter.submitList(items)
                    binding.emptyNotifState.setEmptyVisible(items.isEmpty())
                    updateHeaderActions()
                }
            }
        }

        refreshNotifications(showToast = false)
    }

    private fun removeNotificationAt(pos: Int) {
        val item = adapter.getItemAt(pos) ?: return
        MailAndNotifRepository.deleteNotification(item.id)
        if (isAdded) {
            GlassToast.show(requireContext(), "Notification removed")
        }
    }

    private fun updateHeaderActions() {
        if (_binding == null) return
        val items = MailAndNotifRepository.notifications.value
        val unreadCount = items.count { it.isNew }
        val hasItems = items.isNotEmpty()
        val hasUnread = unreadCount > 0

        binding.tvNotifCount.visibility = if (hasUnread) View.VISIBLE else View.GONE
        binding.tvNotifCount.text = "$unreadCount unread"

        binding.notifActionsRow.visibility = if (hasItems) View.VISIBLE else View.GONE
        binding.btnMarkAllRead.isEnabled = hasUnread
        binding.btnMarkAllRead.alpha = if (hasUnread) 1f else 0.45f
        binding.btnClearAllNotifs.isEnabled = hasItems
        binding.btnClearAllNotifs.alpha = if (hasItems) 1f else 0.45f
    }

    override fun onResume() {
        super.onResume()
        refreshNotifications(showToast = false)
    }

    private fun refreshNotifications(showToast: Boolean) {
        if (!isAdded || _binding == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MailAndNotifRepository.syncFromBackend()
            if (_binding == null || !isAdded) return@launch
            binding.ptrNotifications.finishRefreshing()
            if (showToast) {
                val msg = if (result.isSuccess) {
                    "Notifications up to date"
                } else {
                    "Could not refresh notifications"
                }
                GlassToast.show(requireContext(), msg)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
