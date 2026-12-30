package com.edusync.feature.student.classrooms

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.MotionMicroPack
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ClassroomItem
import com.edusync.feature.student.databinding.ItemClassroomBinding

class ClassroomAdapter(
    private val onClick: (ClassroomItem) -> Unit
) : RecyclerView.Adapter<ClassroomAdapter.Holder>() {

    private var items: List<ClassroomItem> = emptyList()
    private val animatedIds = HashSet<String>()

    init {
        stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    class Holder(val binding: ItemClassroomBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<ClassroomItem>) {
        val oldItems = items
        if (oldItems.isEmpty() || newItems.isEmpty()) {
            items = newItems
            notifyDataSetChanged()
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldItems.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldItems[oldItemPosition].id == newItems[newItemPosition].id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldItems[oldItemPosition] == newItems[newItemPosition]
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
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
        holder.binding.tvClassCode.visibility = View.GONE
        if (animatedIds.add(item.id)) {
            MotionMicroPack.applyStaggeredItemEntrance(holder.itemView, position)
        } else {
            holder.itemView.animate().cancel()
            holder.itemView.translationY = 0f
        }
        holder.binding.tvClassFaculty.text = item.facultyName

        val initials = item.facultyName
            .split(" ")
            .filter { it.isNotBlank() && !it.endsWith(".") }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "ED" }
        holder.binding.tvFacultyAvatar.text = initials

        val attPct = item.attendancePercent
        if (attPct != null) {
            holder.binding.tvAttendancePill.text = "$attPct% Attendance"
            holder.binding.tvAttendancePill.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    when {
                        attPct >= 75 -> DesignR.color.stage_3_color
                        attPct >= 60 -> DesignR.color.xp_gold
                        else -> DesignR.color.color_danger_action
                    }
                )
            )
            holder.binding.tvAttendancePill.visibility = View.VISIBLE
            holder.binding.tvAttSeparator.visibility = View.VISIBLE
        } else {
            holder.binding.tvAttendancePill.visibility = View.GONE
            holder.binding.tvAttSeparator.visibility = View.GONE
        }

        val taskCount = item.assignmentCount
        val taskLabel = if (taskCount == 1) "Assignment" else "Assignments"
        holder.binding.tvDuePill.text = "$taskCount $taskLabel"
        holder.binding.tvDuePill.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (taskCount > 0) DesignR.color.edusync_accent
                else DesignR.color.mobile_color_on_surface_secondary
            )
        )
        holder.itemView.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
