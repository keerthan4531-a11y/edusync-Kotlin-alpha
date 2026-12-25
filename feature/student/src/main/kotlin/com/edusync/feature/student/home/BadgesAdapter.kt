package com.edusync.feature.student.home

import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.BadgeItem
import com.edusync.feature.student.databinding.ItemBadgeBinding

class BadgesAdapter(
    private var items: List<BadgeItem> = emptyList()
) : RecyclerView.Adapter<BadgesAdapter.Holder>() {

    class Holder(val binding: ItemBadgeBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<BadgeItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemBadgeBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        binding.ivBadgeIcon.apply {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
        }
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        val density = ctx.resources.displayMetrics.density
        val badgeRes = when (position % 3) {
            0 -> com.edusync.core.designsystem.R.drawable.ic_badge_first
            1 -> com.edusync.core.designsystem.R.drawable.ic_badge_streak7
            else -> com.edusync.core.designsystem.R.drawable.ic_badge_stage2
        }
        holder.binding.ivBadgeIcon.setImageResource(badgeRes)
        holder.binding.ivBadgeIcon.alpha = if (item.earned) 1f else 0.62f
        holder.binding.ivBadgeIcon.foreground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x00000000)
            setStroke(
                (1.1f * density).toInt().coerceAtLeast(1),
                if (item.earned) 0x6610B981 else 0x2EFFFFFF
            )
        }
        holder.binding.tvBadgeName.text = item.name
        holder.binding.tvBadgeDesc.text = item.description
        holder.binding.tvBadgeStatus.text = if (item.earned) "EARNED" else "LOCKED"
        val color = if (item.earned) {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color)
        } else {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        }
        holder.binding.tvBadgeStatus.setTextColor(color)
        holder.binding.tvBadgeName.alpha = if (item.earned) 1f else 0.88f
        holder.binding.tvBadgeDesc.alpha = if (item.earned) 1f else 0.78f
        holder.itemView.alpha = 1f
    }

    override fun getItemCount(): Int = items.size
}
