package com.edusync.feature.student.notifications

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.NotificationItem
import com.edusync.feature.student.databinding.ItemNotificationBinding

class NotificationAdapter(
    private var items: List<NotificationItem> = emptyList(),
    private val onItemClick: (NotificationItem) -> Unit = {}
) : RecyclerView.Adapter<NotificationAdapter.Holder>() {

    class Holder(val binding: ItemNotificationBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<NotificationItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemNotificationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.binding.tvNotifTitle.text = item.title
        holder.binding.tvNotifMessage.text = item.message
        holder.binding.tvNotifTime.text = item.timeLabel
        holder.binding.tvNotifBadge.visibility = if (item.isNew) View.VISIBLE else View.GONE
        PageMotionBlueprint.attachUnreadDotPulse(holder.binding.tvNotifBadge, item.isNew)
        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
