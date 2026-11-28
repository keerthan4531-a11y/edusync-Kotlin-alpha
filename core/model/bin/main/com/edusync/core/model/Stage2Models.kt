package com.edusync.core.model

data class CodingChallenge(
    val id: String,
    val title: String,
    val description: String,
    val difficulty: String, // "Easy", "Medium", "Hard"
    val languages: List<String>,
    val rewardXp: Int,
    val rewardCoins: Int,
    val initialCode: Map<String, String>,
    val testCases: List<Pair<String, String>>
)

data class QuestMission(
    val id: String,
    val title: String,
    val story: String,
    val task: String,
    val initialCode: String,
    val language: String,
    val rewardXp: Int,
    val rewardCoins: Int
)

data class QuestWorld(
    val level: Int,
    val id: String,
    val name: String,
    val description: String,
    val unlocked: Boolean,
    val missions: List<QuestMission>
)

data class BugChallenge(
    val id: String,
    val title: String,
    val description: String,
    val difficulty: String,
    val buggyCode: String,
    val bugLine: Int,
    val bugExplanation: String,
    val hint: String,
    val expectedOutput: String
)

data class CodePuzzleItem(
    val id: String,
    val doorTitle: String,
    val story: String,
    val clues: List<String>,
    val initialCode: String,
    val expectedKey: String
)

data class OutputPredictQuestion(
    val id: String,
    val codeSnippet: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class CourseModuleTopic(
    val id: String,
    val title: String,
    val topics: List<String>,
    val credits: Int,
    val completed: Boolean = false
)

data class LanguageCourse(
    val id: String,
    val title: String,
    val description: String,
    val difficulty: String,
    val duration: String,
    val totalCredits: Int,
    val modules: List<CourseModuleTopic>
)

data class DevPathLesson(
    val id: String,
    val title: String,
    val theory: String,
    val initialCode: String,
    val language: String,
    val hint: String,
    val isBoss: Boolean = false
)

data class DevPathCourse(
    val key: String,
    val title: String,
    val description: String,
    val lessons: List<DevPathLesson>
)

data class CodingShopItem(
    val id: String,
    val name: String,
    val description: String,
    val cost: Int,
    val icon: String,
    val owned: Boolean = false
)
