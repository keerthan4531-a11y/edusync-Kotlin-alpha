package com.edusync.feature.faculty.schedule

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.FacultyScheduleSlot
import com.edusync.core.model.ScheduleSessionType
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyScheduleFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedDay: String = "Monday"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Timetable Management"
        binding.tvSubtitle.text = "Mon–Fri periods, labs, tutorials & CRUD slots"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Slot"
        binding.btnAction.setOnClickListener { showAddOrEditSlotDialog(null) }
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        renderDays()
        renderSlots()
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
        val slots = FacultyRepository.scheduleForDay(selectedDay)

        if (slots.isEmpty()) {
            binding.listContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No sessions scheduled for $selectedDay. Tap + Add Slot."))
            return
        }

        slots.forEach { slot ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showAddOrEditSlotDialog(slot) }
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
    }

    private fun showAddOrEditSlotDialog(existing: FacultyScheduleSlot?) {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etSubject = EditText(ctx).apply {
            hint = "Subject (e.g., CS-305 Compilers)"
            if (existing != null) setText(existing.subject)
        }
        val etRoom = EditText(ctx).apply {
            hint = "Room (e.g., Hall A-201)"
            if (existing != null) setText(existing.room)
        }
        val etTime = EditText(ctx).apply {
            hint = "Time Range (e.g., 09:00 AM - 09:50 AM)"
            setText(existing?.timeRange ?: "09:00 AM - 09:50 AM")
        }
        val spinner = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, ScheduleSessionType.entries.map { it.name })
            if (existing != null) setSelection(ScheduleSessionType.entries.indexOf(existing.type))
        }
        layout.addView(etSubject)
        layout.addView(etRoom)
        layout.addView(etTime)
        layout.addView(spinner)

        val builder = AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "Add Slot ($selectedDay)" else "Edit Slot ($selectedDay)")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val subj = etSubject.text.toString().trim()
                val room = etRoom.text.toString().trim().ifEmpty { "Hall A-101" }
                val time = etTime.text.toString().trim().ifEmpty { "09:00 AM - 09:50 AM" }
                val type = ScheduleSessionType.entries[spinner.selectedItemPosition]
                if (subj.isNotEmpty()) {
                    if (existing == null) {
                        FacultyRepository.addScheduleSlot(selectedDay, time, subj, room, 45, type)
                        GlassToast.show(ctx, "Added slot to $selectedDay")
                    } else {
                        FacultyRepository.updateScheduleSlot(existing.id, subj, room, time, type)
                        GlassToast.show(ctx, "Updated slot")
                    }
                    renderSlots()
                }
            }
            .setNegativeButton("Cancel", null)

        if (existing != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                FacultyRepository.deleteScheduleSlot(existing.id)
                renderSlots()
                GlassToast.show(ctx, "Deleted slot")
            }
        }
        builder.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
