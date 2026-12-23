package com.edusync.core.designsystem.UIengine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import kotlin.math.abs

/**
 * Pure AndroidX [ItemTouchHelper] swipe-to-trash/restore (Right) & swipe-to-star/unstar (Left)
 * controller for Mail rows with theme-aware revealed action indicators.
 *
 * Pre-allocates [Paint] and [RectF] outside `onChildDraw` so scrolling stays allocation-free
 * and silky smooth even on 2GB RAM ULTRA_LITE devices.
 */
object MailSwipeTouchHelper {

    fun attach(
        recyclerView: RecyclerView,
        onSwipeRight: (position: Int) -> Unit,
        onSwipeLeft: (position: Int) -> Unit,
        rightLabel: (position: Int) -> String = { "Trash →" },
        leftLabel: (position: Int) -> String = { "← Starred" },
        isRightDestructive: (position: Int) -> Boolean = { true },
        isLeftDestructive: (position: Int) -> Boolean = { false },
        isSwipeEnabled: () -> Boolean = { true }
    ) {
        val ctx = recyclerView.context
        val density = ctx.resources.displayMetrics.density
        val cornerPx = ctx.resources.getDimension(R.dimen.mobile_glass_card_corner)
        val strokePx = 1.2f * density
        val textPadPx = 18f * density
        val fadeStartPx = 10f * density
        val fadeEndPx = 86f * density

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.5f * ctx.resources.displayMetrics.scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bgRect = RectF()

        val callback = object : ItemTouchHelper.SimpleCallback(
            0,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun getMovementFlags(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder
            ): Int {
                if (!isSwipeEnabled()) return 0
                return super.getMovementFlags(rv, vh)
            }

            override fun onMove(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 0.36f

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return
                Haptics.confirm(viewHolder.itemView)
                viewHolder.itemView.alpha = 1f
                viewHolder.itemView.translationX = 0f
                if (direction == ItemTouchHelper.RIGHT) {
                    onSwipeRight(pos)
                } else {
                    onSwipeLeft(pos)
                }
            }

            override fun onChildDraw(
                c: Canvas,
                rv: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                val itemView = viewHolder.itemView
                val pos = viewHolder.bindingAdapterPosition
                val maxShift = itemView.width.coerceAtLeast(1) * 0.48f
                val clampedDx = dX.coerceIn(-maxShift, maxShift)

                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && abs(clampedDx) > 1f && pos != RecyclerView.NO_POSITION) {
                    val isRight = clampedDx > 0f
                    val colorRes = when {
                        isRight && isRightDestructive(pos) -> R.color.color_danger_action
                        isRight -> R.color.status_success
                        isLeftDestructive(pos) -> R.color.color_danger_action
                        else -> R.color.xp_gold
                    }
                    val accent = ContextCompat.getColor(itemView.context, colorRes)
                    val progress = ((abs(clampedDx) - fadeStartPx) / (fadeEndPx - fadeStartPx)).coerceIn(0f, 1f)
                    val label = if (isRight) rightLabel(pos) else leftLabel(pos)

                    bgRect.set(
                        itemView.left.toFloat(),
                        itemView.top.toFloat(),
                        itemView.right.toFloat(),
                        itemView.bottom.toFloat()
                    )

                    fillPaint.color = ColorUtils.setAlphaComponent(accent, (22 + progress * 34).toInt())
                    strokePaint.color = ColorUtils.setAlphaComponent(accent, (55 + progress * 115).toInt())
                    textPaint.color = ColorUtils.setAlphaComponent(accent, (90 + progress * 165).toInt())

                    val save = c.save()
                    c.clipRect(bgRect)
                    c.drawRoundRect(bgRect, cornerPx, cornerPx, fillPaint)
                    bgRect.inset(strokePx * 0.5f, strokePx * 0.5f)
                    c.drawRoundRect(bgRect, cornerPx, cornerPx, strokePaint)

                    val fm = textPaint.fontMetrics
                    val textBaseline = bgRect.centerY() - (fm.ascent + fm.descent) * 0.5f
                    if (isRight) {
                        textPaint.textAlign = Paint.Align.LEFT
                        c.drawText(label, itemView.left + textPadPx, textBaseline, textPaint)
                    } else {
                        textPaint.textAlign = Paint.Align.RIGHT
                        c.drawText(label, itemView.right - textPadPx, textBaseline, textPaint)
                    }
                    c.restoreToCount(save)
                }

                itemView.translationX = clampedDx
                itemView.alpha = (1f - (abs(clampedDx) / (maxShift * 2.5f))).coerceIn(0.76f, 1f)
            }

            override fun clearView(rv: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(rv, viewHolder)
                viewHolder.itemView.translationX = 0f
                viewHolder.itemView.alpha = 1f
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(recyclerView)
    }
}
