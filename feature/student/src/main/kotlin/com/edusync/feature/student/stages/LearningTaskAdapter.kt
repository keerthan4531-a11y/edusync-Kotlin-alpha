package com.edusync.feature.student.stages

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.model.LearningTask
import com.edusync.feature.student.databinding.ItemLearningTaskBinding

class LearningTaskAdapter(
    private val onTaskClick: (LearningTask) -> Unit
) : RecyclerView.Adapter<LearningTaskAdapter.Holder>() {

    private var items: List<LearningTask> = emptyList()

    class Holder(val binding: ItemLearningTaskBinding) : RecyclerView.ViewHolder(binding.root)

    fun submitList(newItems: List<LearningTask>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemLearningTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        holder.binding.tvTaskTitle.text = item.title
        holder.binding.tvTaskDesc.text = item.description
        holder.binding.tvTaskMeta.text = "${item.category} • ${item.difficulty} • ${item.timeEstimateMin} min • +${item.coinsReward} coins"
        holder.binding.tvTaskStatus.text = if (item.completed) "Done " else "+${item.xpReward} XP"
        val color = if (item.completed) {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color)
        } else {
            ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.xp_gold)
        }
        holder.binding.tvTaskStatus.setTextColor(color)
        holder.itemView.alpha = if (item.completed) 0.7f else 1f
        holder.itemView.setOnClickListener { onTaskClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
