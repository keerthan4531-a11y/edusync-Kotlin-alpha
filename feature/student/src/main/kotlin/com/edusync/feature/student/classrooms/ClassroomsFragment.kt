package com.edusync.feature.student.classrooms

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.RemoteStudentAttendanceSummary
import com.edusync.core.data.remote.RemoteStudentInternalMark
import com.edusync.core.data.remote.RemoteStudentLeave
import com.edusync.core.data.remote.StudentAcademicsRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ClassroomItem
import com.edusync.core.model.PendingClassroomInvite
import com.edusync.feature.student.databinding.FragmentClassroomsBinding
import com.edusync.feature.student.databinding.ItemClassroomBinding
import kotlinx.coroutines.launch

class ClassroomsFragment : Fragment() {

    private var _binding: FragmentClassroomsBinding? = null
    private val binding get() = _binding!!

    private var isDailyAcademicsMode: Boolean = false
    private var filterIndex: Int = 0 // 0=All, 1=Enrolled, 2=Invitations
    private var dailyTabIndex: Int = 0 // 0=Attendance, 1=Internal Marks, 2=Leave / OD
    private var selectedLeaveType: String = "CASUAL"
    private var isSkeletonLoading: Boolean = false

    private val filterLabels = listOf("All", "Enrolled", "Invitations")

    private val dailyAcademicsBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (isDailyAcademicsMode) {
                isDailyAcademicsMode = false
                isEnabled = false
                syncVisibilityAndEmptyState()
            }
        }
    }

    private fun openClassroomDetail(classroom: ClassroomItem) {
        val parentId = (view?.parent as? ViewGroup)?.id ?: return
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(parentId, ClassroomDetailFragment.newInstance(classroom.id, classroom.name))
            .addToBackStack("classroom_detail")
            .commit()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentClassroomsBinding.inflate(inflater, container, false)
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

        binding.emptyClassroomsState.configure(
            badge = "CLASSROOMS",
            title = "No items in this view",
            subtitle = "Join a classroom with your faculty invite code or switch filter options.",
            actionLabel = "+ Join Code"
        ) {
            JoinClassroomBottomSheet().show(parentFragmentManager, "join_classroom")
        }

        binding.ptrClassrooms.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                if (isDailyAcademicsMode) {
                    loadDailyAcademicsTab()
                } else {
                    val showSkeleton = ClassroomRepository.classrooms.value.isEmpty()
                    if (showSkeleton) {
                        isSkeletonLoading = true
                        binding.emptyClassroomsState.setEmptyVisible(false)
                        com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper.setLoading(
                            skeletonView = binding.classroomsSkeletonOverlay.root,
                            loading = true,
                            contentView = binding.classroomsListContainer,
                            emptyView = binding.emptyClassroomsState
                        )
                    }
                    runCatching { ClassroomRepository.syncFromBackend() }
                    isSkeletonLoading = false
                    if (_binding != null) {
                        com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper.setLoading(
                            skeletonView = binding.classroomsSkeletonOverlay.root,
                            loading = false,
                            contentView = null
                        )
                    }
                }
                if (_binding != null && isAdded) {
                    syncVisibilityAndEmptyState()
                    binding.ptrClassrooms.finishRefreshing()
                    GlassToast.show(
                        requireContext(),
                        if (isDailyAcademicsMode) "Daily academics refreshed" else "Classrooms refreshed"
                    )
                }
            }
        }

        binding.btnJoinClass.setOnClickListener {
            Haptics.nav(it, dragging = false)
            JoinClassroomBottomSheet().show(parentFragmentManager, "join_classroom")
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, dailyAcademicsBackCallback)

        binding.cardDailyAcademics.setOnClickListener {
            Haptics.nav(it, dragging = false)
            isDailyAcademicsMode = true
            syncVisibilityAndEmptyState()
            renderDailyAcademicsTabs()
            loadDailyAcademicsTab()
        }

        binding.cardPendingInvitesBanner.setOnClickListener {
            Haptics.nav(it, dragging = false)
            filterIndex = 2
            syncVisibilityAndEmptyState()
        }

        binding.btnClassFilterDropdown.setOnClickListener { anchor ->
            Haptics.nav(anchor, dragging = false)
            val popup = PopupMenu(requireContext(), anchor)
            filterLabels.forEachIndexed { idx, label ->
                popup.menu.add(0, idx, idx, label)
            }
            popup.setOnMenuItemClickListener { item ->
                filterIndex = item.itemId
                binding.btnClassFilterDropdown.text = "${filterLabels[filterIndex]}  ▾"
                if (filterIndex == 2) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        runCatching { ClassroomRepository.syncFromBackend() }
                    }
                }
                syncVisibilityAndEmptyState()
                true
            }
            popup.show()
        }

        syncVisibilityAndEmptyState()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ClassroomRepository.classrooms.collect { list ->
                        renderClassrooms(list)
                        updateSummaryText(list.size, ClassroomRepository.pendingInvites.value.size)
                        syncVisibilityAndEmptyState()
                    }
                }
                launch {
                    ClassroomRepository.pendingInvites.collect { invites ->
                        renderPendingInvites(invites)
                        updateSummaryText(ClassroomRepository.classrooms.value.size, invites.size)
                        syncVisibilityAndEmptyState()
                    }
                }
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (isDailyAcademicsMode && (eventType == "ATTENDANCE_MARKED" || eventType == "MARK_UPDATED" || eventType == "LEAVE_REVIEWED")) {
                            loadDailyAcademicsTab()
                        }
                    }
                }
            }
        }
    }

    private fun syncVisibilityAndEmptyState() {
        val b = _binding ?: return
        dailyAcademicsBackCallback.isEnabled = isDailyAcademicsMode

        if (isDailyAcademicsMode) {
            // Hide entire Classrooms view and show full-screen Daily Academics view
            b.classroomsMainContent.visibility = View.GONE
            b.dailyAcademicsContainer.visibility = View.VISIBLE
        } else {
            b.dailyAcademicsContainer.visibility = View.GONE
            b.classroomsMainContent.visibility = View.VISIBLE
            b.btnClassFilterDropdown.text = "${filterLabels[filterIndex]}  ▾"

            val inviteCount = ClassroomRepository.pendingInvites.value.size
            val enrolledCount = ClassroomRepository.classrooms.value.size

            // Smart visibility: show filter pill only when > 1 enrolled course, invites exist, or filtered
            val showFilterPill = enrolledCount > 1 || inviteCount > 0 || filterIndex != 0
            b.btnClassFilterDropdown.visibility = if (showFilterPill) View.VISIBLE else View.GONE

            val showInvites = !isSkeletonLoading && (filterIndex == 0 || filterIndex == 2) && inviteCount > 0
            b.invitesSection.visibility = if (showInvites) View.VISIBLE else View.GONE
            val showEnrolled = filterIndex == 0 || filterIndex == 1
            b.tvEnrolledHeader.visibility = if (showEnrolled) View.VISIBLE else View.GONE
            b.classroomsListContainer.visibility = when {
                isSkeletonLoading -> View.GONE
                showEnrolled -> View.VISIBLE
                else -> View.GONE
            }

            val isEmpty = !isSkeletonLoading && when (filterIndex) {
                1 -> enrolledCount == 0
                2 -> inviteCount == 0
                else -> enrolledCount == 0 && inviteCount == 0
            }
            b.emptyClassroomsState.setEmptyVisible(isEmpty)
        }
    }

    private fun updateSummaryText(@Suppress("UNUSED_PARAMETER") enrolledCount: Int, pendingInvitesCount: Int) {
        val b = _binding ?: return
        if (pendingInvitesCount > 0) {
            val inviteLabel = if (pendingInvitesCount == 1) "Pending Invite" else "Pending Invites"
            b.tvClassroomsSummary.text = "$pendingInvitesCount $inviteLabel"
            b.cardPendingInvitesBanner.visibility = View.VISIBLE
        } else {
            b.cardPendingInvitesBanner.visibility = View.GONE
        }
    }

    private fun renderClassrooms(list: List<ClassroomItem>) {
        val b = _binding ?: return
        val ctx = context ?: return
        val container = b.classroomsListContainer
        container.removeAllViews()
        if (list.isEmpty()) return

        val inflater = LayoutInflater.from(ctx)
        list.forEach { item ->
            val cardBinding = ItemClassroomBinding.inflate(inflater, container, false)
            cardBinding.tvClassName.text = item.name
            cardBinding.tvClassCode.visibility = View.GONE
            cardBinding.tvClassFaculty.text = item.facultyName

            val initials = item.facultyName
                .split(" ")
                .filter { it.isNotBlank() && !it.endsWith(".") }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "ED" }
            cardBinding.tvFacultyAvatar.text = initials

            val attPct = item.attendancePercent
            if (attPct != null) {
                cardBinding.tvAttendancePill.text = "$attPct% Attendance"
                cardBinding.tvAttendancePill.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        when {
                            attPct >= 75 -> DesignR.color.stage_3_color
                            attPct >= 60 -> DesignR.color.xp_gold
                            else -> DesignR.color.color_danger_action
                        }
                    )
                )
                cardBinding.tvAttendancePill.visibility = View.VISIBLE
                cardBinding.tvAttSeparator.visibility = View.VISIBLE
            } else {
                cardBinding.tvAttendancePill.visibility = View.GONE
                cardBinding.tvAttSeparator.visibility = View.GONE
            }

            val taskCount = item.assignmentCount
            val taskLabel = if (taskCount == 1) "Assignment" else "Assignments"
            cardBinding.tvDuePill.text = "$taskCount $taskLabel"
            cardBinding.tvDuePill.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (taskCount > 0) DesignR.color.edusync_accent
                    else DesignR.color.mobile_color_on_surface_secondary
                )
            )

            cardBinding.root.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openClassroomDetail(item)
            }
            container.addView(cardBinding.root)
        }
        container.post {
            if (_binding != null && isAdded) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    private fun renderDailyAcademicsTabs() {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.dailyAcademicsTabRow.removeAllViews()
        listOf("Attendance", "Internal Marks", "Leave / OD").forEachIndexed { idx, label ->
            val selected = idx == dailyTabIndex
            binding.dailyAcademicsTabRow.addView(TextView(ctx).apply {
                text = label
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    dailyTabIndex = idx
                    renderDailyAcademicsTabs()
                    loadDailyAcademicsTab()
                }
            })
        }
        binding.dailyAcademicsTabRow.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.dailyAcademicsTabRow)
                GlassRimHelper.applyToTree(binding.dailyAcademicsTabRow)
            }
        }
    }

    private fun loadDailyAcademicsTab() {
        viewLifecycleOwner.lifecycleScope.launch {
            when (dailyTabIndex) {
                0 -> {
                    val res = StudentAcademicsRemoteApi.fetchAttendance()
                    if (_binding == null || !isDailyAcademicsMode) return@launch
                    renderAttendance(res.getOrNull(), res.exceptionOrNull()?.message)
                }
                1 -> {
                    val res = StudentAcademicsRemoteApi.fetchMarks()
                    if (_binding == null || !isDailyAcademicsMode) return@launch
                    renderMarks(res.getOrDefault(emptyList()), res.exceptionOrNull()?.message)
                }
                else -> {
                    val res = StudentAcademicsRemoteApi.fetchMyLeaves()
                    if (_binding == null || !isDailyAcademicsMode) return@launch
                    renderLeaves(res.getOrDefault(emptyList()), res.exceptionOrNull()?.message)
                }
            }
            _binding?.dailyAcademicsContent?.post {
                if (_binding != null) {
                    ThemeManager.applyAppearanceToTree(binding.dailyAcademicsContent)
                    GlassRimHelper.applyToTree(binding.dailyAcademicsContent)
                }
            }
        }
    }

    private fun renderAttendance(summary: RemoteStudentAttendanceSummary?, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val danger = ContextCompat.getColor(ctx, DesignR.color.color_danger_action)

        binding.dailyAcademicsContent.removeAllViews()
        if (summary == null) {
            binding.dailyAcademicsContent.addView(TextView(ctx).apply {
                text = error ?: "Sign in to view live attendance."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        val overallCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        overallCard.addView(TextView(ctx).apply {
            text = "Overall Attendance: ${summary.overallPercent}%"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (summary.overallTotal > 0 && summary.overallPercent < 75.0) danger else onSurface)
        })
        overallCard.addView(TextView(ctx).apply {
            text = "${summary.overallAttended} / ${summary.overallTotal} sessions attended"
            textSize = 12f
            setTextColor(secondary)
        })
        binding.dailyAcademicsContent.addView(overallCard)

        if (summary.classrooms.isEmpty()) {
            binding.dailyAcademicsContent.addView(TextView(ctx).apply {
                text = "Join a classroom to see live subject-wise attendance."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        summary.classrooms.forEach { c ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(TextView(ctx).apply {
                text = c.classroomName
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            left.addView(TextView(ctx).apply {
                text = "${c.attended} / ${c.total} classes"
                textSize = 12f
                setTextColor(secondary)
            })
            val badge = TextView(ctx).apply {
                text = "${c.percent}% (${c.status})"
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (c.status == "LOW") danger else onSurface)
            }
            card.addView(left)
            card.addView(badge)
            binding.dailyAcademicsContent.addView(card)
        }
    }

    private fun renderMarks(marks: List<RemoteStudentInternalMark>, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        binding.dailyAcademicsContent.removeAllViews()
        if (marks.isEmpty()) {
            binding.dailyAcademicsContent.addView(TextView(ctx).apply {
                text = error ?: "No internal marks published yet."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        marks.forEach { m ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(TextView(ctx).apply {
                text = m.examType
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            left.addView(TextView(ctx).apply {
                text = "Updated ${m.updatedAt}"
                textSize = 11.5f
                setTextColor(secondary)
            })
            card.addView(left)
            card.addView(TextView(ctx).apply {
                text = "${m.marks} / ${m.maxMarks}"
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            binding.dailyAcademicsContent.addView(card)
        }
    }

    private fun renderLeaves(leaves: List<RemoteStudentLeave>, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val danger = ContextCompat.getColor(ctx, DesignR.color.color_danger_action)
        val dp: (Int) -> Int = { (it * density).toInt() }

        binding.dailyAcademicsContent.removeAllViews()

        val form = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(18), dp(16), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        fun overlineLabel(text: String, topMarginDp: Int = 0) = TextView(ctx).apply {
            this.text = text
            textSize = 10f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(topMarginDp)
                bottomMargin = dp(6)
                marginStart = dp(2)
            }
        }

        form.addView(TextView(ctx).apply {
            text = "Request Leave / OD"
            textSize = 15.5f
            letterSpacing = -0.015f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
        })
        form.addView(TextView(ctx).apply {
            text = "Submit a request directly to your faculty advisor."
            textSize = 12f
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(2)
                bottomMargin = dp(14)
            }
        })

        // Leave Type Dropdown (default: CASUAL)
        val leaveTypes = listOf("CASUAL", "MEDICAL", "OD")
        form.addView(overlineLabel("LEAVE TYPE"))
        val btnLeaveType = TextView(ctx).apply {
            text = "$selectedLeaveType  ▾"
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { anchor ->
                Haptics.nav(anchor, dragging = false)
                val popup = PopupMenu(ctx, anchor)
                leaveTypes.forEachIndexed { idx, option ->
                    popup.menu.add(0, idx, idx, option)
                }
                popup.setOnMenuItemClickListener { item ->
                    selectedLeaveType = leaveTypes[item.itemId]
                    text = "$selectedLeaveType  ▾"
                    true
                }
                popup.show()
            }
        }
        form.addView(btnLeaveType)

        // Dates field
        form.addView(overlineLabel("DATES", topMarginDp = 12))
        val etDates = EditText(ctx).apply {
            hint = "e.g., Dec 22 - Dec 23"
            setTextColor(onSurface)
            setHintTextColor(secondary)
            textSize = 14f
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        form.addView(etDates)

        // Reason field
        form.addView(overlineLabel("REASON", topMarginDp = 12))
        val etReason = EditText(ctx).apply {
            hint = "Enter reason for leave / OD..."
            setTextColor(onSurface)
            setHintTextColor(secondary)
            textSize = 14f
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        form.addView(etReason)

        // Submit button with inline loading spinner animation
        val submitBtnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
            isClickable = true
            isFocusable = true
            setPadding(dp(18), dp(12), dp(18), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        val submitSpinner = ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            indeterminateTintList = android.content.res.ColorStateList.valueOf(onInverse)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginEnd = dp(8)
            }
        }
        val submitLabel = TextView(ctx).apply {
            text = "Submit Leave / OD Request"
            textSize = 13.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onInverse)
        }
        submitBtnRow.addView(submitSpinner)
        submitBtnRow.addView(submitLabel)

        submitBtnRow.setOnClickListener {
            if (!submitBtnRow.isEnabled) return@setOnClickListener
            Haptics.confirm(it)
            val dates = etDates.text?.toString()?.trim().orEmpty()
            val reason = etReason.text?.toString()?.trim().orEmpty()
            if (dates.isBlank() || reason.isBlank()) {
                GlassToast.show(ctx, "Enter dates and reason")
                return@setOnClickListener
            }
            submitBtnRow.isEnabled = false
            submitBtnRow.animate().alpha(0.78f).scaleX(0.985f).scaleY(0.985f).setDuration(120L).start()
            submitSpinner.visibility = View.VISIBLE
            submitLabel.text = "Submitting..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = StudentAcademicsRemoteApi.submitLeave(selectedLeaveType, dates, reason)
                if (_binding == null || !isAdded) return@launch
                submitSpinner.visibility = View.GONE
                submitBtnRow.isEnabled = true
                submitBtnRow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
                submitLabel.text = "Submit Leave / OD Request"
                res.onSuccess {
                    etDates.text?.clear()
                    etReason.text?.clear()
                    GlassToast.show(ctx, "Leave request submitted!")
                    loadDailyAcademicsTab()
                }.onFailure { err ->
                    GlassToast.show(ctx, err.message ?: "Submit failed")
                }
            }
        }
        form.addView(submitBtnRow)
        binding.dailyAcademicsContent.addView(form)

        if (leaves.isEmpty()) {
            binding.dailyAcademicsContent.addView(TextView(ctx).apply {
                text = error ?: "No leave requests submitted yet."
                textSize = 13f
                setTextColor(secondary)
                setPadding(dp(4), dp(4), dp(4), dp(4))
            })
            return
        }

        binding.dailyAcademicsContent.addView(TextView(ctx).apply {
            text = "MY REQUESTS (${leaves.size})"
            textSize = 10.5f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        })

        leaves.forEach { l ->
            val rawStatus = l.status.trim().uppercase()
            val (statusText, statusColor) = when (rawStatus) {
                "PENDING" -> "Waiting for Faculty to approve" to accent
                "FORWARDED_TO_HOD", "FORWARDED" -> "Forwarded to HOD • Waiting for HOD to approve" to ContextCompat.getColor(ctx, DesignR.color.xp_gold)
                "APPROVED" -> "Approved" to accent
                "REJECTED" -> "Rejected" to danger
                else -> l.status.replace('_', ' ') to secondary
            }

            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            card.addView(TextView(ctx).apply {
                text = "${l.leaveType}  •  ${l.dates}"
                textSize = 14.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            card.addView(TextView(ctx).apply {
                text = statusText
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(statusColor)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(4)
                }
            })
            card.addView(TextView(ctx).apply {
                text = if (l.remarks.isNotBlank()) "${l.reason}\nRemarks: ${l.remarks}" else l.reason
                textSize = 12.5f
                setTextColor(secondary)
                setLineSpacing(0f, 1.18f)
            })
            binding.dailyAcademicsContent.addView(card)
        }
    }

    private fun renderPendingInvites(invites: List<PendingClassroomInvite>) {
        binding.invitesSection.removeAllViews()
        if (invites.isEmpty()) return

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val header = TextView(ctx).apply {
            text = "PENDING INVITATIONS (${invites.size})"
            textSize = 10.5f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setPadding((4 * density).toInt(), 0, 0, (10 * density).toInt())
        }
        binding.invitesSection.addView(header)

        invites.forEach { invite ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((18 * density).toInt(), (16 * density).toInt(), (18 * density).toInt(), (16 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * density).toInt() }
            }

            val title = TextView(ctx).apply {
                text = "${invite.classroomName} (${invite.classroomCode})"
                textSize = 15.5f
                letterSpacing = -0.015f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val sub = TextView(ctx).apply {
                text = "Invited by ${invite.facultyName}  •  ${invite.createdAt}"
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, (12 * density).toInt())
            }

            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            lateinit var acceptHandle: com.edusync.core.designsystem.UIengine.ActionLoadingHelper.LoadingActionHandle
            lateinit var declineHandle: com.edusync.core.designsystem.UIengine.ActionLoadingHelper.LoadingActionHandle
            acceptHandle = com.edusync.core.designsystem.UIengine.ActionLoadingHelper.createActionPill(
                ctx = ctx,
                text = "Accept",
                primary = true,
                fillWidth = false
            ) { handle ->
                handle.setLoading(true, "Joining...")
                declineHandle.container.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    val res = ClassroomRepository.respondInviteRemote(invite.requestId, true)
                    if (_binding == null || !isAdded) return@launch
                    handle.setLoading(false)
                    declineHandle.container.isEnabled = true
                    res.onSuccess {
                        GlassToast.show(requireContext(), "Joined ${invite.classroomName}")
                    }.onFailure { err ->
                        GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to join")
                    }
                }
            }
            declineHandle = com.edusync.core.designsystem.UIengine.ActionLoadingHelper.createActionPill(
                ctx = ctx,
                text = "Decline",
                primary = false,
                fillWidth = false
            ) { handle ->
                handle.setLoading(true, "Declining...")
                acceptHandle.container.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    val res = ClassroomRepository.respondInviteRemote(invite.requestId, false)
                    if (_binding == null || !isAdded) return@launch
                    handle.setLoading(false)
                    acceptHandle.container.isEnabled = true
                    res.onSuccess {
                        GlassToast.show(requireContext(), "Invitation declined")
                    }.onFailure { err ->
                        GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to decline")
                    }
                }
            }
            (declineHandle.container.layoutParams as? LinearLayout.LayoutParams)?.marginStart = (10 * density).toInt()
            actions.addView(acceptHandle.container)
            actions.addView(declineHandle.container)

            card.addView(title)
            card.addView(sub)
            card.addView(actions)
            binding.invitesSection.addView(card)
        }

        binding.invitesSection.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.invitesSection)
                GlassRimHelper.applyToTree(binding.invitesSection)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch {
            if (isDailyAcademicsMode) {
                loadDailyAcademicsTab()
            } else {
                runCatching { ClassroomRepository.syncFromBackend() }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
