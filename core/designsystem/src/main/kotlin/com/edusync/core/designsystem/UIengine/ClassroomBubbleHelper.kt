package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.R

/**
 * Shared chat bubble and status badge helpers to visually differentiate
 * Sent vs Received vs Staff messages and Actionable vs Readable vs Writable states.
 */
object ClassroomBubbleHelper {

    fun addChatBubble(
        container: LinearLayout,
        ctx: Context,
        senderName: String,
        senderRole: String,
        content: String,
        createdAt: String,
        isMine: Boolean
    ) {
        val d = ctx.resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val onSurface = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, R.color.edusync_accent)
        val isStaff = senderRole.equals("FACULTY", ignoreCase = true) ||
            senderRole.equals("HOD", ignoreCase = true) ||
            senderRole.equals("AI_ADMIN", ignoreCase = true)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isMine) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val bubble = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(
                when {
                    isMine -> R.drawable.bg_chat_user_bubble
                    isStaff -> R.drawable.bg_accent_soft_pill
                    else -> R.drawable.bg_glass_card
                }
            )
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (isMine) marginStart = dp(48) else marginEnd = dp(48)
            }
        }

        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val whoLabel = if (isMine) "You" else senderName.ifBlank { senderRole }
        val headerTextColor = when {
            isMine -> android.graphics.Color.WHITE
            isStaff -> accent
            else -> accent
        }
        val bodyTextColor = if (isMine) android.graphics.Color.WHITE else onSurface
        val metaTextColor = if (isMine) 0xD9E2E8F0.toInt() else secondary

        headerRow.addView(TextView(ctx).apply {
            text = whoLabel
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(headerTextColor)
        })
        if (isStaff && !isMine) {
            headerRow.addView(TextView(ctx).apply {
                text = senderRole.replace('_', ' ')
                textSize = 9f
                letterSpacing = 0.05f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                setBackgroundResource(R.drawable.bg_glass_pill)
                setPadding(dp(6), dp(1), dp(6), dp(1))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(6) }
            })
        }
        bubble.addView(headerRow)

        bubble.addView(TextView(ctx).apply {
            text = content
            textSize = 13.5f
            setLineSpacing(0f, 1.15f)
            setTextColor(bodyTextColor)
            setPadding(0, dp(2), 0, dp(2))
        })

        val meta = buildString {
            if (createdAt.isNotBlank()) append(createdAt)
            if (isMine) {
                if (isNotEmpty()) append("  •  ")
                append("Sent ✓")
            }
        }
        if (meta.isNotBlank()) {
            bubble.addView(TextView(ctx).apply {
                text = meta
                textSize = 10f
                setTextColor(metaTextColor)
                gravity = if (isMine) Gravity.END else Gravity.START
            })
        }

        row.addView(bubble)
        container.addView(row)
    }

    fun createStatusBadge(
        ctx: Context,
        label: String,
        positive: Boolean = false,
        pending: Boolean = false
    ): TextView {
        val d = ctx.resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val colorRes = when {
            positive -> R.color.stage_3_color
            pending -> R.color.xp_gold
            else -> R.color.edusync_accent
        }
        return TextView(ctx).apply {
            text = label.uppercase()
            textSize = 9.5f
            letterSpacing = 0.06f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, colorRes))
            setBackgroundResource(R.drawable.bg_glass_pill)
            setPadding(dp(9), dp(3), dp(9), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }
}
