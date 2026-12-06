package com.edusync.core.designsystem.UIengine

import android.graphics.Canvas
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.glass.Haptics
import kotlin.math.abs

/**
 * Pure AndroidX [ItemTouchHelper] swipe-to-star (Right) & swipe-to-archive/trash (Left)
 * feedback controller for Mail rows.
 *
 * Uses strictly GPU-composited `translationX` and `alpha` with crisp haptic feedback and
 * zero extra drawable allocations — silky smooth even on 2GB RAM ULTRA_LITE phones.
 */
object MailSwipeTouchHelper {

    fun attach(
        recyclerView: RecyclerView,
        onSwipeRightStar: (position: Int) -> Unit,
        onSwipeLeftArchive: (position: Int) -> Unit
    ) {
        val callback = object : ItemTouchHelper.SimpleCallback(
            0,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 0.38f

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return
                Haptics.confirm(viewHolder.itemView)
                viewHolder.itemView.alpha = 1f
                if (direction == ItemTouchHelper.RIGHT) {
                    onSwipeRightStar(pos)
                } else {
                    onSwipeLeftArchive(pos)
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
                val maxShift = itemView.width.coerceAtLeast(1) * 0.48f
                val clampedDx = dX.coerceIn(-maxShift, maxShift)
                itemView.translationX = clampedDx
                itemView.alpha = (1f - (abs(clampedDx) / (maxShift * 2.2f))).coerceIn(0.65f, 1f)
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
