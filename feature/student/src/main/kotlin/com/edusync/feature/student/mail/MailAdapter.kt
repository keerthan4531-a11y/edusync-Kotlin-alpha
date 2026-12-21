package com.edusync.feature.student.mail

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.MailItem
import com.edusync.feature.student.databinding.ItemMailBinding

class MailAdapter(
    private val onClick: (MailItem) -> Unit,
    private val onToggleStar: (MailItem) -> Unit
) : RecyclerView.Adapter<MailAdapter.Holder>() {

    private var items: List<MailItem> = emptyList()

    class Holder(val binding: ItemMailBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<MailItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): MailItem? = items.getOrNull(position)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemMailBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)

        val isUnreadReceived = !item.isSentByMe && !item.isRead
        holder.binding.tvMailSender.text = if (item.isSentByMe) "To: ${item.recipient.name}" else item.sender.name
        holder.binding.tvMailSender.setTextColor(if (isUnreadReceived) onSurface else if (item.isSentByMe) accent else onSurface)
        holder.binding.tvMailSender.setTypeface(null, if (isUnreadReceived) Typeface.BOLD else Typeface.NORMAL)

        holder.binding.tvMailStateBadge.apply {
            when {
                item.isSentByMe -> {
                    visibility = View.VISIBLE
                    text = "SENT"
                    setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    setTextColor(secondary)
                }
                isUnreadReceived -> {
                    visibility = View.VISIBLE
                    text = "NEW"
                    setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                    setTextColor(accent)
                }
                else -> visibility = View.GONE
            }
        }

        holder.binding.tvMailTime.text = item.createdAt
        holder.binding.tvMailSubject.text = item.subject
        holder.binding.tvMailSubject.setTypeface(null, if (isUnreadReceived) Typeface.BOLD else Typeface.NORMAL)
        holder.binding.tvMailSnippet.text = item.body

        holder.binding.btnMailStar.text = if (item.isStarred) "★" else "☆"
        val starColor = if (item.isStarred) {
            ContextCompat.getColor(ctx, DesignR.color.xp_gold)
        } else {
            secondary
        }
        holder.binding.btnMailStar.setTextColor(starColor)

        holder.binding.btnMailStar.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onToggleStar(item)
        }
        holder.itemView.alpha = when {
            isUnreadReceived -> 1f
            item.isSentByMe -> 0.94f
            else -> 0.78f
        }
        holder.itemView.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
