package com.edusync.mobile.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.edusync.mobile.MainActivity
import com.edusync.mobile.R

/**
 * Lightweight zero-dependency Android status-bar notification helper.
 * Registers two channels matching the backend priority routing tiers:
 *  - Important Alerts (HIGH importance — deadlines, notices, direct faculty messages, security)
 *  - Updates & Activity (DEFAULT importance — grades, XP, quests, badges, streaks)
 */
object EduSyncSystemNotifier {

    const val CHANNEL_HIGH_ID = "edusync_important_alerts"
    const val CHANNEL_ROUTINE_ID = "edusync_updates_activity"
    const val EXTRA_OPEN_NOTIFICATIONS = "extra_open_notifications"

    private const val CHANNEL_HIGH_NAME = "Important Alerts"
    private const val CHANNEL_HIGH_DESC = "Assignments, deadlines, exam updates, official notices, and account security"

    private const val CHANNEL_ROUTINE_NAME = "Updates & Activity"
    private const val CHANNEL_ROUTINE_DESC = "Grades, XP awards, daily quests, badges, streaks, and activity updates"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (mgr.getNotificationChannel(CHANNEL_HIGH_ID) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_HIGH_ID,
                        CHANNEL_HIGH_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = CHANNEL_HIGH_DESC
                        enableVibration(true)
                    }
                )
            }
            if (mgr.getNotificationChannel(CHANNEL_ROUTINE_ID) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ROUTINE_ID,
                        CHANNEL_ROUTINE_NAME,
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = CHANNEL_ROUTINE_DESC
                        enableVibration(false)
                    }
                )
            }
        }
    }

    fun show(
        context: Context,
        idKey: String,
        title: String,
        message: String,
        priority: String = "ROUTINE"
    ) {
        if (title.isBlank() && message.isBlank()) return
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val isHigh = priority.equals("HIGH", ignoreCase = true)
        val channelId = if (isHigh) CHANNEL_HIGH_ID else CHANNEL_ROUTINE_ID
        val compatPriority = if (isHigh) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 1001, intent, piFlags)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "EduSync Update" })
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(compatPriority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(idKey.hashCode(), notification)
        }
    }
}
