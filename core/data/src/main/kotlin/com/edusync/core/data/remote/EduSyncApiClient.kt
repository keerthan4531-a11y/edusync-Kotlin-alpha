package com.edusync.core.data.remote

import com.edusync.core.model.BadgeItem
import com.edusync.core.model.DailyChallengeItem
import com.edusync.core.model.DailyChallengeStatus
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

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

    private fun executeAuthed(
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
            val url = URL("${baseUrl.trimEnd('/')}$path")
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
