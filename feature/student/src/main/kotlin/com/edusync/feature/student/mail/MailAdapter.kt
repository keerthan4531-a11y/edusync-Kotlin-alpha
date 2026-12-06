package com.edusync.feature.student.mail

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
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
        holder.binding.tvMailSender.text = if (item.isSentByMe) "To: ${item.recipient.name}" else item.sender.name
        holder.binding.tvMailTime.text = item.createdAt
        holder.binding.tvMailSubject.text = item.subject
        holder.binding.tvMailSnippet.text = item.body

        holder.binding.btnMailStar.text = if (item.isStarred) "★" else "☆"
        val starColor = if (item.isStarred) {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.xp_gold)
        } else {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        }
        holder.binding.btnMailStar.setTextColor(starColor)

        holder.binding.btnMailStar.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onToggleStar(item)
        }
        holder.itemView.alpha = if (item.isRead) 0.85f else 1f
        holder.itemView.setOnClickListener {
            Haptics.nav(it, dragging = false)
            onClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
