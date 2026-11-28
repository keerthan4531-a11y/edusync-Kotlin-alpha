package com.edusync.core.data

import com.edusync.core.model.StudentAcademicProfile
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SessionRepository {
    private val _session = MutableStateFlow<UserSession?>(null)
    val session: StateFlow<UserSession?> = _session.asStateFlow()

    private val _academicProfile = MutableStateFlow(StudentAcademicProfile())
    val academicProfile: StateFlow<StudentAcademicProfile> = _academicProfile.asStateFlow()

    fun signInAs(role: UserRole, email: String = "${role.name.lowercase()}@edusync.edu") {
        _session.value = when (role) {
            UserRole.STUDENT -> UserSession(
                id = "stu-1",
                name = "Aarav Kumar",
                email = email,
                role = UserRole.STUDENT,
                xp = 1450,
                coins = 320,
                level = 4,
                currentStreak = 7,
                longestStreak = 14
            )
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
        val newXp = current.xp + xpDelta
        val newLevel = (newXp / 400) + 1
        _session.value = current.copy(
            xp = newXp,
            coins = current.coins + coinsDelta,
            level = newLevel
        )
    }

    fun spendCoins(cost: Int): Boolean {
        val current = _session.value ?: return false
        if (current.coins < cost) return false
        _session.value = current.copy(coins = current.coins - cost)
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
        _session.value = _session.value?.copy(name = name)
        _academicProfile.value = _academicProfile.value.copy(
            phone = phone,
            bio = bio,
            github = github,
            linkedin = linkedin,
            skills = skills
        )
    }

    fun signOut() {
        _session.value = null
    }
}
