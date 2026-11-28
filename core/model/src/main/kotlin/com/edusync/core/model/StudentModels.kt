package com.edusync.core.model

data class PromoSlide(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val accentHex: Long
)

data class DailyChallengeItem(
    val key: String, // "easy", "medium", "hard"
    val label: String,
    val points: Int,
    val isDone: Boolean,
    val score: Int = 0
)

data class DailyChallengeStatus(
    val easy: DailyChallengeItem,
    val medium: DailyChallengeItem,
    val hard: DailyChallengeItem,
    val xpAwarded: Int,
    val allComplete: Boolean
) {
    val doneCount: Int
        get() = listOf(easy.isDone, medium.isDone, hard.isDone).count { it }
}

data class BadgeItem(
    val id: String,
    val name: String,
    val description: String,
    val earned: Boolean,
    val earnedAt: String? = null
)

data class LeaderboardEntry(
    val id: String,
    val rank: Int,
    val name: String,
    val department: String,
    val level: Int,
    val xp: Int
)

data class LearningTask(
    val id: Int,
    val title: String,
    val description: String,
    val category: String,
    val difficulty: String,
    val xpReward: Int,
    val coinsReward: Int,
    val timeEstimateMin: Int,
    val completed: Boolean
)
