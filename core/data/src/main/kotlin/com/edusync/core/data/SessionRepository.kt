package com.edusync.core.data

import com.edusync.core.data.remote.E2eeCrypto
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.model.StudentAcademicProfile
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
        if (current?.role == UserRole.STUDENT || current == null) {
            savedStudentName = name
            persist()
        }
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
    }

    suspend fun signInWithBackend(email: String, password: String): Result<UserSession> {
        val result = EduSyncApiClient.login(email, password)
        result.onSuccess { payload ->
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
                persist()
            }
            E2eeCrypto.publicKeyBase64()?.let { pub ->
                EduSyncApiClient.registerPublicKey(pub)
            }
        }
        return result.map { it.user }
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
                persist()
            }
        }.onFailure { err ->
            if (err.message?.contains("HTTP 401") == true) {
                EduSyncApiClient.clearTokens()
            }
        }
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        val cur = _session.value?.takeIf { it.role == UserRole.STUDENT }
        val acad = _academicProfile.value
        appendLine(
            PersistenceCodec.joinFields(
                "ST",
                cur?.name ?: savedStudentName ?: "Aarav Kumar",
                cur?.xp ?: savedStudentXp ?: 1450,
                cur?.coins ?: savedStudentCoins ?: 320,
                cur?.currentStreak ?: savedCurrentStreak ?: 7,
                cur?.longestStreak ?: savedLongestStreak ?: 14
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
