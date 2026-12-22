package com.edusync.feature.student.classrooms

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ClassroomItem
import com.edusync.feature.student.databinding.ItemClassroomBinding

class ClassroomAdapter(
    private val onClick: (ClassroomItem) -> Unit
) : RecyclerView.Adapter<ClassroomAdapter.Holder>() {

    private var items: List<ClassroomItem> = emptyList()

    class Holder(val binding: ItemClassroomBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<ClassroomItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemClassroomBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        holder.binding.tvClassName.text = item.name
        holder.binding.tvClassCode.text = item.code
        val studentLabel = if (item.studentCount == 1) "student" else "students"
        holder.binding.tvClassFaculty.text = "${item.facultyName}  •  ${item.studentCount} $studentLabel"

        val initials = item.facultyName
            .split(" ")
            .filter { it.isNotBlank() && !it.endsWith(".") }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "ED" }
        holder.binding.tvFacultyAvatar.text = initials

        val attPct = item.attendancePercent
        val taskCount = item.assignmentCount
        val taskLabel = if (taskCount == 1) "Assignment" else "Assignments"
        holder.binding.tvAttendancePill.text = if (attPct != null) "$attPct% Att." else "No att. yet"
        holder.binding.tvDuePill.text = "$taskCount $taskLabel"

        val accentColor = ContextCompat.getColor(
            ctx,
            when (position % 3) {
                0 -> DesignR.color.stage_1_color
                1 -> DesignR.color.stage_2_color
                else -> DesignR.color.stage_3_color
            }
        )
        holder.binding.tvClassCode.setTextColor(accentColor)
        holder.itemView.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
