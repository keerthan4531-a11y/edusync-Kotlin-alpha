package com.edusync.feature.stage1.aichat

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.Stage1ChatMessage
import com.edusync.feature.stage1.databinding.ItemChatMessageBinding

/**
 * Renders distinct right-aligned User bubbles (#38BDF8 tint) and left-aligned AI Coach bubbles
 * (flat dark glass) with Listen/Copy footer actions, animated 3-dot typing indicator,
 * and inline coral Retry trigger on send errors.
 */
class ChatMessageAdapter(
    private val onListenClick: (Stage1ChatMessage) -> Unit = {},
    private val onCopyClick: (Stage1ChatMessage) -> Unit = {},
    private val onRetryClick: (Stage1ChatMessage) -> Unit = {}
) : RecyclerView.Adapter<ChatMessageAdapter.Holder>() {

    private var items: List<Stage1ChatMessage> = emptyList()
    private var activeSpeakingId: String? = null
    private var failedMessageIds: Set<String> = emptySet()

    class Holder(val binding: ItemChatMessageBinding) : RecyclerView.ViewHolder(binding.root) {
        val dotAnimators = mutableListOf<ObjectAnimator>()

        fun stopDots() {
            dotAnimators.forEach { it.cancel() }
            dotAnimators.clear()
        }
    }

    fun submitList(
        newItems: List<Stage1ChatMessage>,
        speakingId: String? = activeSpeakingId,
        failedIds: Set<String> = failedMessageIds
    ) {
        items = newItems
        activeSpeakingId = speakingId
        failedMessageIds = failedIds
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemChatMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.stopDots()
        val item = items[position]
        val ctx = holder.itemView.context
        val d = ctx.resources.displayMetrics.density
        val screenW = ctx.resources.displayMetrics.widthPixels
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val isThinking = !item.isUser && item.content == "Thinking..."
        val isFailed = item.id in failedMessageIds

        val b = holder.binding
        b.bubbleWrapper.gravity = if (item.isUser) Gravity.END else Gravity.START
        b.tvChatContent.maxWidth = (screenW * if (item.isUser) 0.78f else 0.83f).toInt()

        // Distinct bubble surfaces matching EduSync dark glass aesthetic
        val bubbleBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = if (item.isUser) {
                floatArrayOf(18 * d, 18 * d, 18 * d, 18 * d, 6 * d, 6 * d, 18 * d, 18 * d)
            } else {
                floatArrayOf(18 * d, 18 * d, 18 * d, 18 * d, 18 * d, 18 * d, 6 * d, 6 * d)
            }
            if (item.isUser) {
                setColor(Color.parseColor("#2E38BDF8"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#4D38BDF8"))
            } else {
                setColor(Color.parseColor("#12FFFFFF"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#1AFFFFFF"))
            }
        }
        b.bubbleBox.background = bubbleBg

        if (isThinking) {
            b.tvChatContent.visibility = View.GONE
            b.typingDotsRow.visibility = View.VISIBLE
            b.aiActionsGroup.visibility = View.GONE
            b.errorRetryGroup.visibility = View.GONE
            b.tvChatTime.visibility = View.GONE

            val dotTint = Color.parseColor("#38BDF8")
            listOf(b.typingDot1, b.typingDot2, b.typingDot3).forEachIndexed { idx, dot ->
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(dotTint)
                }
                val anim = ObjectAnimator.ofFloat(dot, View.ALPHA, 0.25f, 1f).apply {
                    duration = 560L
                    startDelay = (idx * 160L)
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    start()
                }
                holder.dotAnimators.add(anim)
            }
            return
        }

        b.typingDotsRow.visibility = View.GONE
        b.tvChatContent.visibility = View.VISIBLE
        b.tvChatTime.visibility = View.VISIBLE
        b.tvChatTime.text = item.timeLabel

        if (item.isUser) {
            b.tvChatContent.setTextColor(Color.WHITE)
            b.tvChatContent.text = item.content
            b.aiActionsGroup.visibility = View.GONE
            b.errorRetryGroup.visibility = if (isFailed) View.VISIBLE else View.GONE
            b.btnRetryMessage.setOnClickListener { onRetryClick(item) }
        } else {
            b.tvChatContent.setTextColor(Color.parseColor("#E2E8F0"))
            b.tvChatContent.text = MarkdownFormatter.format(item.content, accent)
            b.errorRetryGroup.visibility = View.GONE
            b.aiActionsGroup.visibility = View.VISIBLE

            val isSpeaking = activeSpeakingId == item.id
            b.btnAiListen.setImageResource(
                if (isSpeaking) DesignR.drawable.ic_stop_rounded else DesignR.drawable.ic_volume_up_rounded
            )
            b.btnAiListen.setColorFilter(
                if (isSpeaking) Color.parseColor("#38BDF8") else Color.parseColor("#94A3B8")
            )
            b.btnAiListen.setOnClickListener { onListenClick(item) }
            b.btnAiCopy.setOnClickListener { onCopyClick(item) }
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.stopDots()
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = items.size
}
