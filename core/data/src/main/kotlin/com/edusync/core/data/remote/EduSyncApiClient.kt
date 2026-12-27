package com.edusync.core.data.remote

import com.edusync.core.model.AnnouncementItem
import com.edusync.core.model.AssignmentItem
import com.edusync.core.model.AssignmentSubmissionItem
import com.edusync.core.model.BadgeItem
import com.edusync.core.model.ClassroomItem
import com.edusync.core.model.DailyChallengeItem
import com.edusync.core.model.DailyChallengeStatus
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.MailItem
import com.edusync.core.model.MailUser
import com.edusync.core.model.NotificationItem
import com.edusync.core.model.PendingClassroomInvite
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String
)

data class RemoteAuthPayload(
    val tokens: AuthTokens,
    val user: UserSession
)

/**
 * Lightweight zero-dependency REST client for the live EduSync Rust backend.
 */
object EduSyncApiClient {

    @Volatile
    var baseUrl: String = "https://edusync-backend-latest.onrender.com"

    @Volatile
    private var accessToken: String = ""

    @Volatile
    private var refreshToken: String = ""

    private var onTokensChanged: ((AuthTokens?) -> Unit)? = null

    fun attachTokenCallbacks(
        initialTokens: AuthTokens?,
        onChange: (AuthTokens?) -> Unit
    ) {
        accessToken = initialTokens?.accessToken.orEmpty()
        refreshToken = initialTokens?.refreshToken.orEmpty()
        onTokensChanged = onChange
    }

    fun hasToken(): Boolean = accessToken.isNotBlank()

    fun currentAccessToken(): String = accessToken

    fun clearTokens() {
        accessToken = ""
        refreshToken = ""
        onTokensChanged?.invoke(null)
    }

    private fun saveTokens(tokens: AuthTokens) {
        accessToken = tokens.accessToken
        refreshToken = tokens.refreshToken
        onTokensChanged?.invoke(tokens)
    }

    suspend fun login(email: String, password: String): Result<RemoteAuthPayload> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("email" to email.trim(), "password" to password)
            executeJson("POST", "/api/auth/login", body, auth = false).mapCatching { root ->
                val data = root.obj("data") ?: error("Missing data")
                val tokens = AuthTokens(
                    accessToken = data.str("access_token"),
                    refreshToken = data.str("refresh_token")
                )
                val user = parseUserSession(data.obj("user") ?: error("Missing user"))
                saveTokens(tokens)
                RemoteAuthPayload(tokens, user)
            }
        }

    suspend fun register(name: String, email: String, password: String): Result<RemoteAuthPayload> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj(
                "name" to name.trim(),
                "email" to email.trim(),
                "password" to password
            )
            executeJson("POST", "/api/auth/register", body, auth = false).mapCatching { root ->
                val data = root.obj("data") ?: error("Missing data")
                val tokens = AuthTokens(
                    accessToken = data.str("access_token"),
                    refreshToken = data.str("refresh_token")
                )
                val user = parseUserSession(data.obj("user") ?: error("Missing user"))
                saveTokens(tokens)
                RemoteAuthPayload(tokens, user)
            }
        }

    suspend fun fetchMe(): Result<UserSession> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/auth/me", null).mapCatching { root ->
            parseUserSession(root.obj("data") ?: error("Missing user"))
        }
    }

    suspend fun logout(): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("refresh_token" to refreshToken)
        val result = executeAuthed("POST", "/api/auth/logout", body).map { }
        clearTokens()
        result
    }

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "current_password" to currentPassword,
            "new_password" to newPassword
        )
        executeAuthed("POST", "/api/auth/change-password", body).mapCatching { root ->
            root.obj("data")?.str("message").orEmpty().ifBlank { "Password updated" }
        }
    }

    suspend fun forgotPassword(email: String): Result<String> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("email" to email.trim())
        executeJson("POST", "/api/auth/forgot-password", body, auth = false).mapCatching { root ->
            root.obj("data")?.str("message").orEmpty().ifBlank { "Reset request submitted" }
        }
    }

    suspend fun resetPasswordWithToken(
        token: String,
        newPassword: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("token" to token.trim(), "new_password" to newPassword)
        executeJson("POST", "/api/auth/reset-password", body, auth = false).mapCatching { root ->
            root.obj("data")?.str("message").orEmpty().ifBlank { "Password reset" }
        }
    }

    suspend fun fetchAppConfig(): Result<AppControlConfig> = withContext(Dispatchers.IO) {
        executeJson("GET", "/api/app-config", null, auth = false).mapCatching { root ->
            val data = root.obj("data") ?: error("Missing app config")
            AppControlConfig(
                maintenanceMode = data.bool("maintenance_mode"),
                maintenanceMessage = data.str("maintenance_message"),
                allowStudentRegistration = data.bool("allow_student_registration", true),
                globalAnnouncement = data.str("global_announcement"),
                stage2Enabled = data.bool("stage2_enabled", true),
                stage3Enabled = data.bool("stage3_enabled", true),
                stage4Enabled = data.bool("stage4_enabled", true)
            )
        }
    }

    suspend fun fetchDailyStatus(): Result<DailyChallengeStatus> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/daily-challenge/status", null).mapCatching { root ->
            parseDailyStatus(root.obj("data") ?: error("Missing daily status"))
        }
    }

    suspend fun completeDailyChallenge(key: String): Result<DailyChallengeStatus> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("key" to key)
            executeAuthed("POST", "/api/daily-challenge/complete", body).mapCatching { root ->
                parseDailyStatus(root.obj("data") ?: error("Missing daily status"))
            }
        }

    suspend fun fetchBadges(): Result<List<BadgeItem>> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/badges", null).mapCatching { root ->
            root.arr("data").map { item ->
                BadgeItem(
                    id = item.str("id"),
                    name = item.str("title"),
                    description = item.str("description"),
                    earned = item.bool("unlocked"),
                    earnedAt = item["earned_date"]?.toString()
                )
            }
        }
    }

    suspend fun fetchLeaderboard(limit: Int = 20): Result<List<LeaderboardEntry>> =
        withContext(Dispatchers.IO) {
            executeAuthed("GET", "/api/leaderboard?limit=$limit", null).mapCatching { root ->
                root.arr("data").map { item ->
                    LeaderboardEntry(
                        id = item.str("user_id"),
                        rank = item.intVal("rank", 1),
                        name = item.str("name"),
                        department = item.str("department"),
                        level = item.intVal("level", 1),
                        xp = item.intVal("xp", 0)
                    )
                }
            }
        }

    suspend fun registerPublicKey(publicKeyB64: String): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("public_key" to publicKeyB64)
        executeAuthed("POST", "/api/users/public-key", body).map { }
    }

    suspend fun fetchPublicKey(email: String): Result<String?> = withContext(Dispatchers.IO) {
        val enc = java.net.URLEncoder.encode(email.trim(), "UTF-8")
        executeAuthed("GET", "/api/users/public-key?email=$enc", null).mapCatching { root ->
            root.obj("data")?.get("public_key")?.toString()
                ?.takeUnless { it.isBlank() || it == "null" }
        }
    }

    suspend fun fetchClassrooms(): Result<List<ClassroomItem>> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/classrooms", null).mapCatching { root ->
            root.arr("data").map { parseClassroom(it) }
        }
    }

    suspend fun joinClassroom(code: String): Result<ClassroomItem> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("code" to code.trim().uppercase())
        executeAuthed("POST", "/api/classrooms/join", body).mapCatching { root ->
            parseClassroom(root.obj("data") ?: error("Missing classroom"))
        }
    }

    suspend fun fetchClassroomInvites(): Result<List<PendingClassroomInvite>> =
        withContext(Dispatchers.IO) {
            executeAuthed("GET", "/api/classrooms/invites", null).mapCatching { root ->
                root.arr("data").map { m ->
                    PendingClassroomInvite(
                        requestId = m.str("_id").ifBlank { m.str("id") },
                        classroomId = m.str("classroom_id"),
                        classroomName = m.str("classroom_name"),
                        classroomCode = m.str("classroom_code"),
                        facultyName = m.str("faculty_name"),
                        facultyEmail = m.str("faculty_email"),
                        createdAt = m.str("created_at").take(10)
                    )
                }
            }
        }

    suspend fun respondClassroomInvite(requestId: String, accept: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("accept" to accept)
            executeAuthed("POST", "/api/classrooms/invites/$requestId/respond", body).map { }
        }

    suspend fun fetchAnnouncements(): Result<List<AnnouncementItem>> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/classrooms/announcements", null).mapCatching { root ->
            root.arr("data").map { m ->
                AnnouncementItem(
                    id = m.str("_id").ifBlank { m.str("id") },
                    classroomId = m.str("classroom_id"),
                    content = m.str("message"),
                    createdAt = m.str("created_at").take(16).replace('T', ' '),
                    authorName = m.str("author_name").ifBlank { "Faculty" },
                    pinned = m.bool("pinned", false),
                    attachmentTag = m.str("attachment_tag"),
                    reactions = ClassroomMgmtRemoteApi.parseReactions(m),
                    replies = ClassroomMgmtRemoteApi.parseReplies(m)
                )
            }
        }
    }

    suspend fun fetchAssignments(): Result<List<AssignmentItem>> = withContext(Dispatchers.IO) {
        val asgRes = executeAuthed("GET", "/api/classrooms/assignments", null)
        val subRes = executeAuthed("GET", "/api/classrooms/submissions", null)
        asgRes.mapCatching { root ->
            val subsByAsg = subRes.getOrNull()?.arr("data")?.associateBy { it.str("assignment_id") }.orEmpty()
            root.arr("data").map { m ->
                val id = m.str("_id")
                val subMap = subsByAsg[id]
                val sub = subMap?.let { s ->
                    AssignmentSubmissionItem(
                        id = s.str("_id"),
                        code = s.str("content"),
                        grade = (s["score"] as? Number)?.toInt(),
                        feedback = s.str("feedback"),
                        status = s.str("status"),
                        createdAt = s.str("submitted_at").take(10)
                    )
                }
                AssignmentItem(
                    id = id,
                    classroomId = m.str("classroom_id"),
                    title = m.str("title"),
                    description = m.str("description"),
                    dueDate = m.str("due_date"),
                    xpReward = m.intVal("xp_reward", 50),
                    coinReward = m.intVal("coin_reward", 25),
                    maxPoints = m.intVal("max_points", 100),
                    submission = sub
                )
            }
        }
    }

    suspend fun submitAssignment(assignmentId: String, content: String): Result<AssignmentSubmissionItem> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("content" to content)
            executeAuthed("POST", "/api/assignments/$assignmentId/submit", body).mapCatching { root ->
                val s = root.obj("data") ?: error("Missing submission")
                AssignmentSubmissionItem(
                    id = s.str("_id"),
                    code = s.str("content"),
                    grade = (s["score"] as? Number)?.toInt(),
                    feedback = s.str("feedback"),
                    status = s.str("status"),
                    createdAt = s.str("submitted_at").take(10)
                )
            }
        }

    suspend fun fetchMails(currentUserId: String): Result<List<MailItem>> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/mail", null).mapCatching { root ->
            root.arr("data").map { m ->
                val senderId = m.str("sender_id")
                val recipientEmail = m.str("recipient_email")
                val isSentByMe = senderId == currentUserId
                val encrypted = m.bool("encrypted")
                val rawBody = m.str("body")
                val iv = m["iv"]?.toString()?.takeUnless { it.isBlank() || it == "null" }
                val senderPub = m["sender_pub_key"]?.toString()?.takeUnless { it.isBlank() || it == "null" }
                val finalBody = if (encrypted && !iv.isNullOrBlank() && !isSentByMe && !senderPub.isNullOrBlank()) {
                    E2eeCrypto.decryptFrom(senderPub, rawBody, iv) ?: "[Encrypted E2EE Message]"
                } else if (encrypted && !iv.isNullOrBlank() && isSentByMe) {
                    val recipientPub = fetchPublicKey(recipientEmail).getOrNull()
                    if (!recipientPub.isNullOrBlank()) {
                        E2eeCrypto.decryptFrom(recipientPub, rawBody, iv) ?: "[Encrypted E2EE Message Sent]"
                    } else {
                        "[Encrypted E2EE Message Sent]"
                    }
                } else {
                    rawBody
                }
                val starredBy = (m["starred_by"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                val trashedBy = (m["trashed_by"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                MailItem(
                    id = m.str("_id").ifBlank { m.str("id") },
                    sender = MailUser(senderId, m.str("sender_name"), m.str("sender_email")),
                    recipient = MailUser(m.str("recipient_id"), m.str("recipient_name"), recipientEmail),
                    subject = m.str("subject"),
                    body = finalBody,
                    isRead = isSentByMe || m.bool("read_by_recipient"),
                    isStarred = starredBy.contains(currentUserId),
                    isTrash = trashedBy.contains(currentUserId),
                    isSentByMe = isSentByMe,
                    createdAt = m.str("created_at").take(16).replace('T', ' ')
                )
            }
        }
    }

    suspend fun sendMail(recipientEmail: String, subject: String, body: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val recipientPub = fetchPublicKey(recipientEmail).getOrNull()
            val envelope = if (!recipientPub.isNullOrBlank()) {
                E2eeCrypto.encryptFor(recipientPub, body)
            } else null

            val payload = if (envelope != null) {
                MiniJson.obj(
                    "recipient_email" to recipientEmail.trim(),
                    "subject" to subject.trim(),
                    "body" to envelope.ciphertextB64,
                    "encrypted" to true,
                    "iv" to envelope.ivB64,
                    "sender_pub_key" to envelope.senderPublicKeyB64
                )
            } else {
                MiniJson.obj(
                    "recipient_email" to recipientEmail.trim(),
                    "subject" to subject.trim(),
                    "body" to body.trim(),
                    "encrypted" to false
                )
            }
            executeAuthed("POST", "/api/mail/send", payload).map { }
        }

    suspend fun markMailRead(mailId: String): Result<Unit> = withContext(Dispatchers.IO) {
        executeAuthed("POST", "/api/mail/$mailId/read", "{}").map { }
    }

    suspend fun setMailStar(mailId: String, value: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        executeAuthed("POST", "/api/mail/$mailId/star", MiniJson.obj("value" to value)).map { }
    }

    suspend fun setMailTrash(mailId: String, value: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        executeAuthed("POST", "/api/mail/$mailId/trash", MiniJson.obj("value" to value)).map { }
    }

    suspend fun deleteMailPermanently(mailId: String): Result<Unit> = withContext(Dispatchers.IO) {
        executeAuthed("DELETE", "/api/mail/$mailId", null).map { }
    }

    data class NotificationsPage(
        val items: List<NotificationItem>,
        val unreadCount: Int,
        val nextCursor: String?
    )

    suspend fun fetchNotifications(): Result<List<NotificationItem>> =
        fetchNotificationsPage(category = "ALL", cursor = null, limit = 30).map { it.items }

    suspend fun fetchNotificationsPage(
        category: String = "ALL",
        cursor: String? = null,
        limit: Int = 20
    ): Result<NotificationsPage> = withContext(Dispatchers.IO) {
        val cat = URLEncoder.encode(category.trim().uppercase().ifBlank { "ALL" }, "UTF-8")
        val cursorParam = if (!cursor.isNullOrBlank()) {
            "&cursor=${URLEncoder.encode(cursor, "UTF-8")}"
        } else {
            ""
        }
        executeAuthed("GET", "/api/notifications?category=$cat&limit=${limit.coerceIn(1, 60)}$cursorParam", null)
            .mapCatching { root ->
                val dataObj = root.obj("data")
                if (dataObj != null && dataObj.containsKey("items")) {
                    val items = dataObj.arr("items").map { parseNotification(it) }
                    val unread = dataObj.intVal("unread_count", items.count { it.isNew })
                    val next = dataObj.str("next_cursor").ifBlank { null }
                    NotificationsPage(items, unread, next)
                } else {
                    // Fallback for legacy backend returning `data: [ ... ]`
                    val items = root.arr("data").map { parseNotification(it) }
                    NotificationsPage(items, items.count { it.isNew }, null)
                }
            }
    }

    suspend fun fetchUnreadNotificationCount(): Result<Int> = withContext(Dispatchers.IO) {
        executeAuthed("GET", "/api/notifications/unread-count", null).mapCatching { root ->
            val dataObj = root.obj("data")
            dataObj?.intVal("unread_count", 0) ?: 0
        }
    }

    private fun parseNotification(n: Map<String, Any?>): NotificationItem {
        val createdIso = n.str("created_at")
        val body = n.str("body").ifBlank { n.str("message") }
        val category = n.str("category").ifBlank { n.str("kind", "SYSTEM") }.ifBlank { "SYSTEM" }
        val type = n.str("type").ifBlank { category }
        val resolvedTargetId = n.str("target_id")
            .ifBlank { n.str("mail_id") }
            .ifBlank { n.str("message_id") }
            .ifBlank { n.str("thread_id") }
        return NotificationItem(
            id = n.str("_id").ifBlank { n.str("id") },
            title = n.str("title"),
            message = body,
            timeLabel = createdIso.take(16).replace('T', ' '),
            category = category,
            isNew = !n.bool("is_read"),
            type = type,
            priority = n.str("priority", "ROUTINE").ifBlank { "ROUTINE" },
            actorName = n.str("actor_name"),
            targetType = n.str("target_type"),
            targetId = resolvedTargetId,
            createdAtIso = createdIso,
            groupKey = n.str("group_key")
        )
    }

    suspend fun markNotificationRead(id: String): Result<Int?> = withContext(Dispatchers.IO) {
        executeAuthed("POST", "/api/notifications/$id/read", "{}").map { root ->
            root.obj("data")?.let { d -> if (d.containsKey("unread_count")) d.intVal("unread_count", 0) else null }
        }
    }

    suspend fun markAllNotificationsRead(category: String = "ALL"): Result<Int?> = withContext(Dispatchers.IO) {
        val cat = URLEncoder.encode(category.trim().uppercase().ifBlank { "ALL" }, "UTF-8")
        executeAuthed("POST", "/api/notifications/read-all?category=$cat", "{}").map { root ->
            root.obj("data")?.let { d -> if (d.containsKey("unread_count")) d.intVal("unread_count", 0) else null }
        }
    }

    suspend fun deleteNotification(id: String): Result<Int?> = withContext(Dispatchers.IO) {
        executeAuthed("DELETE", "/api/notifications/$id", null).map { root ->
            root.obj("data")?.let { d -> if (d.containsKey("unread_count")) d.intVal("unread_count", 0) else null }
        }
    }

    suspend fun clearAllNotifications(): Result<Unit> = withContext(Dispatchers.IO) {
        executeAuthed("DELETE", "/api/notifications", null).map { }
    }

    internal fun authedGet(path: String): Result<Map<String, Any?>> =
        executeAuthed("GET", path, null)

    internal fun authedPost(path: String, body: String): Result<Map<String, Any?>> =
        executeAuthed("POST", path, body)

    internal fun authedPut(path: String, body: String): Result<Map<String, Any?>> =
        executeAuthed("PUT", path, body)

    internal fun authedPatch(path: String, body: String): Result<Map<String, Any?>> =
        executeAuthed("PATCH", path, body)

    internal fun authedDelete(path: String): Result<Map<String, Any?>> =
        executeAuthed("DELETE", path, null)

    private fun parseClassroom(m: Map<String, Any?>): ClassroomItem {
        val rawAtt = m["attendance_percent"]
        val attPct = if (rawAtt is Number) rawAtt.toInt() else null
        return ClassroomItem(
            id = m.str("_id").ifBlank { m.str("id") },
            name = m.str("name"),
            code = m.str("code"),
            facultyName = m.str("faculty_name"),
            facultyEmail = m.str("faculty_email"),
            studentCount = m.intVal("student_count", 0),
            department = m.str("department").ifBlank { m.str("subject") },
            semester = m.str("semester"),
            assignmentCount = m.intVal("assignment_count", 0),
            attendancePercent = attPct
        )
    }

    private fun parseUserSession(u: Map<String, Any?>): UserSession {
        val role = when (u.str("role")) {
            "FACULTY" -> UserRole.FACULTY
            "HOD" -> UserRole.HOD
            "AI_ADMIN" -> UserRole.AI_ADMIN
            else -> UserRole.STUDENT
        }
        return UserSession(
            id = u.str("id"),
            name = u.str("name"),
            email = u.str("email"),
            role = role,
            xp = u.intVal("xp", 0),
            coins = u.intVal("coins", 0),
            level = u.intVal("level", 1),
            currentStreak = u.intVal("current_streak", 0),
            longestStreak = u.intVal("longest_streak", 0),
            departmentName = u.str("department_name", "Computer Science")
        )
    }

    private fun parseDailyStatus(d: Map<String, Any?>): DailyChallengeStatus {
        fun item(key: String, fallbackLabel: String, fallbackPoints: Int): DailyChallengeItem {
            val m = d.obj(key)
            return DailyChallengeItem(
                key = m?.str("key", key) ?: key,
                label = m?.str("title", fallbackLabel) ?: fallbackLabel,
                points = m?.intVal("coin_reward", fallbackPoints) ?: fallbackPoints,
                isDone = m?.bool("is_done") ?: false,
                score = m?.intVal("score", 0) ?: 0
            )
        }
        return DailyChallengeStatus(
            easy = item("easy", "Easy Challenge", 10),
            medium = item("medium", "Medium Challenge", 30),
            hard = item("hard", "Hard Challenge", 50),
            xpAwarded = d.intVal("bonus_xp_awarded", 0),
            allComplete = d.bool("all_complete")
        )
    }

    internal fun executeAuthed(
        method: String,
        path: String,
        body: String?
    ): Result<Map<String, Any?>> {
        val first = executeJson(method, path, body, auth = true)
        if (first.isSuccess) return first
        val errMsg = first.exceptionOrNull()?.message.orEmpty()
        if (errMsg.contains("HTTP 401") && refreshToken.isNotBlank()) {
            val refreshed = tryRefreshToken()
            if (refreshed) {
                return executeJson(method, path, body, auth = true)
            }
        }
        return first
    }

    private fun tryRefreshToken(): Boolean {
        val body = MiniJson.obj("refresh_token" to refreshToken)
        val res = executeJson("POST", "/api/auth/refresh", body, auth = false).getOrNull() ?: return false
        val data = res.obj("data") ?: return false
        val access = data.str("access_token")
        val refresh = data.str("refresh_token")
        if (access.isBlank()) return false
        saveTokens(AuthTokens(access, refresh.ifBlank { refreshToken }))
        return true
    }

    private fun executeJson(
        method: String,
        path: String,
        body: String?,
        auth: Boolean
    ): Result<Map<String, Any?>> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URI.create("${baseUrl.trimEnd('/')}$path").toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "EduSync-Android/1.0")
                if (auth && accessToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $accessToken")
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                    it.flush()
                }
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()

            val parsed = MiniJson.parseObject(raw)
            if (status !in 200..299 || parsed == null || parsed.bool("success", false).not()) {
                val apiMsg = parsed?.obj("error")?.str("message").orEmpty()
                val msg = apiMsg.ifBlank { "HTTP $status" }
                return Result.failure(IllegalStateException("HTTP $status: $msg"))
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
