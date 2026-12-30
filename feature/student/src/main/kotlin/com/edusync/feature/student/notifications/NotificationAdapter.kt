package com.edusync.feature.student.notifications

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.MotionMicroPack
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.NotificationItem
import com.edusync.feature.student.databinding.ItemNotificationBinding
import com.edusync.feature.student.databinding.ItemNotificationHeaderBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Visually distinguishes in-app EduSync Mail/Message notifications (subtle cyan tint,
 * 3dp left accent bar, envelope icon, `Mail` tag, right `›` chevron) from standalone
 * Alert notifications (standard flat dark glass card, clock/bell icon, `Due Alert`/`Grade`/`Alert` tag).
 */
class NotificationAdapter(
    private val onItemClick: (NotificationItem) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Row {
        data class Header(val title: String) : Row()
        data class Entry(val item: NotificationItem) : Row()
    }

    private var rows: List<Row> = emptyList()
    private var skipEntranceAnimations = false
    private val animatedIds = HashSet<String>()

    init {
        stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    class HeaderHolder(val binding: ItemNotificationHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    class EntryHolder(val binding: ItemNotificationBinding) : RecyclerView.ViewHolder(binding.root)

    fun setSkipEntranceAnimations(skip: Boolean) {
        skipEntranceAnimations = skip
    }

    fun submitNotifications(items: List<NotificationItem>) {
        val nextRows = buildGroupedRows(items)
        val oldRows = rows
        if (oldRows.isEmpty() || nextRows.isEmpty()) {
            rows = nextRows
            notifyDataSetChanged()
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldRows.size
            override fun getNewListSize(): Int = nextRows.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val o = oldRows[oldItemPosition]
                val n = nextRows[newItemPosition]
                return when {
                    o is Row.Header && n is Row.Header -> o.title == n.title
                    o is Row.Entry && n is Row.Entry -> o.item.id == n.item.id
                    else -> false
                }
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val o = oldRows[oldItemPosition]
                val n = nextRows[newItemPosition]
                return o == n
            }
        })
        rows = nextRows
        diff.dispatchUpdatesTo(this)
    }

    fun submitList(items: List<NotificationItem>) = submitNotifications(items)

    fun getItemAt(position: Int): NotificationItem? =
        (rows.getOrNull(position) as? Row.Entry)?.item

    fun isHeader(position: Int): Boolean = rows.getOrNull(position) is Row.Header

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is Row.Header) TYPE_HEADER else TYPE_ENTRY

    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ItemNotificationHeaderBinding.inflate(inflater, parent, false))
        } else {
            val binding = ItemNotificationBinding.inflate(inflater, parent, false)
            ThemeManager.applyAppearanceToTree(binding.root)
            GlassRimHelper.applyToTree(binding.root)
            EntryHolder(binding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> {
                (holder as HeaderHolder).binding.tvSectionHeader.text = row.title
            }
            is Row.Entry -> {
                bindEntry((holder as EntryHolder).binding, row.item)
                if (!skipEntranceAnimations && animatedIds.add(row.item.id)) {
                    MotionMicroPack.applyStaggeredItemEntrance(holder.itemView, position)
                } else {
                    holder.itemView.animate().cancel()
                    holder.itemView.translationY = 0f
                }
            }
        }
    }

    private fun bindEntry(b: ItemNotificationBinding, item: NotificationItem) {
        val ctx = b.root.context
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val green = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        val amber = ContextCompat.getColor(ctx, DesignR.color.xp_gold)

        val isMail = isMailNotification(item)
        val isDue = isDueAlert(item)
        val isGrade = isGradeAlert(item)

        if (isMail) {
            b.notifCardRoot.setBackgroundResource(DesignR.drawable.bg_notif_mail_card)
            b.viewMailAccentBar.visibility = View.VISIBLE
            b.ivNotifTypeIcon.setImageResource(DesignR.drawable.ic_mail_outline_rounded)
            b.ivNotifTypeIcon.setColorFilter(accent)
            b.tvNotifCategory.text = "Mail"
            b.tvNotifCategory.setTextColor(accent)
            b.tvNotifChevron.visibility = View.VISIBLE
        } else {
            b.notifCardRoot.setBackgroundResource(DesignR.drawable.bg_glass_card)
            b.viewMailAccentBar.visibility = View.GONE
            b.tvNotifChevron.visibility = View.GONE

            when {
                isDue -> {
                    b.ivNotifTypeIcon.setImageResource(DesignR.drawable.ic_schedule_rounded)
                    b.ivNotifTypeIcon.setColorFilter(amber)
                    b.tvNotifCategory.text = "Due Alert"
                    b.tvNotifCategory.setTextColor(amber)
                }
                isGrade -> {
                    b.ivNotifTypeIcon.setImageResource(DesignR.drawable.ic_notifications_rounded)
                    b.ivNotifTypeIcon.setColorFilter(green)
                    b.tvNotifCategory.text = "Grade"
                    b.tvNotifCategory.setTextColor(green)
                }
                else -> {
                    b.ivNotifTypeIcon.setImageResource(DesignR.drawable.ic_notifications_rounded)
                    b.ivNotifTypeIcon.setColorFilter(onSurface)
                    b.tvNotifCategory.text = "Alert"
                    b.tvNotifCategory.setTextColor(secondary)
                }
            }
        }

        b.tvNotifTitle.text = item.title
        b.tvNotifTitle.setTypeface(null, if (item.isNew) Typeface.BOLD else Typeface.NORMAL)
        b.tvNotifMessage.text = item.message
        b.tvNotifTime.text = formatRelativeTime(item.createdAtIso, item.timeLabel)
        b.tvNotifBadge.visibility = if (item.isNew) View.VISIBLE else View.GONE
        PageMotionBlueprint.attachUnreadDotPulse(b.tvNotifBadge, item.isNew)

        b.root.translationX = 0f
        b.root.alpha = if (item.isNew) 1f else 0.80f
        b.root.setOnClickListener { onItemClick(item) }
    }

    private fun buildGroupedRows(items: List<NotificationItem>): List<Row> {
        if (items.isEmpty()) return emptyList()
        val nowMs = System.currentTimeMillis()
        val startOfTodayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sevenDaysAgoMs = startOfTodayMs - 6L * 86_400_000L

        val buckets = linkedMapOf(
            "New" to mutableListOf<NotificationItem>(),
            "Today" to mutableListOf<NotificationItem>(),
            "This Week" to mutableListOf<NotificationItem>(),
            "Earlier" to mutableListOf<NotificationItem>()
        )

        for (item in items) {
            val ts = parseIsoUtcMillis(item.createdAtIso) ?: guessMillisFromLabel(item.timeLabel, nowMs)
            val bucket = when {
                item.isNew && ts >= startOfTodayMs -> "New"
                ts >= startOfTodayMs -> "Today"
                ts >= sevenDaysAgoMs -> "This Week"
                else -> "Earlier"
            }
            buckets[bucket]?.add(item)
        }

        val out = mutableListOf<Row>()
        for ((title, group) in buckets) {
            if (group.isNotEmpty()) {
                out += Row.Header(title)
                group.forEach { out += Row.Entry(it) }
            }
        }
        return out
    }

    private fun guessMillisFromLabel(label: String, nowMs: Long): Long {
        val low = label.trim().lowercase()
        return when {
            low.contains("just now") || low.endsWith("m") || low.endsWith("h") || low.contains("hour") -> nowMs - 60_000L
            low.contains("yesterday") -> nowMs - 26L * 3_600_000L
            low.endsWith("d") || low.contains("day") -> nowMs - 3L * 86_400_000L
            else -> nowMs - 10L * 86_400_000L
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ENTRY = 1

        fun isMailNotification(item: NotificationItem): Boolean {
            val tType = item.targetType.uppercase()
            val type = item.type.uppercase()
            val cat = item.category.uppercase()
            return tType == "MESSAGE" ||
                type == "DIRECT_FACULTY_MESSAGE" ||
                type == "MAIL" ||
                cat == "MAIL"
        }

        fun isDueAlert(item: NotificationItem): Boolean {
            val type = item.type.uppercase()
            val title = item.title.lowercase()
            return type.contains("DUE") ||
                type.contains("DEADLINE") ||
                type == "ASSIGNMENT_POSTED" ||
                title.contains("due") ||
                title.contains("deadline")
        }

        fun isGradeAlert(item: NotificationItem): Boolean {
            val type = item.type.uppercase()
            val tType = item.targetType.uppercase()
            return type.contains("GRADE") || type == "MARKS" || tType == "GRADE"
        }

        fun alertBadgeLabel(item: NotificationItem): String = when {
            isMailNotification(item) -> "Mail"
            isDueAlert(item) -> "Due Alert"
            isGradeAlert(item) -> "Grade"
            else -> "Alert"
        }

        fun formatRelativeTime(createdIso: String, fallbackLabel: String): String {
            val ts = parseIsoUtcMillis(createdIso) ?: return fallbackLabel
            val diffMs = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
            val minutes = diffMs / 60_000L
            val hours = diffMs / 3_600_000L
            val days = diffMs / 86_400_000L
            return when {
                minutes < 1 -> "Just now"
                minutes < 60 -> "${minutes}m"
                hours < 24 -> "${hours}h"
                days < 7 -> "${days}d"
                else -> "${days / 7}w"
            }
        }

        private fun parseIsoUtcMillis(iso: String): Long? {
            if (iso.isBlank()) return null
            val normalized = iso.trim().replace(' ', 'T')
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm"
            )
            for (p in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(p, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(normalized)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }
    }
}
