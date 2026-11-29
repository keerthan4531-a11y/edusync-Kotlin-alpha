package com.edusync.feature.student.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.model.LeaderboardEntry
import com.edusync.feature.student.databinding.ItemLeaderboardRowBinding
import java.text.NumberFormat

class LeaderboardAdapter(
    private var items: List<LeaderboardEntry> = emptyList()
) : RecyclerView.Adapter<LeaderboardAdapter.Holder>() {

    class Holder(val binding: ItemLeaderboardRowBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<LeaderboardEntry>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemLeaderboardRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        holder.binding.tvRank.text = "#${item.rank}"
        holder.binding.tvRank.setTextColor(
            when (item.rank) {
                1 -> ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.xp_gold)
                2 -> ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
                3 -> ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent)
                else -> ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
            }
        )
        holder.binding.tvStudentAvatar.text = item.name.firstOrNull()?.uppercase() ?: "S"
        holder.binding.tvStudentName.text = item.name
        holder.binding.tvDepartment.text = "${item.department} • Lv ${item.level}"
        holder.binding.tvStudentXp.text = "${NumberFormat.getInstance().format(item.xp)} XP"
        holder.binding.rowDivider.visibility = if (position == items.lastIndex) View.GONE else View.VISIBLE
    }

    override fun getItemCount(): Int = items.size
}
