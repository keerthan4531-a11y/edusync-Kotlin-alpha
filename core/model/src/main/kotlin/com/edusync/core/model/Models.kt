package com.edusync.core.model

enum class UserRole(val displayName: String) {
    STUDENT("Student"),
    FACULTY("Faculty"),
    HOD("HOD"),
    AI_ADMIN("AI Admin")
}

data class UserSession(
    val id: String,
    val name: String,
    val email: String,
    val role: UserRole,
    val xp: Int = 0,
    val coins: Int = 0,
    val level: Int = 1,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val departmentName: String = "Computer Science"
)

enum class LearningStage(
    val number: Int,
    val title: String,
    val subtitle: String,
    val unlockXp: Int
) {
    STAGE_1(1, "Communication & Soft Skills", "Reading, Listening, Writing, Speaking & AI Tutor", 0),
    STAGE_2(2, "Coding Fundamentals", "C, C++, Python & Coding Arena", 1000),
    STAGE_3(3, "Real-World Projects", "Team Workspace, File Editor & Problem Statements", 3000),
    STAGE_4(4, "Career Preparation", "Aptitude, Mock Interviews, Resume & Jobs", 6000);

    companion object {
        /** Development & testing toggle: unlocks all stages without altering real user XP. */
        const val DEV_UNLOCK_ALL_STAGES: Boolean = true

        fun isUnlocked(stage: LearningStage, userXp: Int): Boolean =
            DEV_UNLOCK_ALL_STAGES || userXp >= stage.unlockXp
    }
}

enum class AiFeature(val key: String, val label: String) {
    CHAT("chat", "AI Tutor Chat"),
    CODE_REVIEW("code-review", "AI Code Review"),
    WRITING_GRADE("writing-grade", "Writing Evaluation"),
    SPEAKING_GRADE("speaking-grade", "Speaking Evaluation"),
    MOCK_INTERVIEW("mock-interview", "Mock Interviewer"),
    RESUME_SCORER("resume-scorer", "Resume Scorer"),
    IDEA_GEN("idea-gen", "Project Idea Generator"),
    FACULTY_COMMAND("faculty-command", "Faculty AI Assistant"),
    HOD_COMMAND("hod-command", "HOD AI Assistant"),
    ADMIN_COMMAND("admin-command", "AI Admin Control")
}

data class AiRequest(
    val stage: String,
    val feature: AiFeature,
    val role: UserRole,
    val prompt: String,
    val systemContext: String? = null
)

data class AiResponse(
    val isConfigured: Boolean,
    val message: String,
    val modelLabel: String,
    val latencyMs: Long = 0L
)
