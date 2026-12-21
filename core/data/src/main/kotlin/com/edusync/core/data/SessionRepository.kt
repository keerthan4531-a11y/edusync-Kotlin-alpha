package com.edusync.core.data

import com.edusync.core.data.remote.E2eeCrypto
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.MiniJson
import com.edusync.core.model.StudentAcademicProfile
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Base64

object SessionRepository {
    private val _session = MutableStateFlow<UserSession?>(null)
    val session: StateFlow<UserSession?> = _session.asStateFlow()

    private val _academicProfile = MutableStateFlow(StudentAcademicProfile())
    val academicProfile: StateFlow<StudentAcademicProfile> = _academicProfile.asStateFlow()

    private var saveStore: ((String) -> Unit)? = null
    private var savedStudentName: String? = null
    private var savedStudentXp: Int? = null
    private var savedStudentCoins: Int? = null
    private var savedCurrentStreak: Int? = null
    private var savedLongestStreak: Int? = null

    private val LOGIN_EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidLoginEmail(raw: String): Boolean {
        val clean = raw.trim()
        return clean.isNotEmpty() && LOGIN_EMAIL_REGEX.matches(clean)
    }

    fun levelForXp(xp: Int): Int = (xp.coerceAtLeast(0) / 500) + 1

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
        if (restoreCachedSessionFromTokenIfNeeded()) {
            // Persist the migrated full US record so subsequent cold starts restore directly.
            persist()
        }
    }

    private data class TokenClaims(
        val userId: String,
        val email: String,
        val role: UserRole
    )

    /**
     * Decodes the locally stored JWT payload (never trusting it for authorization) purely to
     * recover a cached session for instant, offline-safe cold-start routing. The backend still
     * validates every request and [restoreRemoteSessionIfPresent] refreshes the profile in
     * background as soon as the network is available.
     */
    private fun parseAccessTokenClaims(): TokenClaims? {
        val token = EduSyncApiClient.currentAccessToken()
        if (token.isBlank()) return null
        return runCatching {
            val part = token.split('.').getOrNull(1) ?: return null
            val padded = part + "=".repeat((4 - (part.length % 4)) % 4)
            val json = String(Base64.getUrlDecoder().decode(padded), Charsets.UTF_8)
            val map = MiniJson.parseObject(json) ?: return null
            val role = when ((map["role"] as? String)?.uppercase()) {
                "FACULTY" -> UserRole.FACULTY
                "HOD" -> UserRole.HOD
                "AI_ADMIN", "ADMIN" -> UserRole.AI_ADMIN
                else -> UserRole.STUDENT
            }
            TokenClaims(
                userId = (map["sub"] as? String).orEmpty(),
                email = (map["email"] as? String).orEmpty(),
                role = role
            )
        }.getOrNull()
    }

    /**
     * One-time migration helper for installs that already had a valid auth token from an older
     * build (which only persisted the student ST/AP snapshot without a full US session record).
     * Rebuilds the session synchronously so reopening the app never flashes the login page.
     */
    private fun restoreCachedSessionFromTokenIfNeeded(): Boolean {
        if (_session.value != null) return false
        if (!EduSyncApiClient.hasToken()) return false
        val claims = parseAccessTokenClaims() ?: return false
        val role = claims.role
        val fallbackName = claims.email
            .substringBefore('@')
            .replaceFirstChar { it.uppercase() }
            .ifBlank { role.displayName }
        val restoredStudentName = savedStudentName?.takeIf { it.isNotBlank() }
        val xp = if (role == UserRole.STUDENT) savedStudentXp ?: 0 else 0
        _session.value = UserSession(
            id = claims.userId,
            name = if (role == UserRole.STUDENT) restoredStudentName ?: fallbackName else fallbackName,
            email = claims.email,
            role = role,
            xp = xp,
            coins = if (role == UserRole.STUDENT) savedStudentCoins ?: 0 else 0,
            level = if (role == UserRole.STUDENT) levelForXp(xp) else 1,
            currentStreak = if (role == UserRole.STUDENT) savedCurrentStreak ?: 0 else 0,
            longestStreak = if (role == UserRole.STUDENT) savedLongestStreak ?: 0 else 0
        )
        return true
    }

    fun signInAs(role: UserRole, email: String = "${role.name.lowercase()}@edusync.edu") {
        _session.value = when (role) {
            UserRole.STUDENT -> {
                val xp = savedStudentXp ?: 1450
                UserSession(
                    id = "stu-1",
                    name = savedStudentName ?: "Aarav Kumar",
                    email = email,
                    role = UserRole.STUDENT,
                    xp = xp,
                    coins = savedStudentCoins ?: 320,
                    level = levelForXp(xp),
                    currentStreak = savedCurrentStreak ?: 7,
                    longestStreak = savedLongestStreak ?: 14
                )
            }
            UserRole.FACULTY -> UserSession(
                id = "fac-1",
                name = "Dr. Priya Nair",
                email = email,
                role = UserRole.FACULTY
            )
            UserRole.HOD -> UserSession(
                id = "hod-1",
                name = "Prof. Karthik Raj",
                email = email,
                role = UserRole.HOD
            )
            UserRole.AI_ADMIN -> UserSession(
                id = "adm-1",
                name = "INIXA Admin",
                email = email,
                role = UserRole.AI_ADMIN
            )
        }
    }

    fun awardXpAndCoins(xpDelta: Int, coinsDelta: Int) {
        val current = _session.value ?: return
        val newXp = (current.xp + xpDelta).coerceAtLeast(0)
        val newCoins = (current.coins + coinsDelta).coerceAtLeast(0)
        val newLevel = levelForXp(newXp)
        _session.value = current.copy(
            xp = newXp,
            coins = newCoins,
            level = newLevel
        )
        if (current.role == UserRole.STUDENT) {
            savedStudentXp = newXp
            savedStudentCoins = newCoins
            persist()
        }
    }

    fun spendCoins(cost: Int): Boolean {
        val current = _session.value ?: return false
        if (current.coins < cost) return false
        val newCoins = current.coins - cost
        _session.value = current.copy(coins = newCoins)
        if (current.role == UserRole.STUDENT) {
            savedStudentCoins = newCoins
            persist()
        }
        return true
    }

    fun updateProfile(
        name: String,
        phone: String,
        bio: String,
        github: String,
        linkedin: String,
        skills: String
    ) {
        val current = _session.value
        _session.value = current?.copy(name = name)
        _academicProfile.value = _academicProfile.value.copy(
            phone = phone,
            bio = bio,
            github = github,
            linkedin = linkedin,
            skills = skills
        )
        if (current == null || current.role == UserRole.STUDENT) {
            savedStudentName = name
        }
        persist()
    }

    fun signOut() {
        val wasAuthed = EduSyncApiClient.hasToken()
        EduSyncWsClient.stop()
        if (wasAuthed) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                EduSyncApiClient.logout()
            }
        } else {
            EduSyncApiClient.clearTokens()
        }
        if (wasAuthed) {
            savedStudentName = null
            savedStudentXp = null
            savedStudentCoins = null
            savedCurrentStreak = null
            savedLongestStreak = null
            StudentRepository.clearMockDataForLiveSession()
            ClassroomRepository.clearMockDataForLiveSession()
            MailAndNotifRepository.clearMockDataForLiveSession()
            Stage3Repository.clearMockDataForLiveSession()
            Stage4Repository.clearMockDataForLiveSession()
            FacultyRepository.clearMockDataForLiveSession()
            HodRepository.clearMockDataForLiveSession()
        }
        _session.value = null
        if (wasAuthed) {
            // Remove the cached US record so an intentional logout stays logged out.
            persist()
        }
    }

    suspend fun signInWithBackend(
        email: String,
        password: String,
        expectedRole: UserRole? = null
    ): Result<UserSession> {
        val result = EduSyncApiClient.login(email, password)
        val payload = result.getOrElse { return Result.failure(it) }
        if (expectedRole != null && payload.user.role != expectedRole) {
            EduSyncApiClient.clearTokens()
            return Result.failure(
                IllegalStateException(
                    "This is a ${payload.user.role.displayName} account. Please use ${payload.user.role.displayName} Sign In."
                )
            )
        }
        StudentRepository.clearMockDataForLiveSession()
        ClassroomRepository.clearMockDataForLiveSession()
        MailAndNotifRepository.clearMockDataForLiveSession()
        Stage3Repository.clearMockDataForLiveSession()
        Stage4Repository.clearMockDataForLiveSession()
        FacultyRepository.clearMockDataForLiveSession()
        HodRepository.clearMockDataForLiveSession()
        _session.value = payload.user
        if (payload.user.role == UserRole.STUDENT) {
            savedStudentName = payload.user.name
            savedStudentXp = payload.user.xp
            savedStudentCoins = payload.user.coins
            savedCurrentStreak = payload.user.currentStreak
            savedLongestStreak = payload.user.longestStreak
        }
        persist()
        E2eeCrypto.publicKeyBase64()?.let { pub ->
            EduSyncApiClient.registerPublicKey(pub)
        }
        return Result.success(payload.user)
    }

    suspend fun restoreRemoteSessionIfPresent() {
        if (!EduSyncApiClient.hasToken()) return
        EduSyncApiClient.fetchMe().onSuccess { user ->
            _session.value = user
            if (user.role == UserRole.STUDENT) {
                savedStudentName = user.name
                savedStudentXp = user.xp
                savedStudentCoins = user.coins
                savedCurrentStreak = user.currentStreak
                savedLongestStreak = user.longestStreak
            }
            persist()
        }.onFailure { err ->
            if (err.message?.contains("HTTP 401") == true) {
                EduSyncApiClient.clearTokens()
                _session.value = null
                persist()
            }
        }
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        val student = _session.value?.takeIf { it.role == UserRole.STUDENT }
        val active = _session.value
        if (active != null) {
            appendLine(
                PersistenceCodec.joinFields(
                    "US",
                    active.id,
                    active.name,
                    active.email,
                    active.role.name,
                    active.xp,
                    active.coins,
                    active.level,
                    active.currentStreak,
                    active.longestStreak,
                    active.departmentName
                )
            )
        }
        val acad = _academicProfile.value
        appendLine(
            PersistenceCodec.joinFields(
                "ST",
                student?.name ?: savedStudentName ?: "Aarav Kumar",
                student?.xp ?: savedStudentXp ?: 1450,
                student?.coins ?: savedStudentCoins ?: 320,
                student?.currentStreak ?: savedCurrentStreak ?: 7,
                student?.longestStreak ?: savedLongestStreak ?: 14
            )
        )
        appendLine(
            PersistenceCodec.joinFields(
                "AP",
                acad.studentId, acad.batch, acad.semester,
                acad.phone, acad.bio, acad.github, acad.linkedin, acad.skills
            )
        )
    }

    internal fun restoreState(raw: String) {
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "US" -> if (p.size >= 11 && EduSyncApiClient.hasToken()) {
                        val role = runCatching { UserRole.valueOf(p[4]) }
                            .getOrDefault(UserRole.STUDENT)
                        _session.value = UserSession(
                            id = p[1],
                            name = p[2],
                            email = p[3],
                            role = role,
                            xp = p[5].toIntOrNull() ?: 0,
                            coins = p[6].toIntOrNull() ?: 0,
                            level = p[7].toIntOrNull() ?: 1,
                            currentStreak = p[8].toIntOrNull() ?: 0,
                            longestStreak = p[9].toIntOrNull() ?: 0,
                            departmentName = p[10].ifBlank { "Computer Science" }
                        )
                    }
                    "ST" -> if (p.size >= 6) {
                        savedStudentName = p[1]
                        savedStudentXp = p[2].toInt()
                        savedStudentCoins = p[3].toInt()
                        savedCurrentStreak = p[4].toInt()
                        savedLongestStreak = p[5].toInt()
                    }
                    "AP" -> if (p.size >= 9) {
                        _academicProfile.value = StudentAcademicProfile(
                            studentId = p[1],
                            batch = p[2],
                            semester = p[3].toInt(),
                            phone = p[4],
                            bio = p[5],
                            github = p[6],
                            linkedin = p[7],
                            skills = p[8]
                        )
                    }
                }
            }
        }
        val active = _session.value
        if (active != null && active.role == UserRole.STUDENT) {
            val xp = savedStudentXp ?: active.xp
            _session.value = active.copy(
                name = savedStudentName ?: active.name,
                xp = xp,
                coins = savedStudentCoins ?: active.coins,
                level = levelForXp(xp),
                currentStreak = savedCurrentStreak ?: active.currentStreak,
                longestStreak = savedLongestStreak ?: active.longestStreak
            )
        }
    }
}
