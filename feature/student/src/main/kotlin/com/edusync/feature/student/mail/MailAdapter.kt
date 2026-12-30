package com.edusync.feature.student.mail

import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.MotionMicroPack
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.MailItem
import com.edusync.feature.student.databinding.ItemMailBinding

class MailAdapter(
    private val onClick: (MailItem) -> Unit,
    private val onToggleStar: (MailItem) -> Unit,
    private val onLongClick: (MailItem) -> Unit = {},
    private val onSelectionChanged: () -> Unit = {}
) : RecyclerView.Adapter<MailAdapter.Holder>() {

    private var items: List<MailItem> = emptyList()
    private var selectionMode = false
    private val selectedIds = LinkedHashSet<String>()
    private var skipEntranceAnimations = false
    private val animatedIds = HashSet<String>()

    init {
        stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    fun setSkipEntranceAnimations(skip: Boolean) {
        skipEntranceAnimations = skip
    }

    class Holder(
        val binding: ItemMailBinding,
        val defaultBackground: Drawable?,
        val selectedBackground: GradientDrawable
    ) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<MailItem>) {
        if (selectionMode) {
            val validIds = newItems.mapTo(HashSet()) { it.id }
            val removed = selectedIds.retainAll(validIds)
            if (selectedIds.isEmpty()) {
                selectionMode = false
            }
            if (removed || !selectionMode) {
                onSelectionChanged()
            }
        }
        val oldItems = items
        if (oldItems.isEmpty() || newItems.isEmpty()) {
            items = newItems
            notifyDataSetChanged()
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldItems.size
            override fun getNewListSize(): Int = newItems.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return oldItems[oldItemPosition].id == newItems[newItemPosition].id
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return oldItems[oldItemPosition] == newItems[newItemPosition]
            }
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    fun getItemAt(position: Int): MailItem? = items.getOrNull(position)

    fun isSelectionMode(): Boolean = selectionMode

    fun getSelectedItems(): List<MailItem> = items.filter { it.id in selectedIds }

    fun getSelectedIds(): List<String> = items.filter { it.id in selectedIds }.map { it.id }

    fun enterSelection(initialId: String) {
        selectionMode = true
        selectedIds.add(initialId)
        notifyDataSetChanged()
        onSelectionChanged()
    }

    fun toggleSelection(mailId: String) {
        if (!selectionMode) {
            enterSelection(mailId)
            return
        }
        if (!selectedIds.add(mailId)) {
            selectedIds.remove(mailId)
        }
        if (selectedIds.isEmpty()) {
            selectionMode = false
        }
        notifyDataSetChanged()
        onSelectionChanged()
    }

    fun toggleSelectAllVisible() {
        if (items.isEmpty()) return
        val visibleIds = items.map { it.id }
        val allSelected = visibleIds.all { it in selectedIds }
        if (allSelected) {
            clearSelection()
        } else {
            selectionMode = true
            selectedIds.addAll(visibleIds)
            notifyDataSetChanged()
            onSelectionChanged()
        }
    }

    fun clearSelection() {
        if (!selectionMode && selectedIds.isEmpty()) return
        selectionMode = false
        selectedIds.clear()
        notifyDataSetChanged()
        onSelectionChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val ctx = parent.context
        val binding = ItemMailBinding.inflate(LayoutInflater.from(ctx), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val cornerPx = ctx.resources.getDimension(DesignR.dimen.mobile_glass_card_corner)
        val strokePx = (1.5f * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val selectedBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setColor(ColorUtils.setAlphaComponent(accent, 34))
            setStroke(strokePx, accent)
        }
        return Holder(binding, binding.mailCardRoot.background, selectedBg)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        if (!skipEntranceAnimations && !selectionMode && animatedIds.add(item.id)) {
            MotionMicroPack.applyStaggeredItemEntrance(holder.itemView, position)
        } else {
            holder.itemView.animate().cancel()
            holder.itemView.translationY = 0f
        }
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val isSelected = selectionMode && item.id in selectedIds

        holder.itemView.translationX = 0f
        holder.binding.mailCardRoot.background = if (isSelected) {
            holder.selectedBackground
        } else {
            holder.defaultBackground
        }

        holder.binding.tvMailSelectCheck.apply {
            visibility = if (selectionMode) View.VISIBLE else View.GONE
            if (isSelected) {
                text = "✓"
                setBackgroundResource(DesignR.drawable.bg_primary_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface))
            } else {
                text = ""
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(secondary)
            }
        }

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
        holder.binding.btnMailStar.alpha = if (selectionMode) 0.45f else 1f
        holder.binding.btnMailStar.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (selectionMode) {
                toggleSelection(item.id)
            } else {
                onToggleStar(item)
            }
        }

        holder.itemView.alpha = when {
            isSelected -> 1f
            isUnreadReceived -> 1f
            item.isSentByMe -> 0.94f
            else -> 0.78f
        }
        holder.itemView.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (selectionMode) {
                toggleSelection(item.id)
            } else {
                onClick(item)
            }
        }
        holder.itemView.setOnLongClickListener {
            Haptics.confirm(it)
            if (selectionMode) {
                toggleSelection(item.id)
            } else {
                onLongClick(item)
            }
            true
        }
    }

    override fun getItemCount(): Int = items.size
}
