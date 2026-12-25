package com.edusync.mobile

import android.content.Context
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.StudentRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.model.NotificationItem
import com.edusync.core.model.UserRole
import com.edusync.mobile.notifications.EduSyncSystemNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single centralized coordinator for real-time WebSocket updates, adaptive foreground polling
 * (5s when WS disconnected, 15s safety poll when connected), and Android system notifications.
 */
object LiveSyncCoordinator {

    private const val DISCONNECTED_POLL_INTERVAL_MS = 5_000L
    private const val CONNECTED_POLL_INTERVAL_MS = 15_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val notifSyncInFlight = AtomicBoolean(false)
    private val notifSyncDirty = AtomicBoolean(false)

    private val classroomSyncInFlight = AtomicBoolean(false)
    private val classroomSyncDirty = AtomicBoolean(false)

    private val facultySyncInFlight = AtomicBoolean(false)
    private val facultySyncDirty = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var pollJob: Job? = null

    @Volatile
    private var collectorsStarted = false

    fun init(context: Context) {
        appContext = context.applicationContext
        EduSyncSystemNotifier.ensureChannel(context.applicationContext)
        if (!collectorsStarted) {
            collectorsStarted = true
            scope.launch {
                MailAndNotifRepository.incomingAlerts.collect { item ->
                    val ctx = appContext ?: return@collect
                    EduSyncSystemNotifier.show(ctx, item.id, item.title, item.message, item.priority)
                }
            }
            // Apply WS NOTIF_NEW payload immediately (<50ms UI & badge update).
            scope.launch {
                EduSyncWsClient.notifications.collect { evt ->
                    if (evt.eventType == "NOTIF_NEW" && (evt.title.isNotBlank() || evt.message.isNotBlank())) {
                        val effectiveId = evt.notifId.ifBlank {
                            "ws-${evt.title.hashCode()}-${evt.message.hashCode()}-${System.currentTimeMillis() / 2000L}"
                        }
                        MailAndNotifRepository.prependRealtimeAlert(
                            NotificationItem(
                                id = effectiveId,
                                title = evt.title,
                                message = evt.message,
                                timeLabel = "Just now",
                                category = evt.kind,
                                isNew = true,
                                type = evt.type,
                                priority = evt.priority,
                                actorName = evt.actorName,
                                targetType = evt.targetType,
                                targetId = evt.targetId
                            )
                        )
                    }
                }
            }
        }
    }

    fun startIfAuthenticated(forceRestartWs: Boolean = false) {
        if (!EduSyncApiClient.hasToken()) return
        EduSyncWsClient.start(forceRestart = forceRestartWs) { eventType ->
            handleRealtimeEvent(eventType)
        }
    }

    fun syncAllNow() {
        if (!EduSyncApiClient.hasToken()) return
        val role = SessionRepository.session.value?.role
        scope.launch {
            launch { runCatching { MailAndNotifRepository.syncFromBackend() } }
            when (role) {
                UserRole.STUDENT -> {
                    launch { runCatching { StudentRepository.syncFromBackend() } }
                    launch { runCatching { ClassroomRepository.syncFromBackend() } }
                    launch { runCatching { Stage3Repository.syncFromBackend() } }
                    launch { runCatching { Stage4Repository.syncFromBackend() } }
                }
                UserRole.FACULTY -> {
                    launch { runCatching { FacultyRepository.syncFromBackend(force = true) } }
                }
                UserRole.HOD -> {
                    launch { runCatching { HodRepository.syncFromBackend() } }
                    launch { runCatching { FacultyRepository.syncFromBackend(force = true) } }
                }
                else -> {
                    launch { runCatching { StudentRepository.syncFromBackend() } }
                    launch { runCatching { ClassroomRepository.syncFromBackend() } }
                    launch { runCatching { FacultyRepository.syncFromBackend(force = true) } }
                    launch { runCatching { HodRepository.syncFromBackend() } }
                }
            }
        }
    }

    fun onAppResumed() {
        if (!EduSyncApiClient.hasToken()) return
        startIfAuthenticated()
        triggerNotifSync()
        triggerClassroomSync()
        triggerFacultySync()
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive && EduSyncApiClient.hasToken()) {
                val interval = if (EduSyncWsClient.isConnected.value) {
                    CONNECTED_POLL_INTERVAL_MS
                } else {
                    DISCONNECTED_POLL_INTERVAL_MS
                }
                delay(interval)
                if (!EduSyncApiClient.hasToken()) break
                triggerNotifSync()
                if (!EduSyncWsClient.isConnected.value) {
                    triggerClassroomSync()
                    triggerFacultySync()
                }
            }
        }
    }

    fun onAppPaused() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun handleRealtimeEvent(eventType: String) {
        when (eventType) {
            "NOTIF_NEW",
            "MAIL_NEW",
            "ANNOUNCEMENT_NEW",
            "ASSIGNMENT_NEW",
            "ASSIGNMENT_GRADED",
            "MATERIAL_NEW",
            "SUBMISSION_NEW",
            "CLASSROOM_CHAT",
            "CLASSROOM_INVITE",
            "CLASSROOM_JOINED",
            "CLASSROOM_REMOVED",
            "APPROVAL_UPDATED",
            "LEAVE_UPDATED",
            "ATTENDANCE_MARKED",
            "MARKS_UPDATED",
            "FORUM_REPLY",
            "EVENT_NEW",
            "BADGE_EARNED",
            "CERT_ISSUED" -> triggerNotifSync()
        }

        when (eventType) {
            "MAIL_NEW",
            "ANNOUNCEMENT_NEW",
            "ASSIGNMENT_NEW",
            "ASSIGNMENT_GRADED",
            "MATERIAL_NEW",
            "SUBMISSION_NEW",
            "CLASSROOM_CHAT",
            "CLASSROOM_INVITE",
            "CLASSROOM_JOINED",
            "CLASSROOM_REMOVED" -> triggerClassroomSync()
        }

        if (eventType == "SUBMISSION_NEW" ||
            eventType == "CLASSROOM_JOINED" ||
            eventType == "CLASSROOM_INVITE" ||
            eventType == "CLASSROOM_REMOVED" ||
            eventType == "CLASSROOM_CHAT" ||
            eventType == "MAIL_NEW" ||
            eventType == "LEAVE_UPDATED" ||
            eventType == "APPROVAL_UPDATED" ||
            eventType == "ATTENDANCE_MARKED" ||
            eventType == "MARKS_UPDATED"
        ) {
            triggerFacultySync()
        }

        if (eventType == "APPROVAL_UPDATED") {
            scope.launch { runCatching { HodRepository.syncFromBackend() } }
        }

        if (eventType == "ASSIGNMENT_GRADED" || eventType == "BADGE_EARNED" || eventType == "CERT_ISSUED") {
            scope.launch { runCatching { SessionRepository.restoreRemoteSessionIfPresent() } }
        }
    }

    private fun triggerNotifSync() {
        notifSyncDirty.set(true)
        if (!notifSyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (notifSyncDirty.compareAndSet(true, false)) {
                    delay(50L)
                    runCatching { MailAndNotifRepository.syncFromBackend() }
                }
            } finally {
                notifSyncInFlight.set(false)
            }
        }
    }

    private fun triggerClassroomSync() {
        classroomSyncDirty.set(true)
        if (!classroomSyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (classroomSyncDirty.compareAndSet(true, false)) {
                    delay(80L)
                    runCatching { ClassroomRepository.syncFromBackend() }
                }
            } finally {
                classroomSyncInFlight.set(false)
            }
        }
    }

    private fun triggerFacultySync() {
        facultySyncDirty.set(true)
        if (!facultySyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (facultySyncDirty.compareAndSet(true, false)) {
                    delay(80L)
                    runCatching { FacultyRepository.syncFromBackend() }
                }
            } finally {
                facultySyncInFlight.set(false)
            }
        }
    }
}
