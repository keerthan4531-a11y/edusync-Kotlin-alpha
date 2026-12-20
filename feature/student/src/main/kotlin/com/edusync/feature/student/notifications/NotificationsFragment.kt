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
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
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

        binding.emptyNotifState.configure(
            badge = "ALL CAUGHT UP",
            title = "No notifications yet",
            subtitle = "Classroom reminders, XP awards, and announcements will appear here."
        )

        binding.ptrNotifications.setOnRefreshListener {
            refreshNotifications(showToast = true)
        }

        binding.btnMarkAllRead.setOnClickListener {
            MailAndNotifRepository.markAllNotificationsRead()
            GlassToast.show(requireContext(), "All notifications marked read")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                MailAndNotifRepository.notifications.collect { items ->
                    adapter.submitList(items)
                    binding.emptyNotifState.setEmptyVisible(items.isEmpty())
                }
            }
        }

        // Always sync fresh notifications when opening the alerts center.
        refreshNotifications(showToast = false)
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
