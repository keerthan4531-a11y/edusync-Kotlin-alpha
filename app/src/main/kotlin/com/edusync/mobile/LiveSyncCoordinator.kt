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
 * Single centralized coordinator for real-time WebSocket updates, gentle foreground polling,
 * and Android system notifications across all roles (Student, Faculty, HOD, AI Admin).
 */
object LiveSyncCoordinator {

    private const val FOREGROUND_POLL_INTERVAL_MS = 25_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notifSyncInFlight = AtomicBoolean(false)
    private val classroomSyncInFlight = AtomicBoolean(false)
    private val facultySyncInFlight = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var pollJob: Job? = null

    @Volatile
    private var alertCollectorStarted = false

    fun init(context: Context) {
        appContext = context.applicationContext
        EduSyncSystemNotifier.ensureChannel(context.applicationContext)
        if (!alertCollectorStarted) {
            alertCollectorStarted = true
            scope.launch {
                MailAndNotifRepository.incomingAlerts.collect { item ->
                    val ctx = appContext ?: return@collect
                    EduSyncSystemNotifier.show(ctx, item.id, item.title, item.message)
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
                com.edusync.core.model.UserRole.STUDENT -> {
                    launch { runCatching { StudentRepository.syncFromBackend() } }
                    launch { runCatching { ClassroomRepository.syncFromBackend() } }
                    launch { runCatching { Stage3Repository.syncFromBackend() } }
                    launch { runCatching { Stage4Repository.syncFromBackend() } }
                }
                com.edusync.core.model.UserRole.FACULTY -> {
                    launch { runCatching { FacultyRepository.syncFromBackend(force = true) } }
                }
                com.edusync.core.model.UserRole.HOD -> {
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
                delay(FOREGROUND_POLL_INTERVAL_MS)
                if (!EduSyncApiClient.hasToken()) break
                triggerNotifSync()
            }
        }
    }

    fun onAppPaused() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun handleRealtimeEvent(eventType: String) {
        // Any domain or notification event triggers a fresh persistent notification sync.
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
        if (!notifSyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                // Small coalescing window avoids hammering the server during burst notifications.
                delay(200L)
                MailAndNotifRepository.syncFromBackend()
            } finally {
                notifSyncInFlight.set(false)
            }
        }
    }

    private fun triggerClassroomSync() {
        if (!classroomSyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                delay(250L)
                ClassroomRepository.syncFromBackend()
            } finally {
                classroomSyncInFlight.set(false)
            }
        }
    }

    private fun triggerFacultySync() {
        if (!facultySyncInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                delay(250L)
                FacultyRepository.syncFromBackend()
            } finally {
                facultySyncInFlight.set(false)
            }
        }
    }
}
