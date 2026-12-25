package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.model.MailFolder
import com.edusync.core.model.MailItem
import com.edusync.core.model.MailUser
import com.edusync.core.model.NotificationItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object MailAndNotifRepository {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val me = MailUser("stu-1", "Aarav Kumar", "student@edusync.edu")
    val directory = listOf(
        MailUser("fac-1", "Dr. Priya Nair", "priya@edusync.edu"),
        MailUser("hod-1", "Prof. Karthik Raj", "karthik@edusync.edu"),
        MailUser("stu-2", "Divya Sharma", "divya@edusync.edu"),
        MailUser("stu-3", "Rohan Verma", "rohan@edusync.edu")
    )

    private val _mails = MutableStateFlow(
        listOf(
            MailItem(
                id = "m1",
                sender = directory[0],
                recipient = me,
                subject = "DSA Lab Assignment 3 Feedback",
                body = "Great job on your Two Sum optimal solution. Please also complete the BST traversal exercise before Friday.",
                isRead = false,
                isStarred = true,
                isTrash = false,
                isSentByMe = false,
                createdAt = "10:15 AM"
            ),
            MailItem(
                id = "m2",
                sender = directory[1],
                recipient = me,
                subject = "Department Hackathon Registration",
                body = "Stage 3 project teams can now register for the upcoming inter-college hackathon. Form teams of 3-4 in EduSync.",
                isRead = true,
                isStarred = false,
                isTrash = false,
                isSentByMe = false,
                createdAt = "Yesterday"
            ),
            MailItem(
                id = "m3",
                sender = me,
                recipient = directory[0],
                subject = "Query regarding Lab Exam 2",
                body = "Ma'am, will Dynamic Programming be included in Lab Exam 2?",
                isRead = true,
                isStarred = false,
                isTrash = false,
                isSentByMe = true,
                createdAt = "Nov 25"
            )
        )
    )
    val mails: StateFlow<List<MailItem>> = _mails.asStateFlow()

    private val _notifications = MutableStateFlow(
        listOf(
            NotificationItem("n1", "Daily Challenges Refreshed!", "Complete Easy, Medium & Hard challenges today for up to 100 XP.", "2h", "ACTIVITY", true, type = "DAILY_QUEST_COMPLETE", priority = "ROUTINE", targetType = "LEADERBOARD"),
            NotificationItem("n2", "New Assignment: BST Lab", "Dr. Priya Nair posted a new assignment due Friday.", "Yesterday", "ACADEMIC", true, type = "ASSIGNMENT_POSTED", priority = "HIGH", actorName = "Dr. Priya Nair", targetType = "ASSIGNMENT"),
            NotificationItem("n3", "Assignment Graded", "You scored 92/100 in Data Structures.", "3d", "ACADEMIC", false, type = "ASSIGNMENT_GRADED", priority = "ROUTINE", actorName = "Dr. Priya Nair", targetType = "GRADE"),
            NotificationItem("n4", "Profile Updated", "Your academic and contact details have been saved.", "1w", "SYSTEM", false, type = "SECURITY_ACCOUNT_ALERT", priority = "ROUTINE", targetType = "SECURITY")
        )
    )
    val notifications: StateFlow<List<NotificationItem>> = _notifications.asStateFlow()

    private val _unreadNotifCount = MutableStateFlow(2)
    val unreadNotifCount: StateFlow<Int> = _unreadNotifCount.asStateFlow()

    private val _incomingAlerts = MutableSharedFlow<NotificationItem>(extraBufferCapacity = 16)
    val incomingAlerts: SharedFlow<NotificationItem> = _incomingAlerts.asSharedFlow()

    private val seenNotifIds = LinkedHashSet<String>()
    private val dismissedNotifIds = LinkedHashSet<String>()
    @Volatile
    private var initialNotifSnapshotDone = false

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    fun mailsInFolder(folder: MailFolder, query: String = ""): List<MailItem> {
        val q = query.trim().lowercase()
        return _mails.value.filter { mail ->
            val inFolder = when (folder) {
                MailFolder.INBOX -> !mail.isTrash && !mail.isSentByMe
                MailFolder.SENT -> !mail.isTrash && mail.isSentByMe
                MailFolder.STARRED -> !mail.isTrash && mail.isStarred
                MailFolder.TRASH -> mail.isTrash
            }
            val matchesQuery = q.isEmpty() ||
                mail.subject.lowercase().contains(q) ||
                mail.sender.name.lowercase().contains(q) ||
                mail.sender.email.lowercase().contains(q) ||
                mail.recipient.name.lowercase().contains(q) ||
                mail.recipient.email.lowercase().contains(q) ||
                mail.body.lowercase().contains(q)
            inFolder && matchesQuery
        }
    }

    fun markRead(mailId: String) {
        _mails.value = _mails.value.map { if (it.id == mailId) it.copy(isRead = true) else it }
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch { EduSyncApiClient.markMailRead(mailId) }
        }
    }

    fun toggleStar(mailId: String) {
        var newStar = false
        _mails.value = _mails.value.map {
            if (it.id == mailId) {
                newStar = !it.isStarred
                it.copy(isStarred = newStar)
            } else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch { EduSyncApiClient.setMailStar(mailId, newStar) }
        }
    }

    fun setMailsStar(mailIds: Collection<String>, starred: Boolean) {
        val targetSet = mailIds.filter { it.isNotBlank() }.toSet()
        if (targetSet.isEmpty()) return
        val changedIds = mutableListOf<String>()
        _mails.value = _mails.value.map {
            if (it.id in targetSet && it.isStarred != starred) {
                changedIds += it.id
                it.copy(isStarred = starred)
            } else it
        }
        if (changedIds.isEmpty()) return
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                changedIds.forEach { id -> EduSyncApiClient.setMailStar(id, starred) }
            }
        }
    }

    fun setMailsTrash(mailIds: Collection<String>, trashed: Boolean) {
        val targetSet = mailIds.filter { it.isNotBlank() }.toSet()
        if (targetSet.isEmpty()) return
        val changedIds = mutableListOf<String>()
        _mails.value = _mails.value.map {
            if (it.id in targetSet && it.isTrash != trashed) {
                changedIds += it.id
                it.copy(isTrash = trashed)
            } else it
        }
        if (changedIds.isEmpty()) return
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                changedIds.forEach { id -> EduSyncApiClient.setMailTrash(id, trashed) }
            }
        }
    }

    suspend fun deleteMailsPermanentlyRemote(mailIds: Collection<String>): Result<Int> {
        val uniqueIds = mailIds.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return Result.success(0)
        if (!EduSyncApiClient.hasToken()) {
            val idSet = uniqueIds.toSet()
            _mails.value = _mails.value.filterNot { it.id in idSet }
            persist()
            return Result.success(uniqueIds.size)
        }
        val outcomes = coroutineScope {
            uniqueIds.map { id ->
                async { id to EduSyncApiClient.deleteMailPermanently(id) }
            }.awaitAll()
        }
        val deletedIds = outcomes.filter { it.second.isSuccess }.map { it.first }.toSet()
        if (deletedIds.isNotEmpty()) {
            _mails.value = _mails.value.filterNot { it.id in deletedIds }
            persist()
        }
        if (deletedIds.isEmpty()) {
            val firstError = outcomes.firstNotNullOfOrNull { it.second.exceptionOrNull() }
                ?: IllegalStateException("Could not delete message")
            return Result.failure(firstError)
        }
        return Result.success(deletedIds.size)
    }

    fun toggleTrash(mailId: String) {
        var newTrash = false
        _mails.value = _mails.value.map {
            if (it.id == mailId) {
                newTrash = !it.isTrash
                it.copy(isTrash = newTrash)
            } else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch { EduSyncApiClient.setMailTrash(mailId, newTrash) }
        }
    }

    suspend fun sendMailRemote(recipientEmail: String, subject: String, body: String): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) {
            sendMail(recipientEmail, subject, body)
            return Result.success(Unit)
        }
        val res = EduSyncApiClient.sendMail(recipientEmail, subject, body)
        res.onSuccess { syncFromBackend() }
        return res
    }

    fun sendMail(recipientEmail: String, subject: String, body: String) {
        val currentUser = SessionRepository.session.value
        val senderUser = if (currentUser != null) {
            MailUser(currentUser.id, currentUser.name, currentUser.email)
        } else me
        val target = directory.find { it.email.equals(recipientEmail.trim(), ignoreCase = true) }
            ?: MailUser("ext", recipientEmail.substringBefore("@"), recipientEmail.trim())
        val newMail = MailItem(
            id = "m-${System.currentTimeMillis()}",
            sender = senderUser,
            recipient = target,
            subject = subject.trim(),
            body = body.trim(),
            isRead = true,
            isStarred = false,
            isTrash = false,
            isSentByMe = true,
            createdAt = "Just now"
        )
        _mails.value = listOf(newMail) + _mails.value
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                EduSyncApiClient.sendMail(recipientEmail, subject, body)
                syncFromBackend()
            }
        }
    }

    fun markNotificationRead(notifId: String) {
        var changed = false
        _notifications.value = _notifications.value.map {
            if (it.id == notifId && it.isNew) {
                changed = true
                it.copy(isNew = false)
            } else it
        }
        if (changed) {
            _unreadNotifCount.value = (_unreadNotifCount.value - 1).coerceAtLeast(0)
            persist()
            if (EduSyncApiClient.hasToken()) {
                syncScope.launch {
                    EduSyncApiClient.markNotificationRead(notifId).onSuccess { count ->
                        if (count != null) _unreadNotifCount.value = count
                    }
                }
            }
        }
    }

    suspend fun toggleTrashRemote(mailId: String): Result<Boolean> {
        var newTrash = false
        _mails.value = _mails.value.map {
            if (it.id == mailId) {
                newTrash = !it.isTrash
                it.copy(isTrash = newTrash)
            } else it
        }
        persist()
        return if (EduSyncApiClient.hasToken()) {
            EduSyncApiClient.setMailTrash(mailId, newTrash).map { newTrash }
        } else {
            Result.success(newTrash)
        }
    }

    suspend fun markAllNotificationsReadRemote(category: String = "ALL"): Result<Unit> {
        val cat = category.trim().uppercase()
        _notifications.value = _notifications.value.map {
            if (cat == "ALL" || cat.isBlank() || it.category.equals(cat, ignoreCase = true)) {
                it.copy(isNew = false)
            } else it
        }
        _unreadNotifCount.value = _notifications.value.count { it.isNew }
        persist()
        return if (EduSyncApiClient.hasToken()) {
            EduSyncApiClient.markAllNotificationsRead(category).onSuccess { count ->
                if (count != null) _unreadNotifCount.value = count
            }.map { }
        } else {
            Result.success(Unit)
        }
    }

    fun markAllNotificationsRead() {
        _notifications.value = _notifications.value.map { it.copy(isNew = false) }
        _unreadNotifCount.value = 0
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                EduSyncApiClient.markAllNotificationsRead().onSuccess { count ->
                    if (count != null) _unreadNotifCount.value = count
                }
            }
        }
    }

    fun removeNotificationLocally(notifId: String): Pair<NotificationItem, Int>? {
        val current = _notifications.value
        val idx = current.indexOfFirst { it.id == notifId }
        if (idx < 0) return null
        val removed = current[idx]
        synchronized(dismissedNotifIds) {
            dismissedNotifIds.add(notifId)
            trimDismissedLocked()
        }
        _notifications.value = current.filterNot { it.id == notifId }
        if (removed.isNew) {
            _unreadNotifCount.value = (_unreadNotifCount.value - 1).coerceAtLeast(0)
        }
        persist()
        return removed to idx
    }

    fun restoreNotificationLocally(item: NotificationItem, index: Int) {
        synchronized(dismissedNotifIds) {
            dismissedNotifIds.remove(item.id)
        }
        val list = _notifications.value.toMutableList()
        if (list.any { it.id == item.id }) return
        val safeIdx = index.coerceIn(0, list.size)
        list.add(safeIdx, item)
        _notifications.value = list
        if (item.isNew) {
            _unreadNotifCount.value = _unreadNotifCount.value + 1
        }
        persist()
    }

    fun commitDeleteNotificationRemote(notifId: String) {
        if (notifId.isBlank() || !EduSyncApiClient.hasToken()) return
        syncScope.launch {
            EduSyncApiClient.deleteNotification(notifId).onSuccess { count ->
                if (count != null) _unreadNotifCount.value = count
            }
        }
    }

    fun deleteNotification(notifId: String) {
        if (notifId.isBlank()) return
        removeNotificationLocally(notifId)
        commitDeleteNotificationRemote(notifId)
    }

    fun clearAllNotifications() {
        val currentIds = _notifications.value.map { it.id }.filter { it.isNotBlank() }
        if (currentIds.isNotEmpty()) {
            synchronized(dismissedNotifIds) {
                dismissedNotifIds.addAll(currentIds)
                trimDismissedLocked()
            }
        }
        _notifications.value = emptyList()
        _unreadNotifCount.value = 0
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch { EduSyncApiClient.clearAllNotifications() }
        }
    }

    suspend fun refreshUnreadCount(): Result<Int> {
        if (!EduSyncApiClient.hasToken()) {
            val local = _notifications.value.count { it.isNew }
            _unreadNotifCount.value = local
            return Result.success(local)
        }
        return EduSyncApiClient.fetchUnreadNotificationCount().onSuccess { count ->
            _unreadNotifCount.value = count
        }
    }

    suspend fun fetchNotificationsPageRemote(
        category: String = "ALL",
        cursor: String? = null,
        limit: Int = 20
    ): Result<EduSyncApiClient.NotificationsPage> {
        if (!EduSyncApiClient.hasToken()) {
            val filtered = _notifications.value.filter { n ->
                category.equals("ALL", ignoreCase = true) ||
                    n.category.equals(category, ignoreCase = true)
            }
            return Result.success(
                EduSyncApiClient.NotificationsPage(
                    items = filtered,
                    unreadCount = _notifications.value.count { it.isNew },
                    nextCursor = null
                )
            )
        }
        return EduSyncApiClient.fetchNotificationsPage(category, cursor, limit).onSuccess { page ->
            val visible = synchronized(dismissedNotifIds) {
                page.items.filterNot { it.id in dismissedNotifIds }
            }
            if (cursor == null && category.equals("ALL", ignoreCase = true)) {
                _notifications.value = visible
                _unreadNotifCount.value = page.unreadCount
                emitNewlyArrivedAlerts(visible)
                persist()
            } else if (cursor == null) {
                _unreadNotifCount.value = page.unreadCount
            }
        }
    }

    private fun trimDismissedLocked() {
        while (dismissedNotifIds.size > 200) {
            val it = dismissedNotifIds.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }

    /**
     * Inserts a real-time WebSocket notification immediately so unread badges and the Alerts tab
     * update in <50ms before the background REST reconciliation completes.
     */
    fun prependRealtimeAlert(item: NotificationItem) {
        if (item.title.isBlank() && item.message.isBlank()) return
        val effectiveId = item.id.ifBlank { "rt-${System.currentTimeMillis()}" }
        val isNewId = synchronized(seenNotifIds) {
            if (_notifications.value.any { it.id == effectiveId }) false
            else {
                seenNotifIds.add(effectiveId)
                true
            }
        }
        if (!isNewId) return
        val normalized = item.copy(id = effectiveId, isNew = true)
        _notifications.value = listOf(normalized) + _notifications.value
        _unreadNotifCount.value = _unreadNotifCount.value + 1
        _incomingAlerts.tryEmit(normalized)
        persist()
    }

    fun clearMockDataForLiveSession() {
        _mails.value = emptyList()
        _notifications.value = emptyList()
        _unreadNotifCount.value = 0
        synchronized(seenNotifIds) {
            seenNotifIds.clear()
            initialNotifSnapshotDone = false
        }
        synchronized(dismissedNotifIds) {
            dismissedNotifIds.clear()
        }
    }

    suspend fun syncFromBackend(): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) return Result.success(Unit)
        var userId = SessionRepository.session.value?.id.orEmpty()
        if (userId.isBlank()) {
            userId = EduSyncApiClient.fetchMe().getOrNull()?.id.orEmpty()
        }
        val (mailRes, notifResult) = coroutineScope {
            val mailDeferred = async {
                if (userId.isNotBlank()) {
                    EduSyncApiClient.fetchMails(userId).onSuccess { _mails.value = it }
                } else {
                    Result.success(emptyList())
                }
            }
            val notifDeferred = async {
                EduSyncApiClient.fetchNotificationsPage(category = "ALL", cursor = null, limit = 30)
                    .onSuccess { page ->
                        val visible = synchronized(dismissedNotifIds) {
                            page.items.filterNot { it.id in dismissedNotifIds }
                        }
                        _notifications.value = visible
                        _unreadNotifCount.value = page.unreadCount
                        emitNewlyArrivedAlerts(visible)
                    }
            }
            mailDeferred.await() to notifDeferred.await()
        }
        persist()
        return if (notifResult.isFailure) notifResult.map { } else mailRes.map { }
    }

    private fun emitNewlyArrivedAlerts(fetched: List<NotificationItem>) {
        val newlyArrived = mutableListOf<NotificationItem>()
        synchronized(seenNotifIds) {
            if (!initialNotifSnapshotDone) {
                fetched.forEach { seenNotifIds.add(it.id) }
                initialNotifSnapshotDone = true
                return
            }
            for (item in fetched) {
                if (item.id.isNotBlank() && seenNotifIds.add(item.id) && item.isNew) {
                    newlyArrived += item
                }
            }
            // Keep memory bounded on low-RAM devices.
            while (seenNotifIds.size > 200) {
                val it = seenNotifIds.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
        }
        newlyArrived.asReversed().forEach { _incomingAlerts.tryEmit(it) }
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _mails.value.forEach { m ->
            appendLine(
                PersistenceCodec.joinFields(
                    "ML", m.id,
                    m.sender.id, m.sender.name, m.sender.email,
                    m.recipient.id, m.recipient.name, m.recipient.email,
                    m.subject, m.body,
                    m.isRead, m.isStarred, m.isTrash, m.isSentByMe, m.createdAt
                )
            )
        }
        _notifications.value.forEach { n ->
            appendLine(
                PersistenceCodec.joinFields(
                    "NF", n.id, n.title, n.message, n.timeLabel, n.category, n.isNew,
                    n.type, n.priority, n.actorName, n.targetType, n.targetId, n.createdAtIso, n.groupKey
                )
            )
        }
        synchronized(dismissedNotifIds) {
            dismissedNotifIds.forEach { id ->
                appendLine(PersistenceCodec.joinFields("DN", id))
            }
        }
    }

    internal fun restoreState(raw: String) {
        val parsedMails = mutableListOf<MailItem>()
        val parsedNotifs = mutableListOf<NotificationItem>()
        val parsedDismissed = mutableListOf<String>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "ML" -> if (p.size >= 15) {
                        parsedMails += MailItem(
                            id = p[1],
                            sender = MailUser(p[2], p[3], p[4]),
                            recipient = MailUser(p[5], p[6], p[7]),
                            subject = p[8],
                            body = p[9],
                            isRead = p[10].toBoolean(),
                            isStarred = p[11].toBoolean(),
                            isTrash = p[12].toBoolean(),
                            isSentByMe = p[13].toBoolean(),
                            createdAt = p[14]
                        )
                    }
                    "NF" -> if (p.size >= 7) {
                        parsedNotifs += NotificationItem(
                            id = p[1],
                            title = p[2],
                            message = p[3],
                            timeLabel = p[4],
                            category = p[5],
                            isNew = p[6].toBoolean(),
                            type = p.getOrElse(7) { "" },
                            priority = p.getOrElse(8) { "ROUTINE" }.ifBlank { "ROUTINE" },
                            actorName = p.getOrElse(9) { "" },
                            targetType = p.getOrElse(10) { "" },
                            targetId = p.getOrElse(11) { "" },
                            createdAtIso = p.getOrElse(12) { "" },
                            groupKey = p.getOrElse(13) { "" }
                        )
                    }
                    "DN" -> if (p.size >= 2 && p[1].isNotBlank()) {
                        parsedDismissed += p[1]
                    }
                }
            }
        }
        if (parsedDismissed.isNotEmpty()) {
            synchronized(dismissedNotifIds) {
                dismissedNotifIds.clear()
                dismissedNotifIds.addAll(parsedDismissed.takeLast(200))
            }
        }
        if (parsedMails.isNotEmpty()) _mails.value = parsedMails
        if (parsedNotifs.isNotEmpty()) {
            _notifications.value = parsedNotifs
            _unreadNotifCount.value = parsedNotifs.count { it.isNew }
        }
    }
}
