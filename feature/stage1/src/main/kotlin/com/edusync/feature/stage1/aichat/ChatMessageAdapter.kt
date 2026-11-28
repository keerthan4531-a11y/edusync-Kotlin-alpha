package com.edusync.feature.stage1.aichat

import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.model.Stage1ChatMessage
import com.edusync.feature.stage1.databinding.ItemChatMessageBinding

class ChatMessageAdapter : RecyclerView.Adapter<ChatMessageAdapter.Holder>() {

    private var items: List<Stage1ChatMessage> = emptyList()

    class Holder(val binding: ItemChatMessageBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<Stage1ChatMessage>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemChatMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val accent = androidx.core.content.ContextCompat.getColor(
            holder.itemView.context,
            com.edusync.core.designsystem.R.color.edusync_accent
        )
        holder.binding.tvChatContent.text = if (item.isUser) {
            item.content
        } else {
            com.edusync.core.designsystem.MarkdownFormatter.format(item.content, accent)
        }
        holder.binding.tvChatTime.text = item.timeLabel
        holder.binding.bubbleWrapper.gravity = if (item.isUser) Gravity.END else Gravity.START
    }

    override fun getItemCount(): Int = items.size
}
