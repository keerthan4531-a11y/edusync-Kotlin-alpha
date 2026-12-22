package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics

/**
 * Shared Google Classroom–style Announcement Card renderer used by BOTH Faculty and Student.
 *
 * Each announcement supports:
 * - Optional Pinned badge & faculty long-press menu hook
 * - Optional Attachment tap-to-view chip
 * - Quick Emoji Reactions (👍, ❤️, 👏, ❓) with live count + active highlight
 * - Expandable per-announcement Replies / Comments thread with inline reply bar & spinner
 */
object AnnouncementStreamHelper {

    data class ReactionUi(
        val emoji: String,
        val count: Int,
        val reactedByMe: Boolean
    )

    data class ReplyUi(
        val authorName: String,
        val authorRole: String,
        val content: String,
        val createdAt: String
    )

    data class AnnouncementCardData(
        val id: String,
        val authorName: String,
        val timestamp: String,
        val message: String,
        val pinned: Boolean,
        val attachmentLabel: String?,
        val reactions: List<ReactionUi>,
        val replies: List<ReplyUi>
    )

    private val QUICK_EMOJIS = listOf("👍", "❤️", "👏", "❓")

    fun addAnnouncementCard(
        container: LinearLayout,
        ctx: Context,
        data: AnnouncementCardData,
        onReact: (emoji: String) -> Unit,
        onReplySubmit: (content: String, done: (Boolean) -> Unit) -> Unit,
        onAttachmentClick: (() -> Unit)? = null,
        onLongPressMenu: (() -> Unit)? = null
    ) {
        val d = ctx.resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val onSurface = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, R.color.edusync_accent)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setBackgroundResource(R.drawable.bg_glass_card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            if (onLongPressMenu != null) {
                isLongClickable = true
                setOnLongClickListener {
                    Haptics.confirm(it)
                    onLongPressMenu()
                    true
                }
            }
        }

        // Header row: Author + Pinned badge
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val authorCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        authorCol.addView(TextView(ctx).apply {
            text = data.authorName.ifBlank { "Faculty" }
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        authorCol.addView(TextView(ctx).apply {
            text = if (onLongPressMenu != null) "${data.timestamp}  •  Hold for options" else data.timestamp
            textSize = 11f
            setTextColor(secondary)
        })
        headerRow.addView(authorCol)

        if (data.pinned) {
            headerRow.addView(TextView(ctx).apply {
                text = "PINNED"
                textSize = 9.5f
                letterSpacing = 0.06f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                setBackgroundResource(R.drawable.bg_accent_soft_pill)
                setPadding(dp(9), dp(3), dp(9), dp(3))
            })
        }
        card.addView(headerRow)

        // Message body
        card.addView(TextView(ctx).apply {
            text = data.message
            textSize = 13.5f
            setLineSpacing(0f, 1.2f)
            setTextColor(onSurface)
            setPadding(0, dp(10), 0, dp(10))
        })

        // Optional attachment chip
        if (!data.attachmentLabel.isNullOrBlank() && onAttachmentClick != null) {
            val attChip = TextView(ctx).apply {
                text = "📎  ${data.attachmentLabel}  ›"
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                setBackgroundResource(R.drawable.bg_accent_soft_pill)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    onAttachmentClick()
                }
            }
            card.addView(attChip)
        }

        // Reaction bar
        val reactionsByEmoji = data.reactions.associateBy { it.emoji }
        val reactionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        QUICK_EMOJIS.forEach { emoji ->
            val r = reactionsByEmoji[emoji]
            val count = r?.count ?: 0
            val mine = r?.reactedByMe == true
            val pill = TextView(ctx).apply {
                text = if (count > 0) "$emoji $count" else emoji
                textSize = 12f
                setTypeface(typeface, if (mine) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (mine) accent else onSurface)
                setBackgroundResource(if (mine) R.drawable.bg_accent_soft_pill else R.drawable.bg_glass_pill)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(10), dp(5), dp(10), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    onReact(emoji)
                }
            }
            reactionRow.addView(pill)
        }
        card.addView(reactionRow)

        // Subtle divider
        card.addView(android.view.View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.mobile_color_divider))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(8)
            }
        })

        // Existing replies toggle + list
        val replyCount = data.replies.size
        val repliesContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (replyCount > 0) android.view.View.VISIBLE else android.view.View.GONE
        }
        if (replyCount > 0) {
            val label = if (replyCount == 1) "1 class comment" else "$replyCount class comments"
            repliesContainer.addView(TextView(ctx).apply {
                text = label
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(secondary)
                setPadding(0, 0, 0, dp(6))
            })
            data.replies.forEach { rep ->
                val isStaff = rep.authorRole.equals("FACULTY", true) || rep.authorRole.equals("HOD", true)
                val repRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(if (isStaff) R.drawable.bg_accent_soft_pill else R.drawable.bg_neu_inset)
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6) }
                }
                repRow.addView(TextView(ctx).apply {
                    text = if (isStaff) "${rep.authorName} • Staff" else rep.authorName
                    textSize = 10.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (isStaff) accent else onSurface)
                })
                repRow.addView(TextView(ctx).apply {
                    text = rep.content
                    textSize = 12.5f
                    setTextColor(onSurface)
                    setPadding(0, dp(2), 0, dp(2))
                })
                if (rep.createdAt.isNotBlank()) {
                    repRow.addView(TextView(ctx).apply {
                        text = rep.createdAt
                        textSize = 9.5f
                        setTextColor(secondary)
                    })
                }
                repliesContainer.addView(repRow)
            }
        }
        card.addView(repliesContainer)

        // Compact inline reply composer
        val replyRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        val etReply = EditText(ctx).apply {
            hint = "Add a class comment..."
            setHintTextColor(secondary)
            setTextColor(onSurface)
            textSize = 12.5f
            isSingleLine = true
            setBackgroundResource(R.drawable.bg_neu_inset)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val replyHandle = ActionLoadingHelper.createActionPill(
            ctx = ctx,
            text = "Reply",
            primary = false,
            accentSoft = true,
            fillWidth = false
        ) { handle ->
            val txt = etReply.text?.toString()?.trim().orEmpty()
            if (txt.isEmpty()) return@createActionPill
            handle.setLoading(true, "...")
            onReplySubmit(txt) { success ->
                handle.setLoading(false)
                if (success) etReply.text?.clear()
            }
        }
        replyRow.addView(etReply)
        replyRow.addView(replyHandle.container)
        card.addView(replyRow)

        container.addView(card)
    }
}
