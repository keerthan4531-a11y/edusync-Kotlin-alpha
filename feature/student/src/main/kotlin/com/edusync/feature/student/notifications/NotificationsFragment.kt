package com.edusync.feature.student.notifications

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ElasticOverscrollHelper
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.ScrollStateRegistry
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.NotificationItem
import com.edusync.feature.student.databinding.FragmentNotificationsBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class NotificationsFragment : Fragment() {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!

    private var displayedItems: List<NotificationItem> = emptyList()
    private var nextCursor: String? = null
    private var isLoadingMore = false
    private var isInitialLoadDone = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var uiState: ScreenUiState<List<NotificationItem>> = ScreenUiState.Loading
    private var hasAttachedOnce = false

    private val adapter = NotificationAdapter { item ->
        onNotificationClicked(item)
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

        val lm = LinearLayoutManager(requireContext())
        binding.rvNotifications.apply {
            layoutManager = lm
            adapter = this@NotificationsFragment.adapter
            ElasticOverscrollHelper.attach(this)
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0 || isLoadingMore || nextCursor.isNullOrBlank()) return
                    val total = lm.itemCount
                    val lastVisible = lm.findLastVisibleItemPosition()
                    if (total > 0 && lastVisible >= total - 4) {
                        loadNextPage()
                    }
                }
            })
        }

        attachSwipeToDismiss()

        // No "ALL CAUGHT UP" pill badge — clean minimal empty card centered in viewport
        binding.emptyNotifState.configure(
            badge = "",
            title = "No notifications yet",
            subtitle = "In-app messages, assignment deadlines, grades, and updates will appear here."
        )

        binding.ptrNotifications.setOnRefreshListener {
            loadPage(reset = true, showToast = true)
        }

        binding.btnRetryNotifs.setOnClickListener {
            Haptics.nav(it, dragging = false)
            loadPage(reset = true, showToast = false)
        }

        binding.btnMarkAllRead.setOnClickListener { btn ->
            if (!btn.isEnabled) return@setOnClickListener
            Haptics.confirm(btn)
            btn.isEnabled = false
            btn.alpha = 0.65f
            binding.tvMarkAllReadLabel.text = "Updating..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = MailAndNotifRepository.markAllNotificationsReadRemote("ALL")
                if (_binding == null || !isAdded) return@launch
                binding.tvMarkAllReadLabel.text = "Mark all read"
                displayedItems = displayedItems.map { it.copy(isNew = false) }
                renderList()
                res.onSuccess {
                    GlassToast.show(requireContext(), "All notifications marked read")
                }.onFailure {
                    GlassToast.show(requireContext(), "Could not update notifications")
                }
            }
        }

        binding.btnClearAllNotifs.setOnClickListener { btn ->
            if (displayedItems.isEmpty()) return@setOnClickListener
            Haptics.nav(btn, dragging = false)
            GlassOptionPickerBottomSheet.show(
                fragmentManager = parentFragmentManager,
                title = "Clear All Notifications?",
                subtitle = "Remove all notifications from your list.",
                options = listOf("Clear All")
            ) { _, _ ->
                if (!isAdded || _binding == null) return@show
                MailAndNotifRepository.clearAllNotifications()
                displayedItems = emptyList()
                nextCursor = null
                renderList()
                GlassToast.show(requireContext(), "Notifications cleared")
            }
        }

        val cachedItems = MailAndNotifRepository.notifications.value
        val hasSavedScroll = ScrollStateRegistry.hasSavedState(SCROLL_KEY)
        adapter.setSkipEntranceAnimations(hasSavedScroll || cachedItems.isNotEmpty())
        if (cachedItems.isNotEmpty()) {
            displayedItems = cachedItems
            isInitialLoadDone = true
            hasLoadError = false
            renderList()
            if (hasSavedScroll) {
                ScrollStateRegistry.restoreTree(SCROLL_KEY, binding.root)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                MailAndNotifRepository.notifications.collect { items ->
                    // Do not flash Empty state while the genuine first remote fetch is still in flight
                    if (isInitialLoadInFlight && items.isEmpty()) return@collect
                    displayedItems = items
                    if (items.isNotEmpty()) {
                        isInitialLoadDone = true
                        hasLoadError = false
                    }
                    renderList()
                }
            }
        }

        hasAttachedOnce = true
        loadPage(reset = true, showToast = false, forceSkeleton = false)
    }

    private fun attachSwipeToDismiss() {
        val callback = object : ItemTouchHelper.SimpleCallback(
            0,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int {
                return if (adapter.isHeader(vh.bindingAdapterPosition)) 0
                else super.getSwipeDirs(rv, vh)
            }

            override fun onMove(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val item = adapter.getItemAt(pos) ?: return
                dismissWithUndo(item)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(binding.rvNotifications)
    }

    private fun dismissWithUndo(item: NotificationItem) {
        val rootView = _binding?.root ?: return
        val removedLocally = MailAndNotifRepository.removeNotificationLocally(item.id)
        displayedItems = displayedItems.filterNot { it.id == item.id }
        renderList()

        var undone = false
        Snackbar.make(rootView, "Notification removed", Snackbar.LENGTH_LONG)
            .setAction("Undo") {
                undone = true
                if (removedLocally != null) {
                    MailAndNotifRepository.restoreNotificationLocally(
                        removedLocally.first,
                        removedLocally.second
                    )
                }
                displayedItems = MailAndNotifRepository.notifications.value
                renderList()
            }
            .addCallback(object : Snackbar.Callback() {
                override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                    if (!undone) {
                        MailAndNotifRepository.commitDeleteNotificationRemote(item.id)
                    }
                }
            })
            .show()
    }

    private fun onNotificationClicked(item: NotificationItem) {
        if (item.isNew) {
            MailAndNotifRepository.markNotificationRead(item.id)
            displayedItems = displayedItems.map {
                if (it.id == item.id) it.copy(isNew = false) else it
            }
            renderList()
        }

        // A) In-app Mail / Message notification -> navigate directly inside EduSync's Mail screen (ZERO Gmail)
        if (NotificationAdapter.isMailNotification(item)) {
            Haptics.nav(binding.root, dragging = false)
            parentFragmentManager.setFragmentResult(
                "edusync_agent_navigate",
                Bundle().apply {
                    putString("screen", "mail")
                    putString("target_type", "MESSAGE")
                    putString("target_id", item.targetId)
                }
            )
            return
        }

        // B) Standalone Alert notification -> centered glassmorphism reader dialog over Notifications
        showCenteredAlertReader(item)
    }

    private fun showCenteredAlertReader(item: NotificationItem) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val amber = ContextCompat.getColor(ctx, DesignR.color.xp_gold)

        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCanceledOnTouchOutside(true)
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }

        // Top row: Alert type badge + timestamp
        val badgeLabel = NotificationAdapter.alertBadgeLabel(item)
        val badgeColor = when (badgeLabel) {
            "Due Alert" -> amber
            "Grade" -> green
            else -> accent
        }
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(ctx).apply {
            text = badgeLabel
            textSize = 10.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(badgeColor)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        })
        topRow.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
        })
        topRow.addView(TextView(ctx).apply {
            text = NotificationAdapter.formatRelativeTime(item.createdAtIso, item.timeLabel)
            textSize = 11.5f
            setTextColor(secondary)
        })
        card.addView(topRow)

        // Bold Title
        card.addView(TextView(ctx).apply {
            text = item.title
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        })

        // Full untruncated body
        card.addView(TextView(ctx).apply {
            text = item.message
            textSize = 14f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        })

        // Structured detail pills if present (Actor / Category / Priority)
        val details = buildList {
            if (item.actorName.isNotBlank()) add(item.actorName)
            if (item.priority.equals("HIGH", ignoreCase = true)) add("High Priority")
        }
        if (details.isNotEmpty()) {
            val pillsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }
            details.forEachIndexed { idx, label ->
                pillsRow.addView(TextView(ctx).apply {
                    text = label
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < details.lastIndex) marginEnd = dp(8)
                    }
                })
            }
            card.addView(pillsRow)
        }

        // Actions row: Close + optional contextual primary action (ONLY when valid targetType + targetId exist)
        val actionsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }
        actionsRow.addView(TextView(ctx).apply {
            text = "Close"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(9), dp(16), dp(9))
            setOnClickListener { dialog.dismiss() }
        })

        val hasValidTarget = item.targetId.isNotBlank() &&
            item.targetType.uppercase() in setOf("ASSIGNMENT", "GRADE", "NOTICE")
        if (hasValidTarget) {
            val actionLabel = when (item.targetType.uppercase()) {
                "ASSIGNMENT" -> "Open Assignment"
                "GRADE" -> "View Classroom"
                else -> "View Classroom"
            }
            actionsRow.addView(TextView(ctx).apply {
                text = actionLabel
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onInverse)
                setBackgroundResource(DesignR.drawable.bg_primary_pill)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(9), dp(16), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10) }
                setOnClickListener {
                    dialog.dismiss()
                    parentFragmentManager.setFragmentResult(
                        "edusync_agent_navigate",
                        Bundle().apply {
                            putString("screen", "classrooms")
                            putString("target_type", item.targetType)
                            putString("target_id", item.targetId)
                        }
                    )
                }
            })
        }
        card.addView(actionsRow)

        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val widthPx = (resources.displayMetrics.widthPixels - dp(40)).coerceAtLeast(dp(260))
            setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.62f)
        }
        dialog.show()
    }

    private fun loadPage(reset: Boolean, showToast: Boolean, forceSkeleton: Boolean = false) {
        if (!isAdded || _binding == null) return
        val shouldShowSkeleton = reset && (forceSkeleton || (!isInitialLoadDone && displayedItems.isEmpty()))
        if (reset) {
            nextCursor = null
            hasLoadError = false
            if (shouldShowSkeleton) {
                isInitialLoadInFlight = true
                uiState = ScreenUiState.Loading
                binding.pbNotifLoading.visibility = View.GONE
                ScreenStateRenderer.apply(
                    state = uiState,
                    loadingView = binding.notifSkeletonOverlay.root,
                    emptyView = binding.emptyNotifState,
                    errorView = binding.notifErrorCard,
                    contentView = binding.rvNotifications
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MailAndNotifRepository.fetchNotificationsPageRemote(
                category = "ALL",
                cursor = null,
                limit = 20
            )
            if (_binding == null || !isAdded) return@launch
            isInitialLoadDone = true
            isInitialLoadInFlight = false
            binding.pbNotifLoading.visibility = View.GONE
            binding.ptrNotifications.finishRefreshing()

            result.onSuccess { page ->
                hasLoadError = false
                displayedItems = page.items
                nextCursor = page.nextCursor
                renderList()
                if (showToast) {
                    GlassToast.show(requireContext(), "Notifications up to date")
                }
            }.onFailure {
                // Keep cached notifications visible if present; only show Error card when list is empty
                hasLoadError = displayedItems.isEmpty()
                renderList()
                if (showToast) {
                    GlassToast.show(requireContext(), "Could not refresh notifications")
                }
            }
        }
    }

    private fun loadNextPage() {
        val cursor = nextCursor ?: return
        if (isLoadingMore) return
        isLoadingMore = true
        binding.pbNotifPaging.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MailAndNotifRepository.fetchNotificationsPageRemote(
                category = "ALL",
                cursor = cursor,
                limit = 20
            )
            isLoadingMore = false
            if (_binding == null || !isAdded) return@launch
            binding.pbNotifPaging.visibility = View.GONE
            result.onSuccess { page ->
                val existingIds = displayedItems.mapTo(HashSet()) { it.id }
                val fresh = page.items.filterNot { it.id in existingIds }
                displayedItems = displayedItems + fresh
                nextCursor = page.nextCursor
                renderList()
            }
        }
    }

    private fun renderList() {
        if (_binding == null) return
        val hasItems = displayedItems.isNotEmpty()
        val unreadCount = displayedItems.count { it.isNew }
        val hasUnread = unreadCount > 0

        uiState = when {
            isInitialLoadInFlight && !hasItems -> ScreenUiState.Loading
            hasLoadError && !hasItems -> ScreenUiState.Error("Couldn't load notifications.")
            !hasItems -> ScreenUiState.Empty
            else -> ScreenUiState.Success(displayedItems)
        }

        if (hasItems) {
            adapter.submitNotifications(displayedItems)
        } else if (uiState is ScreenUiState.Empty) {
            adapter.submitNotifications(emptyList())
        }

        binding.pbNotifLoading.visibility = View.GONE
        ScreenStateRenderer.apply(
            state = uiState,
            loadingView = binding.notifSkeletonOverlay.root,
            emptyView = binding.emptyNotifState,
            errorView = binding.notifErrorCard,
            contentView = binding.rvNotifications
        )

        binding.notifActionsRow.visibility = if (hasItems) View.VISIBLE else View.GONE
        binding.tvNotifCount.visibility = if (hasUnread) View.VISIBLE else View.GONE
        binding.tvNotifCount.text = "$unreadCount unread"

        binding.btnMarkAllRead.visibility = if (hasUnread) View.VISIBLE else View.GONE
        binding.btnMarkAllRead.isEnabled = hasUnread
        binding.btnMarkAllRead.alpha = if (hasUnread) 1f else 0.45f
        binding.btnClearAllNotifs.isEnabled = hasItems
        binding.btnClearAllNotifs.alpha = if (hasItems) 1f else 0.45f
    }

    override fun onResume() {
        super.onResume()
        // Silent background revalidation only — never flash skeleton when returning with cached/loaded state
        if (hasAttachedOnce && isInitialLoadDone) {
            loadPage(reset = true, showToast = false, forceSkeleton = false)
        }
    }

    override fun onDestroyView() {
        _binding?.root?.let { ScrollStateRegistry.saveTree(SCROLL_KEY, it) }
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val SCROLL_KEY = "student_notifications"
    }
}
