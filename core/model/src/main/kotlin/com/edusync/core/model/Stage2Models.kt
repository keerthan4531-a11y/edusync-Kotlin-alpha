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

enum class CodeQuestRunStatus {
    IDLE,
    RUNNING,
    PASSED,
    FAILED,
    ERROR
}

data class CodeQuestMission(
    val missionId: String,
    val levelNumber: Int,
    val worldName: String,
    val title: String,
    val story: String,
    val task: String,
    val starterCode: String,
    val expectedOutput: String,
    val hints: List<String>,
    val xpReward: Int,
    val coinReward: Int,
    val requiredChecks: List<String>,
    val unlocked: Boolean = false,
    val completed: Boolean = false,
    val bestCode: String? = null,
    val lastDraft: String? = null
)

data class CodeQuestCatalog(
    val unlockedLevel: Int = 1,
    val missions: List<CodeQuestMission> = emptyList()
) {
    val completedCount: Int get() = missions.count { it.completed }
    val totalCount: Int get() = missions.size
}

data class CodeQuestRunResult(
    val status: CodeQuestRunStatus,
    val stdout: String,
    val stderr: String,
    val expectedOutput: String,
    val errorType: String? = null,
    val lineNumber: Int? = null,
    val feedback: String,
    val xpAwarded: Int = 0,
    val alreadyCompleted: Boolean = false,
    val nextMissionId: String? = null,
    val unlockedLevel: Int = 1
)

enum class CodeBattlePhase {
    HUB,
    SEARCHING,
    MATCHED,
    ACTIVE,
    RESULT
}

enum class CodeBattleOutcome {
    VICTORY,
    DEFEAT,
    DRAW,
    TIME_UP,
    FORFEIT
}

data class CodeBattleDifficultyConfig(
    val key: String,          // "Easy" | "Medium" | "Hard"
    val label: String,        // "Easy" | "Normal" | "Hard"
    val durationSeconds: Int,
    val xpWin: Int,
    val xpDraw: Int,
    val xpParticipation: Int,
    val coinWin: Int
)

data class CodeBattleExample(
    val input: String,
    val output: String,
    val explanation: String? = null
)

data class CodeBattleTestCase(
    val inputJson: String,
    val expectedJson: String
)

data class CodeBattleProblem(
    val problemId: String,
    val title: String,
    val difficulty: String,
    val description: String,
    val examples: List<CodeBattleExample>,
    val constraints: List<String>,
    val functionName: String,
    val helperDefinitions: String,
    val starterCode: String,
    val inputMode: String, // "linked_list" | "string"
    val sampleTests: List<CodeBattleTestCase>,
    val hiddenTests: List<CodeBattleTestCase> = emptyList(),
    val sampleCount: Int = sampleTests.size,
    val hiddenCount: Int = hiddenTests.size
)

data class CodeBattleStats(
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0
) {
    val played: Int get() = wins + losses + draws
}

data class CodeBattleConfig(
    val language: String = "Python",
    val difficulties: List<CodeBattleDifficultyConfig> = emptyList(),
    val stats: CodeBattleStats = CodeBattleStats()
)

data class CodeBattleMatch(
    val matchId: String,
    val opponentName: String,
    val isBot: Boolean,
    val difficulty: String,
    val durationSeconds: Int,
    val xpWin: Int,
    val xpDraw: Int,
    val startedAtMs: Long,
    val expiresAtMs: Long,
    val serverOffsetMs: Long = 0L,
    val botSolveTimeSecs: Int,
    val botTestsPassed: Int,
    val problem: CodeBattleProblem
)

data class CodeBattleTestResult(
    val index: Int,
    val isHidden: Boolean,
    val passed: Boolean,
    val input: String,
    val expected: String,
    val actual: String
)

data class CodeBattleEvalResult(
    val matchId: String,
    val isFinal: Boolean,
    val outcome: CodeBattleOutcome? = null,
    val statusLabel: String,
    val passedCount: Int,
    val totalCount: Int,
    val solveTimeSecs: Int? = null,
    val botTestsPassed: Int = 0,
    val botSolveTimeSecs: Int = 0,
    val errorType: String? = null,
    val lineNumber: Int? = null,
    val feedback: String,
    val xpAwarded: Int = 0,
    val tests: List<CodeBattleTestResult> = emptyList()
)

enum class BugHunterVerifyStatus {
    IDLE,
    VERIFYING,
    PASSED,
    FAILED,
    ERROR
}

data class BugHunterTestCase(
    val inputJson: String,
    val expectedJson: String,
    val label: String,
    val isHidden: Boolean = false
)

data class BugHunterTicket(
    val bugId: String,
    val title: String,
    val difficulty: String, // "Easy" | "Medium" | "Hard"
    val description: String,
    val buggyCode: String,
    val functionName: String,
    val sampleInput: String,
    val expectedOutput: String,
    val bugLine: Int,
    val hints: List<String>,
    val xpReward: Int,
    val coinReward: Int,
    val isSolved: Boolean = false,
    val testCases: List<BugHunterTestCase> = emptyList()
)

data class BugHunterTestResult(
    val index: Int,
    val label: String,
    val isHidden: Boolean,
    val passed: Boolean,
    val input: String,
    val expected: String,
    val actual: String
)

data class BugHunterVerifyResult(
    val status: BugHunterVerifyStatus,
    val passedCount: Int,
    val totalCount: Int,
    val xpAwarded: Int = 0,
    val alreadySolved: Boolean = false,
    val errorType: String? = null,
    val lineNumber: Int? = null,
    val feedback: String,
    val tests: List<BugHunterTestResult> = emptyList()
)

enum class BossBattleStatus {
    IDLE,
    RUNNING_SAMPLE,
    ATTACKING,
    VICTORY,
    PARTIAL_DAMAGE,
    FAILED,
    SAMPLE_PASSED,
    SAMPLE_FAILED,
    ERROR
}

data class BossTestCase(
    val inputJson: String,
    val expectedJson: String,
    val label: String,
    val isHidden: Boolean = true
)

data class BossBattleRaid(
    val bossId: String,
    val tag: String,           // "ACTIVE RAID" | "WEEKLY BOSS" | "RAID BOSS"
    val title: String,
    val challengeTitle: String,
    val difficulty: String,    // "Easy" | "Medium" | "Hard"
    val description: String,
    val edgeCaseNotes: String,
    val sampleInput: String,
    val sampleExpected: String,
    val starterCode: String,
    val functionName: String,
    val hints: List<String>,
    val maxHp: Int = 100,
    val currentHp: Int = 100,
    val damagePerTest: Int = 20,
    val totalTests: Int = 5,
    val passedCount: Int = 0,
    val bestPassedCount: Int = 0,
    val xpReward: Int = 250,
    val coinReward: Int = 100,
    val isDefeated: Boolean = false,
    val unlocked: Boolean = true,
    val lastDraft: String? = null,
    val bestCode: String? = null,
    val testCases: List<BossTestCase> = emptyList()
)

data class BossStrikeResult(
    val index: Int,
    val label: String,
    val isHidden: Boolean,
    val passed: Boolean,
    val damageDealt: Int,
    val input: String,
    val expected: String,
    val actual: String
)

data class BossBattleResult(
    val status: BossBattleStatus,
    val previousHp: Int,
    val newHp: Int,
    val maxHp: Int = 100,
    val damageDealt: Int = 0,
    val passedCount: Int = 0,
    val totalCount: Int = 5,
    val isDefeated: Boolean = false,
    val alreadyDefeated: Boolean = false,
    val xpAwarded: Int = 0,
    val errorType: String? = null,
    val lineNumber: Int? = null,
    val feedback: String,
    val nextBossId: String? = null,
    val tests: List<BossStrikeResult> = emptyList()
)

enum class ArenaRunStatus {
    IDLE,
    RUNNING_SAMPLE,
    SUBMITTING,
    PASSED,
    SAMPLE_PASSED,
    FAILED,
    ERROR
}

data class ArenaExample(
    val input: String,
    val output: String,
    val explanation: String? = null
)

data class ArenaTestCase(
    val argsJson: String,
    val expectedJson: String,
    val label: String,
    val isHidden: Boolean = false
)

data class ArenaProblem(
    val problemId: String,
    val title: String,
    val difficulty: String, // "Easy" | "Medium" | "Hard"
    val xpReward: Int,
    val coinReward: Int,
    val description: String,
    val constraints: List<String>,
    val examples: List<ArenaExample>,
    val supportedLanguages: List<String>,
    val starterCodeByLang: Map<String, String>,
    val functionName: String,
    val hints: List<String>,
    val sampleCount: Int,
    val hiddenCount: Int,
    val isSolved: Boolean = false,
    val testCases: List<ArenaTestCase> = emptyList()
)

data class ArenaTestResult(
    val index: Int,
    val label: String,
    val isHidden: Boolean,
    val passed: Boolean,
    val input: String,
    val expected: String,
    val actual: String
)

data class ArenaJudgeResult(
    val status: ArenaRunStatus,
    val passedCount: Int,
    val totalCount: Int,
    val xpAwarded: Int = 0,
    val alreadySolved: Boolean = false,
    val errorType: String? = null,
    val lineNumber: Int? = null,
    val feedback: String,
    val nextProblemId: String? = null,
    val tests: List<ArenaTestResult> = emptyList()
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
