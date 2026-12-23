package com.edusync.feature.student.notifications

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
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

    fun getItemAt(position: Int): NotificationItem? = items.getOrNull(position)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemNotificationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val gold = ContextCompat.getColor(ctx, DesignR.color.xp_gold)
        val cat = item.category.uppercase().ifBlank { "SYSTEM" }

        holder.binding.tvNotifCategory.text = cat
        holder.binding.tvNotifCategory.setTextColor(
            when (cat) {
                "CLASSROOM", "MAIL", "FORUM" -> accent
                "APPROVAL", "BADGE", "CERT", "CERTIFICATE" -> green
                "ATTENDANCE", "MARKS", "LEAVE", "EVENT" -> gold
                else -> secondary
            }
        )
        holder.binding.tvNotifTitle.text = item.title
        holder.binding.tvNotifTitle.setTypeface(null, if (item.isNew) Typeface.BOLD else Typeface.NORMAL)
        holder.binding.tvNotifMessage.text = item.message
        holder.binding.tvNotifTime.text = item.timeLabel
        holder.binding.tvNotifBadge.visibility = if (item.isNew) View.VISIBLE else View.GONE
        PageMotionBlueprint.attachUnreadDotPulse(holder.binding.tvNotifBadge, item.isNew)
        holder.itemView.translationX = 0f
        holder.itemView.alpha = if (item.isNew) 1f else 0.74f
        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
