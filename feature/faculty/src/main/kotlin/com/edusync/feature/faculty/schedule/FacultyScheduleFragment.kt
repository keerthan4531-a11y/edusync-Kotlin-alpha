package com.edusync.feature.faculty.schedule

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.FacultyScheduleSlot
import com.edusync.core.model.ScheduleSessionType
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyScheduleFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedDay: String = "Monday"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.tvTitle.text = "Timetable Management"
        binding.tvSubtitle.text = "Mon–Fri periods, labs, tutorials & CRUD slots"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Slot"
        binding.btnAction.setOnClickListener { showAddOrEditSlotSheet(null) }
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = FacultyUiHelpers.dp(ctx, 6),
            minBottomPad = FacultyUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        FacultyUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search subject, room or session type..."
        ) { query ->
            searchQuery = query
            renderSlots()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderSlots() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FacultyRepository.scheduleState.collect {
                    if (_binding != null) renderSlots()
                }
            }
        }

        renderDays()
        renderSlots()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderSlots()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun renderDays() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday").forEach { day ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, day.take(3), selected = day == selectedDay) {
                    selectedDay = day
                    renderDays()
                    renderSlots()
                }
            )
        }
    }

    private fun renderSlots() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        val slots = FacultyRepository.scheduleForDay(selectedDay).filter { slot ->
            searchQuery.isEmpty() ||
                slot.subject.contains(searchQuery, ignoreCase = true) ||
                slot.room.contains(searchQuery, ignoreCase = true) ||
                slot.timeRange.contains(searchQuery, ignoreCase = true) ||
                slot.type.name.contains(searchQuery, ignoreCase = true)
        }

        FacultyUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = slots.isEmpty(),
            badge = "TIMETABLE",
            title = if (searchQuery.isNotEmpty()) "No Matching Sessions" else "No Sessions on $selectedDay",
            subtitle = if (searchQuery.isNotEmpty()) {
                "No $selectedDay sessions match \"$searchQuery\"."
            } else {
                "Add a lecture, lab, or tutorial slot for $selectedDay."
            },
            actionLabel = if (searchQuery.isNotEmpty()) "Clear Search" else "+ Add Slot"
        ) {
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
                binding.etSearch.setText("")
                renderSlots()
            } else {
                showAddOrEditSlotSheet(null)
            }
        }

        slots.forEach { slot ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showSlotActionSheet(slot) }
            }
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(FacultyUiHelpers.titleText(ctx, slot.subject, 15f))
            titleCol.addView(FacultyUiHelpers.subtitleText(ctx, slot.timeRange, 2))

            val typeColor = when (slot.type) {
                ScheduleSessionType.LECTURE -> DesignR.color.stage_1_color
                ScheduleSessionType.LAB -> DesignR.color.edusync_accent
                ScheduleSessionType.TUTORIAL -> DesignR.color.stage_2_color
                ScheduleSessionType.PROJECT -> DesignR.color.stage_3_color
                ScheduleSessionType.ACTIVITY -> DesignR.color.stage_4_color
            }
            val badge = TextView(ctx).apply {
                text = slot.type.name
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, typeColor))
                setPadding(
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5),
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5)
                )
            }

            topRow.addView(titleCol)
            topRow.addView(badge)
            card.addView(topRow)
            card.addView(FacultyUiHelpers.subtitleText(ctx, "Room: ${slot.room}  •  ${slot.studentCount} attendees  •  Tap to Edit/Delete", 8))
            binding.listContainer.addView(card)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showSlotActionSheet(slot: FacultyScheduleSlot) {
        val ctx = requireContext()
        FacultyUiHelpers.showChoiceSheet(
            context = ctx,
            title = slot.subject,
            subtitle = "${slot.dayOfWeek} · ${slot.timeRange} · ${slot.room}",
            options = listOf(
                "Edit Slot Details" to "Update subject, room, time, attendee count, or type",
                "Delete Slot" to "Remove this session from $selectedDay"
            ),
            destructiveIndex = 1
        ) { idx ->
            when (idx) {
                0 -> showAddOrEditSlotSheet(slot)
                1 -> {
                    FacultyRepository.deleteScheduleSlot(slot.id)
                    renderSlots()
                    GlassToast.show(ctx, "Deleted slot")
                }
            }
        }
    }

    private fun showAddOrEditSlotSheet(existing: FacultyScheduleSlot?) {
        val ctx = requireContext()
        val defaultCount = existing?.studentCount
            ?: FacultyRepository.classrooms().firstOrNull()?.studentCount?.coerceAtLeast(1)
            ?: 45
        val typeOptions = ScheduleSessionType.entries.map { it.name }
        val selectedIdx = existing?.let { ScheduleSessionType.entries.indexOf(it.type) } ?: 0

        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = if (existing == null) "Add Slot ($selectedDay)" else "Edit Slot ($selectedDay)",
            subtitle = "Configure schedule period & classroom headcount.",
            confirmLabel = "Save Slot",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("subject", "Subject", "e.g., CS-305 Compilers", existing?.subject.orEmpty()),
                FacultyUiHelpers.ModalField.Text("room", "Room / Lab", "e.g., Hall A-201", existing?.room ?: "Hall A-101"),
                FacultyUiHelpers.ModalField.Text("time", "Time Range", "09:00 AM - 09:50 AM", existing?.timeRange ?: "09:00 AM - 09:50 AM"),
                FacultyUiHelpers.ModalField.Text("count", "Expected Attendees", "1–500", defaultCount.toString(), InputType.TYPE_CLASS_NUMBER),
                FacultyUiHelpers.ModalField.Options("type", "Session Type", typeOptions, selectedIdx)
            )
        ) { values ->
            val subj = values["subject"].orEmpty()
            if (subj.isEmpty()) {
                GlassToast.show(ctx, "Enter subject name")
                return@showFormSheet false
            }
            val count = FacultyUiLogic.parsePositiveCount(values["count"].orEmpty(), 500)
            if (count == null) {
                GlassToast.show(ctx, "Enter valid attendee count (1–500)")
                return@showFormSheet false
            }
            val room = values["room"].orEmpty().ifEmpty { "Hall A-101" }
            val time = values["time"].orEmpty().ifEmpty { "09:00 AM - 09:50 AM" }
            val type = ScheduleSessionType.entries.firstOrNull { it.name == values["type"] } ?: ScheduleSessionType.LECTURE

            if (existing == null) {
                FacultyRepository.addScheduleSlot(selectedDay, time, subj, room, count, type)
                GlassToast.show(ctx, "Added slot to $selectedDay")
            } else {
                FacultyRepository.updateScheduleSlot(existing.id, subj, room, time, type, count)
                GlassToast.show(ctx, "Updated slot")
            }
            renderSlots()
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
