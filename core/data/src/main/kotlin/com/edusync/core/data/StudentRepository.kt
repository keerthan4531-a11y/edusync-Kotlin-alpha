package com.edusync.core.data

import com.edusync.core.model.BadgeItem
import com.edusync.core.model.DailyChallengeItem
import com.edusync.core.model.DailyChallengeStatus
import com.edusync.core.model.LeaderboardEntry
import com.edusync.core.model.LearningTask
import com.edusync.core.model.PromoSlide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object StudentRepository {

    val promoSlides: List<PromoSlide> = listOf(
        PromoSlide(
            id = "p1",
            title = "Stage 2 Coding Arena Unlocked",
            subtitle = "Solve daily DS & Algo problems to climb the college leaderboard.",
            badge = "NEW",
            accentHex = 0xFF3B82F6
        ),
        PromoSlide(
            id = "p2",
            title = "7-Day Streak Bonus Active",
            subtitle = "Complete all 3 Daily Challenges today for up to +100 XP.",
            badge = "STREAK",
            accentHex = 0xFFFF453A
        ),
        PromoSlide(
            id = "p3",
            title = "Stage 3 Team Projects",
            subtitle = "Collaborate with teammates in real-time project workspaces.",
            badge = "TEAM",
            accentHex = 0xFF10B981
        )
    )

    private val _dailyChallenges = MutableStateFlow(
        DailyChallengeStatus(
            easy = DailyChallengeItem("easy", "Easy Challenge", 10, isDone = true, score = 100),
            medium = DailyChallengeItem("medium", "Medium Challenge", 30, isDone = false),
            hard = DailyChallengeItem("hard", "Hard Challenge", 50, isDone = false),
            xpAwarded = 0,
            allComplete = false
        )
    )
    val dailyChallenges: StateFlow<DailyChallengeStatus> = _dailyChallenges.asStateFlow()

    private val _badges = MutableStateFlow(
        listOf(
            BadgeItem("b1", "First Steps", "Completed Stage 1 intro challenge", true, "2026-11-20"),
            BadgeItem("b2", "7-Day Streak", "Maintained a 7-day learning streak", true, "2026-11-26"),
            BadgeItem("b3", "Speed Demon", "Solved 3 challenges under 5 mins", true, "2026-11-27"),
            BadgeItem("b4", "Code Architect", "Unlocked Stage 3 Real-World Projects", false),
            BadgeItem("b5", "Interview Ready", "Scored 85%+ in Mock Interview", false)
        )
    )
    val badges: StateFlow<List<BadgeItem>> = _badges.asStateFlow()

    private val _leaderboard = MutableStateFlow(
        listOf(
            LeaderboardEntry("u1", 1, "Divya Sharma", "CSE", 7, 2840),
            LeaderboardEntry("u2", 2, "Rohan Verma", "IT", 6, 2390),
            LeaderboardEntry("u3", 3, "Sneha Iyer", "AI & DS", 5, 1920),
            LeaderboardEntry("stu-1", 4, "Aarav Kumar", "CSE", 4, 1450),
            LeaderboardEntry("u5", 5, "Vikram Patel", "ECE", 4, 1310),
            LeaderboardEntry("u6", 6, "Meera Nair", "CSE", 3, 1080)
        )
    )
    val leaderboard: StateFlow<List<LeaderboardEntry>> = _leaderboard.asStateFlow()

    private val _learningTasks = MutableStateFlow(
        listOf(
            LearningTask(1, "Voice Challenge: Self Introduction", "Record a 30-second self introduction in English.", "voice", "easy", 50, 25, 15, true),
            LearningTask(2, "Vocabulary Builder: Daily Words", "Learn 5 new English words with usage examples.", "vocabulary", "easy", 30, 15, 10, false),
            LearningTask(3, "Group Discussion Practice", "Participate in a 5-minute discussion on tech trends.", "communication", "medium", 75, 35, 20, false),
            LearningTask(4, "Coding Challenge: Two Sum", "Solve Two Sum in Python or C++ with O(n) time.", "coding", "easy", 100, 50, 20, false),
            LearningTask(5, "Data Structures: Arrays & Pointers", "Master array memory layout and traversal.", "coding", "medium", 80, 40, 25, false)
        )
    )
    val learningTasks: StateFlow<List<LearningTask>> = _learningTasks.asStateFlow()

    fun completeDailyChallenge(key: String): Boolean {
        val current = _dailyChallenges.value
        val updated = when (key) {
            "easy" -> if (!current.easy.isDone) current.copy(easy = current.easy.copy(isDone = true, score = 100)) else current
            "medium" -> if (!current.medium.isDone) current.copy(medium = current.medium.copy(isDone = true, score = 90)) else current
            "hard" -> if (!current.hard.isDone) current.copy(hard = current.hard.copy(isDone = true, score = 85)) else current
            else -> current
        }
        if (updated == current) return false

        val points = when (key) {
            "easy" -> 10
            "medium" -> 30
            "hard" -> 50
            else -> 0
        }
        val allDone = updated.easy.isDone && updated.medium.isDone && updated.hard.isDone
        val bonusXp = if (allDone && !current.allComplete) 75 else 25
        _dailyChallenges.value = updated.copy(
            allComplete = allDone,
            xpAwarded = if (allDone) 75 else updated.xpAwarded
        )
        SessionRepository.awardXpAndCoins(bonusXp, points)
        return true
    }

    fun toggleTaskCompleted(taskId: Int) {
        _learningTasks.value = _learningTasks.value.map { task ->
            if (task.id == taskId) {
                val nowDone = !task.completed
                if (nowDone) {
                    SessionRepository.awardXpAndCoins(task.xpReward, task.coinsReward)
                }
                task.copy(completed = nowDone)
            } else task
        }
    }
}
