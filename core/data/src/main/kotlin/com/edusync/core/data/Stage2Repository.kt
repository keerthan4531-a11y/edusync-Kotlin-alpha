package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.RemoteCodeRunHistoryItem
import com.edusync.core.data.remote.RemoteStage2CodeRunResult
import com.edusync.core.data.remote.RemoteCodingChallenge
import com.edusync.core.data.remote.ShopAndCertRemoteApi
import com.edusync.core.data.remote.Stage2RemoteApi
import com.edusync.core.model.ArenaExample
import com.edusync.core.model.ArenaJudgeResult
import com.edusync.core.model.ArenaProblem
import com.edusync.core.model.ArenaRunStatus
import com.edusync.core.model.ArenaTestCase
import com.edusync.core.model.ArenaTestResult
import com.edusync.core.model.BossBattleRaid
import com.edusync.core.model.BossBattleResult
import com.edusync.core.model.BossBattleStatus
import com.edusync.core.model.BossStrikeResult
import com.edusync.core.model.BossTestCase
import com.edusync.core.model.CoachDrill
import com.edusync.core.model.CoachExample
import com.edusync.core.model.CoachHintResult
import com.edusync.core.model.CoachRunResult
import com.edusync.core.model.CoachRunStatus
import com.edusync.core.model.CoachTestCase
import com.edusync.core.model.CoachTestResult
import com.edusync.core.model.BugChallenge
import com.edusync.core.model.BugHunterTestCase
import com.edusync.core.model.BugHunterTestResult
import com.edusync.core.model.BugHunterTicket
import com.edusync.core.model.BugHunterVerifyResult
import com.edusync.core.model.BugHunterVerifyStatus
import com.edusync.core.model.CodeBattleConfig
import com.edusync.core.model.CodeBattleDifficultyConfig
import com.edusync.core.model.CodeBattleEvalResult
import com.edusync.core.model.CodeBattleExample
import com.edusync.core.model.CodeBattleMatch
import com.edusync.core.model.CodeBattleOutcome
import com.edusync.core.model.CodeBattleProblem
import com.edusync.core.model.CodeBattleStats
import com.edusync.core.model.CodeBattleTestCase
import com.edusync.core.model.CodeBattleTestResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.edusync.core.model.CodePuzzleItem
import com.edusync.core.model.CodeQuestCatalog
import com.edusync.core.model.CodeQuestMission
import com.edusync.core.model.CodeQuestRunResult
import com.edusync.core.model.CodeQuestRunStatus
import com.edusync.core.model.ChestClaimResult
import com.edusync.core.model.CodingChallenge
import com.edusync.core.model.CodingShopItem
import com.edusync.core.model.DailyChestStatus
import com.edusync.core.model.CourseModuleCompleteResult
import com.edusync.core.model.CourseModuleTopic
import com.edusync.core.model.DevPathCourse
import com.edusync.core.model.DevPathLesson
import com.edusync.core.model.DevPathMilestone
import com.edusync.core.model.DevPathRunResult
import com.edusync.core.model.DevPathRunStatus
import com.edusync.core.model.DevPathTestResult
import com.edusync.core.model.DevPathTrack
import com.edusync.core.model.LanguageCourse
import com.edusync.core.model.OutputPredictQuestion
import com.edusync.core.model.PlaygroundCachedSession
import com.edusync.core.model.PlaygroundOutputStatus
import com.edusync.core.model.PlaygroundRunResult
import com.edusync.core.model.PlaygroundTemplate
import com.edusync.core.model.PredictorCachedSession
import com.edusync.core.model.PredictorNextResult
import com.edusync.core.model.PredictorSnippet
import com.edusync.core.model.PredictorState
import com.edusync.core.model.PredictorSubmitResult
import com.edusync.core.model.PuzzleDoor
import com.edusync.core.model.PuzzleRunResult
import com.edusync.core.model.PuzzleRunStatus
import com.edusync.core.model.PuzzleTestResult
import com.edusync.core.model.QuestMission
import com.edusync.core.model.QuestWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Stage2Repository {

    val codingChallenges = listOf(
        CodingChallenge(
            id = "two-sum",
            title = "Two Sum",
            description = "Given an array of integers nums and an integer target, return indices of the two numbers such that they add up to target.",
            difficulty = "Easy",
            languages = listOf("python", "javascript"),
            rewardXp = 100,
            rewardCoins = 50,
            initialCode = mapOf(
                "python" to "def twoSum(nums, target):\n    # Write your code here\n    pass",
                "javascript" to "function twoSum(nums, target) {\n    // Write your code here\n    return [];\n}"
            ),
            testCases = listOf("[2,7,11,15], 9" to "[0,1]", "[3,2,4], 6" to "[1,2]")
        ),
        CodingChallenge(
            id = "reverse-string",
            title = "Reverse String",
            description = "Write a function that reverses a string.",
            difficulty = "Easy",
            languages = listOf("python", "javascript"),
            rewardXp = 75,
            rewardCoins = 35,
            initialCode = mapOf(
                "python" to "def reverseString(s):\n    # Return the reversed string\n    pass",
                "javascript" to "function reverseString(s) {\n    // Return the reversed string\n    return \"\";\n}"
            ),
            testCases = listOf("\"hello\"" to "olleh", "\"Hannah\"" to "hannaH")
        ),
        CodingChallenge(
            id = "factorial",
            title = "Factorial",
            description = "Write a recursive function to calculate the factorial of a positive integer n.",
            difficulty = "Medium",
            languages = listOf("python", "javascript"),
            rewardXp = 120,
            rewardCoins = 60,
            initialCode = mapOf(
                "python" to "def factorial(n):\n    # Write your code here\n    pass",
                "javascript" to "function factorial(n) {\n    return 1;\n}"
            ),
            testCases = listOf("5" to "120", "3" to "6")
        )
    )

    val questWorlds = listOf(
        QuestWorld(
            level = 1,
            id = "syntax-village",
            name = "Syntax Village",
            description = "Master basic variables, output printing, and arithmetic expressions.",
            unlocked = true,
            missions = listOf(
                QuestMission(
                    "sv-1",
                    "Welcome to Syntax Village",
                    "The mayor of Syntax Village needs a welcoming sign for arriving travelers. Store their title in a variable and greet them clearly.",
                    "Create a variable named `name` with value 'Adventurer', then print: Welcome, Adventurer!",
                    "# Define variable 'name' = 'Adventurer'\n# Print: Welcome, Adventurer!\n",
                    "python",
                    50,
                    20
                ),
                QuestMission(
                    "sv-2",
                    "Village Gold Calculator",
                    "Three treasure chests arrived at the village hall. Add their coin counts using variables so the treasurer can record the total.",
                    "Create variables c1 = 15, c2 = 25, c3 = 40 and print their sum.",
                    "# Create variables c1 = 15, c2 = 25, c3 = 40\n# Print the sum of all three variables\n",
                    "python",
                    60,
                    25
                )
            )
        ),
        QuestWorld(
            level = 2,
            id = "loop-forest",
            name = "Loop Forest",
            description = "Navigate repeating patterns using for and while loops.",
            unlocked = false,
            missions = listOf(
                QuestMission(
                    "lf-1",
                    "Count the Trees",
                    "Ancient trees line the forest path. Instead of writing five print statements, guide your lantern through them with a loop.",
                    "Use a for loop with range(1, 6) to print numbers 1 to 5, one per line.",
                    "# Use a for loop with range(1, 6)\n# Print each number from 1 to 5 on its own line\n",
                    "python",
                    75,
                    30
                )
            )
        )
    )

    private fun seedQuestMissions(): List<CodeQuestMission> = listOf(
        CodeQuestMission(
            missionId = "sv-1",
            levelNumber = 1,
            worldName = "Syntax Village",
            title = "Welcome to Syntax Village",
            story = "The mayor of Syntax Village needs a welcoming sign for arriving travelers. Store their title in a variable and greet them clearly.",
            task = "Create a variable named `name` with value 'Adventurer', then print: Welcome, Adventurer!",
            starterCode = "# Define variable 'name' = 'Adventurer'\n# Print: Welcome, Adventurer!\n",
            expectedOutput = "Welcome, Adventurer!",
            hints = listOf(
                "Start by assigning: name = 'Adventurer'",
                "Use an f-string inside print(): print(f'Welcome, {name}!')"
            ),
            xpReward = 50,
            coinReward = 20,
            requiredChecks = listOf("assign:name", "print_var:name"),
            unlocked = true
        ),
        CodeQuestMission(
            missionId = "sv-2",
            levelNumber = 2,
            worldName = "Syntax Village",
            title = "Village Gold Calculator",
            story = "Three treasure chests arrived at the village hall. Add their coin counts using variables so the treasurer can record the total.",
            task = "Create variables c1 = 15, c2 = 25, c3 = 40 and print their sum.",
            starterCode = "# Create variables c1 = 15, c2 = 25, c3 = 40\n# Print the sum of all three variables\n",
            expectedOutput = "80",
            hints = listOf(
                "You can write: c1, c2, c3 = 15, 25, 40",
                "Add them inside print(): print(c1 + c2 + c3)"
            ),
            xpReward = 60,
            coinReward = 25,
            requiredChecks = listOf("assign:c1", "assign:c2", "assign:c3", "operator:+"),
            unlocked = false
        ),
        CodeQuestMission(
            missionId = "lf-1",
            levelNumber = 3,
            worldName = "Loop Forest",
            title = "Count the Trees",
            story = "Ancient trees line the forest path. Instead of writing five print statements, guide your lantern through them with a loop.",
            task = "Use a for loop with range(1, 6) to print numbers 1 to 5, one per line.",
            starterCode = "# Use a for loop with range(1, 6)\n# Print each number from 1 to 5 on its own line\n",
            expectedOutput = "1\n2\n3\n4\n5",
            hints = listOf(
                "Remember range(1, 6) produces 1, 2, 3, 4, 5 (stops before 6).",
                "Write:\nfor i in range(1, 6):\n    print(i)"
            ),
            xpReward = 75,
            coinReward = 30,
            requiredChecks = listOf("loop"),
            unlocked = false
        )
    )

    private val questCompletedIds = LinkedHashSet<String>()
    private val questXpAwardedIds = LinkedHashSet<String>()
    private val questBestCode = LinkedHashMap<String, String>()
    private val questDrafts = LinkedHashMap<String, String>()
    private var questUnlockedLevel = 1

    private val _codeQuestCatalog = MutableStateFlow(
        CodeQuestCatalog(unlockedLevel = 1, missions = seedQuestMissions())
    )
    val codeQuestCatalog: StateFlow<CodeQuestCatalog> = _codeQuestCatalog.asStateFlow()

    private var questSyncedRemoteOnce = false

    fun hasQuestSyncedOnce(): Boolean = questSyncedRemoteOnce

    fun findQuestMission(missionId: String): CodeQuestMission? =
        _codeQuestCatalog.value.missions.find { it.missionId == missionId }

    fun saveQuestDraft(missionId: String, sourceCode: String, syncRemote: Boolean = false) {
        if (missionId.isBlank()) return
        questDrafts[missionId] = sourceCode
        rebuildQuestCatalog()
        persist()
        if (syncRemote && EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                Stage2RemoteApi.saveCodeQuestDraftRemote(missionId, sourceCode)
            }
        }
    }

    fun resetQuestDraft(missionId: String): String {
        val starter = findQuestMission(missionId)?.starterCode.orEmpty()
        questDrafts.remove(missionId)
        rebuildQuestCatalog()
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                Stage2RemoteApi.saveCodeQuestDraftRemote(missionId, starter)
            }
        }
        return starter
    }

    private fun rebuildQuestCatalog(baseMissions: List<CodeQuestMission> = _codeQuestCatalog.value.missions) {
        val source = if (baseMissions.isEmpty()) seedQuestMissions() else baseMissions
        val merged = source.map { m ->
            val done = m.missionId in questCompletedIds
            m.copy(
                completed = done,
                unlocked = m.levelNumber <= questUnlockedLevel || done,
                bestCode = questBestCode[m.missionId] ?: m.bestCode,
                lastDraft = questDrafts[m.missionId] ?: m.lastDraft
            )
        }
        _codeQuestCatalog.value = CodeQuestCatalog(
            unlockedLevel = questUnlockedLevel.coerceAtLeast(1),
            missions = merged
        )
    }

    suspend fun syncCodeQuestCatalog(): Result<CodeQuestCatalog> {
        if (!EduSyncApiClient.hasToken()) {
            questSyncedRemoteOnce = true
            rebuildQuestCatalog(seedQuestMissions())
            return Result.success(_codeQuestCatalog.value)
        }
        val remote = Stage2RemoteApi.fetchCodeQuestMissions()
        questSyncedRemoteOnce = true
        return remote.fold(
            onSuccess = { cat ->
                questUnlockedLevel = maxOf(questUnlockedLevel, cat.unlockedLevel)
                cat.missions.forEach { m ->
                    if (m.completed) {
                        questCompletedIds += m.missionId
                        questXpAwardedIds += m.missionId
                    }
                    if (!m.bestCode.isNullOrBlank()) questBestCode[m.missionId] = m.bestCode!!
                    if (!m.lastDraft.isNullOrBlank() && m.missionId !in questDrafts) {
                        questDrafts[m.missionId] = m.lastDraft!!
                    }
                }
                rebuildQuestCatalog(cat.missions)
                persist()
                Result.success(_codeQuestCatalog.value)
            },
            onFailure = {
                // Gracefully use local seed + saved progress when backend route isn't deployed yet
                rebuildQuestCatalog(seedQuestMissions())
                Result.success(_codeQuestCatalog.value)
            }
        )
    }

    suspend fun runCodeQuestMission(
        missionId: String,
        sourceCode: String
    ): CodeQuestRunResult {
        val catalog = _codeQuestCatalog.value.missions.ifEmpty { seedQuestMissions() }
        val idx = catalog.indexOfFirst { it.missionId == missionId }
        if (idx < 0) {
            return CodeQuestRunResult(
                status = CodeQuestRunStatus.ERROR,
                stdout = "",
                stderr = "Mission not found.",
                expectedOutput = "",
                feedback = "This mission could not be loaded. Go back and try again."
            )
        }
        val mission = catalog[idx]
        val nextMissionId = catalog.getOrNull(idx + 1)?.missionId

        saveQuestDraft(missionId, sourceCode, syncRemote = false)

        if (sourceCode.isBlank()) {
            return CodeQuestRunResult(
                status = CodeQuestRunStatus.FAILED,
                stdout = "",
                stderr = "",
                expectedOutput = mission.expectedOutput,
                feedback = "Write your Python solution before running the mission.",
                alreadyCompleted = mission.completed,
                nextMissionId = nextMissionId,
                unlockedLevel = questUnlockedLevel
            )
        }

        // 1. Prefer dedicated /api/code-quest/run backend endpoint
        if (EduSyncApiClient.hasToken()) {
            val remoteRes = Stage2RemoteApi.runCodeQuestRemote(missionId, sourceCode)
            if (remoteRes.isSuccess) {
                val res = remoteRes.getOrThrow()
                if (res.status == CodeQuestRunStatus.PASSED) {
                    questCompletedIds += missionId
                    questXpAwardedIds += missionId
                    questBestCode[missionId] = sourceCode
                    questUnlockedLevel = maxOf(questUnlockedLevel, res.unlockedLevel)
                    rebuildQuestCatalog()
                    persist()
                    if (res.xpAwarded > 0) {
                        SessionRepository.restoreRemoteSessionIfPresent()
                    }
                }
                return res
            }
            val msg = remoteRes.exceptionOrNull()?.message.orEmpty()
            // Fall back to direct zero-key Wandbox when backend sandbox returns 500 or 404
            if (msg.contains("500") || msg.contains("404") || msg.contains("unexpected error", ignoreCase = true)) {
                val direct = Stage2RemoteApi.executeCodeDirectWandbox("python", sourceCode)
                if (direct.isSuccess) {
                    val run = direct.getOrThrow()
                    val stdout = normalizeQuestOutput(run.stdout)
                    val stderr = run.stderr
                    if (run.exitCode != 0 || stderr.isNotBlank()) {
                        val (errType, lineNo, feedback) = parsePythonError(stderr)
                        return CodeQuestRunResult(
                            status = CodeQuestRunStatus.ERROR,
                            stdout = stdout,
                            stderr = stderr,
                            expectedOutput = mission.expectedOutput,
                            errorType = errType,
                            lineNumber = lineNo,
                            feedback = feedback,
                            alreadyCompleted = mission.completed,
                            nextMissionId = nextMissionId,
                            unlockedLevel = questUnlockedLevel
                        )
                    }
                    val expectedNorm = normalizeQuestOutput(mission.expectedOutput)
                    if (stdout != expectedNorm) {
                        return CodeQuestRunResult(
                            status = CodeQuestRunStatus.FAILED,
                            stdout = stdout,
                            stderr = "",
                            expectedOutput = mission.expectedOutput,
                            feedback = "Output doesn't match yet — compare case, spaces, and punctuation carefully.",
                            alreadyCompleted = mission.completed,
                            nextMissionId = nextMissionId,
                            unlockedLevel = questUnlockedLevel
                        )
                    }
                    val checkMsg = checkQuestConstructs(sourceCode, mission.requiredChecks)
                    if (checkMsg != null) {
                        return CodeQuestRunResult(
                            status = CodeQuestRunStatus.FAILED,
                            stdout = stdout,
                            stderr = "",
                            expectedOutput = mission.expectedOutput,
                            feedback = checkMsg,
                            alreadyCompleted = mission.completed,
                            nextMissionId = nextMissionId,
                            unlockedLevel = questUnlockedLevel
                        )
                    }
                    val firstClear = missionId !in questCompletedIds
                    questCompletedIds += missionId
                    questXpAwardedIds += missionId
                    questBestCode[missionId] = sourceCode
                    val nextUnlocked = (mission.levelNumber + 1).coerceAtLeast(questUnlockedLevel)
                    questUnlockedLevel = nextUnlocked
                    rebuildQuestCatalog()
                    persist()
                    return CodeQuestRunResult(
                        status = CodeQuestRunStatus.PASSED,
                        stdout = stdout,
                        stderr = "",
                        expectedOutput = mission.expectedOutput,
                        feedback = if (firstClear) {
                            "Mission Cleared! +${mission.xpReward} XP earned."
                        } else {
                            "Mission Cleared! Already cleared • Replay"
                        },
                        xpAwarded = if (firstClear) mission.xpReward else 0,
                        alreadyCompleted = !firstClear,
                        nextMissionId = nextMissionId,
                        unlockedLevel = questUnlockedLevel
                    )
                }
            }
            if (!msg.contains("404")) {
                return CodeQuestRunResult(
                    status = CodeQuestRunStatus.ERROR,
                    stdout = "",
                    stderr = msg,
                    expectedOutput = mission.expectedOutput,
                    errorType = "ConnectionError",
                    feedback = if (msg.isNotBlank()) {
                        "Runner error: ${msg.take(220)}"
                    } else {
                        "Couldn't reach the code runner right now. Check your connection and try again."
                    },
                    alreadyCompleted = mission.completed,
                    nextMissionId = nextMissionId,
                    unlockedLevel = questUnlockedLevel
                )
            }
        }

        // 2. Fallback: real Python 3.10 execution via ALREADY-DEPLOYED /api/compiler/execute (Piston)
        detectUnsafePython(sourceCode)?.let { warning ->
            return CodeQuestRunResult(
                status = CodeQuestRunStatus.ERROR,
                stdout = "",
                stderr = warning,
                expectedOutput = mission.expectedOutput,
                errorType = "RestrictedImport",
                feedback = warning,
                alreadyCompleted = mission.completed,
                nextMissionId = nextMissionId,
                unlockedLevel = questUnlockedLevel
            )
        }

        if (!EduSyncApiClient.hasToken()) {
            return CodeQuestRunResult(
                status = CodeQuestRunStatus.ERROR,
                stdout = "",
                stderr = "Sign in required",
                expectedOutput = mission.expectedOutput,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your Python code in the sandbox and earn XP.",
                alreadyCompleted = mission.completed,
                nextMissionId = nextMissionId,
                unlockedLevel = questUnlockedLevel
            )
        }

        val execRes = Stage2RemoteApi.executeCode(
            language = "python",
            sourceCode = sourceCode,
            stdin = "",
            challengeId = null
        )
        return execRes.fold(
            onSuccess = { run ->
                val stdout = normalizeQuestOutput(run.stdout).take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val parsed = parsePythonError(stderr)
                    return@fold CodeQuestRunResult(
                        status = CodeQuestRunStatus.ERROR,
                        stdout = stdout,
                        stderr = stderr,
                        expectedOutput = mission.expectedOutput,
                        errorType = parsed.first,
                        lineNumber = parsed.second,
                        feedback = parsed.third,
                        alreadyCompleted = mission.completed,
                        nextMissionId = nextMissionId,
                        unlockedLevel = questUnlockedLevel
                    )
                }

                val expectedNorm = normalizeQuestOutput(mission.expectedOutput)
                if (stdout != expectedNorm) {
                    return@fold CodeQuestRunResult(
                        status = CodeQuestRunStatus.FAILED,
                        stdout = stdout,
                        stderr = "",
                        expectedOutput = mission.expectedOutput,
                        feedback = "Output doesn't match yet — compare case, spaces, and punctuation carefully.",
                        alreadyCompleted = mission.completed,
                        nextMissionId = nextMissionId,
                        unlockedLevel = questUnlockedLevel
                    )
                }

                val ruleIssue = checkQuestConstructs(sourceCode, mission.requiredChecks)
                if (ruleIssue != null) {
                    return@fold CodeQuestRunResult(
                        status = CodeQuestRunStatus.FAILED,
                        stdout = stdout,
                        stderr = "",
                        expectedOutput = mission.expectedOutput,
                        feedback = ruleIssue,
                        alreadyCompleted = mission.completed,
                        nextMissionId = nextMissionId,
                        unlockedLevel = questUnlockedLevel
                    )
                }

                val firstClear = missionId !in questXpAwardedIds
                questCompletedIds += missionId
                questXpAwardedIds += missionId
                questBestCode[missionId] = sourceCode
                questUnlockedLevel = maxOf(questUnlockedLevel, mission.levelNumber + 1)
                rebuildQuestCatalog()
                persist()

                val xpAwarded = if (firstClear) {
                    SessionRepository.awardXpAndCoins(mission.xpReward, mission.coinReward)
                    mission.xpReward
                } else 0

                CodeQuestRunResult(
                    status = CodeQuestRunStatus.PASSED,
                    stdout = stdout,
                    stderr = "",
                    expectedOutput = mission.expectedOutput,
                    feedback = if (firstClear) {
                        "Mission Cleared! +${mission.xpReward} XP earned."
                    } else {
                        "Mission Cleared! Already cleared • Replay"
                    },
                    xpAwarded = xpAwarded,
                    alreadyCompleted = !firstClear,
                    nextMissionId = nextMissionId,
                    unlockedLevel = questUnlockedLevel
                )
            },
            onFailure = { err ->
                CodeQuestRunResult(
                    status = CodeQuestRunStatus.ERROR,
                    stdout = "",
                    stderr = err.message.orEmpty(),
                    expectedOutput = mission.expectedOutput,
                    errorType = "NetworkError",
                    feedback = "Couldn't reach the Python sandbox right now. Your code is saved — tap Try Again.",
                    alreadyCompleted = mission.completed,
                    nextMissionId = nextMissionId,
                    unlockedLevel = questUnlockedLevel
                )
            }
        )
    }

    private fun detectUnsafePython(code: String): String? {
        val low = code.lowercase()
        val blocked = listOf(
            "import os" to "os",
            "from os" to "os",
            "import sys" to "sys",
            "from sys" to "sys",
            "import subprocess" to "subprocess",
            "import socket" to "socket",
            "import shutil" to "shutil",
            "import pathlib" to "pathlib",
            "__import__" to "__import__",
            "open(" to "open()",
            "eval(" to "eval()",
            "exec(" to "exec()",
            "compile(" to "compile()"
        )
        for ((pat, label) in blocked) {
            if (low.contains(pat)) {
                return "For safety, `$label` is blocked in Code Quest missions."
            }
        }
        return null
    }

    private fun checkQuestConstructs(code: String, checks: List<String>): String? {
        val nonComment = code.lineSequence()
            .filterNot { it.trimStart().startsWith("#") }
            .joinToString("\n")
        for (rule in checks) {
            when {
                rule.startsWith("assign:") -> {
                    val v = rule.removePrefix("assign:")
                    val hasAssign = nonComment.contains("$v =") ||
                        nonComment.contains("$v=") ||
                        nonComment.lineSequence().any { line ->
                            val lhs = line.substringBefore('=', "")
                            lhs.split(',').any { it.trim() == v }
                        }
                    if (!hasAssign) return "Make sure you store the value in a variable named '$v'."
                }
                rule.startsWith("print_var:") -> {
                    val v = rule.removePrefix("print_var:")
                    if (!nonComment.contains("print(") || !nonComment.contains(v)) {
                        return "Use print() with your variable '$v' instead of hardcoding the text."
                    }
                }
                rule.startsWith("operator:") -> {
                    val op = rule.removePrefix("operator:")
                    if (!nonComment.contains(op)) {
                        return "Use the '$op' operator to compute your answer."
                    }
                }
                rule == "loop" -> {
                    val hasLoop = nonComment.lineSequence().any { line ->
                        val t = line.trimStart()
                        t.startsWith("for ") || t.startsWith("while ")
                    }
                    if (!hasLoop) return "Use a `for` or `while` loop to print each number."
                }
            }
        }
        return null
    }

    private fun normalizeQuestOutput(s: String): String =
        s.replace("\r\n", "\n")
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .trimEnd()

    private fun parsePythonError(stderr: String): Triple<String?, Int?, String> {
        var lineNum: Int? = null
        val regex = Regex("line (\\d+)")
        regex.findAll(stderr).forEach { m ->
            lineNum = m.groupValues[1].toIntOrNull()
        }
        val lastLine = stderr.lines().lastOrNull { it.isNotBlank() }?.trim() ?: "Execution error"
        val errType = lastLine.substringBefore(':', "")
            .takeIf { it.endsWith("Error") || it.endsWith("Exception") }
        val tip = when (errType) {
            "SyntaxError" -> "Check quotes, parentheses, and colons (:)."
            "IndentationError" -> "Indent code inside loops/blocks with 4 spaces."
            "NameError" -> "Check variable spelling and make sure it is defined first."
            "TypeError" -> "Check that you are combining compatible types (e.g., str vs int)."
            else -> "Review the highlighted line and try again."
        }
        return Triple(errType, lineNum, "$lastLine\nTip: $tip")
    }

    // =========================================================
    // Stage 2 — 1v1 Code Battle (Single Source of Truth + Piston)
    // =========================================================

    private val defaultBattleDifficulties = listOf(
        CodeBattleDifficultyConfig(
            key = "Easy",
            label = "Easy",
            durationSeconds = 300, // 05:00
            xpWin = 100,
            xpDraw = 40,
            xpParticipation = 15,
            coinWin = 40
        ),
        CodeBattleDifficultyConfig(
            key = "Medium",
            label = "Normal",
            durationSeconds = 480, // 08:00
            xpWin = 150,
            xpDraw = 60,
            xpParticipation = 20,
            coinWin = 60
        ),
        CodeBattleDifficultyConfig(
            key = "Hard",
            label = "Hard",
            durationSeconds = 600, // 10:00
            xpWin = 225,
            xpDraw = 90,
            xpParticipation = 30,
            coinWin = 90
        )
    )

    private val curatedBattleProblems = listOf(
        CodeBattleProblem(
            problemId = "reverse-linked-list",
            title = "Reverse Linked List",
            difficulty = "Easy",
            description = "Given the head of a singly linked list, reverse the list by updating node links and return the new head node.",
            examples = listOf(
                CodeBattleExample(
                    input = "head = [1, 2, 3, 4, 5]",
                    output = "[5, 4, 3, 2, 1]",
                    explanation = "Each node's next pointer is reversed so 5 becomes the new head."
                ),
                CodeBattleExample(
                    input = "head = [1, 2]",
                    output = "[2, 1]"
                )
            ),
            constraints = listOf(
                "0 <= number of nodes <= 256",
                "-5000 <= Node.val <= 5000",
                "Return None when head is None."
            ),
            functionName = "reverse_list",
            helperDefinitions = "class ListNode:\n    def __init__(self, val=0, next=None):\n        self.val = val\n        self.next = next",
            starterCode = "def reverse_list(head):\n    # Return the head of the reversed linked list\n    pass\n",
            inputMode = "linked_list",
            sampleTests = listOf(
                CodeBattleTestCase("[1,2,3,4,5]", "[5,4,3,2,1]"),
                CodeBattleTestCase("[1,2]", "[2,1]")
            ),
            hiddenTests = listOf(
                CodeBattleTestCase("[]", "[]"),
                CodeBattleTestCase("[9,7,3]", "[3,7,9]")
            )
        ),
        CodeBattleProblem(
            problemId = "valid-parentheses",
            title = "Valid Parentheses",
            difficulty = "Medium",
            description = "Given a string s containing only '(', ')', '{', '}', '[' and ']', return True if every bracket closes in the correct order.",
            examples = listOf(
                CodeBattleExample(
                    input = "s = \"()[]{}\"",
                    output = "True",
                    explanation = "Every opening bracket matches the right closing bracket."
                ),
                CodeBattleExample(
                    input = "s = \"(]\"",
                    output = "False"
                )
            ),
            constraints = listOf(
                "1 <= len(s) <= 1000",
                "Return a Python bool (True or False)."
            ),
            functionName = "is_valid",
            helperDefinitions = "",
            starterCode = "def is_valid(s):\n    # Return True if parentheses are balanced, else False\n    pass\n",
            inputMode = "string",
            sampleTests = listOf(
                CodeBattleTestCase("\"()[]{}\"", "true"),
                CodeBattleTestCase("\"(]\"", "false")
            ),
            hiddenTests = listOf(
                CodeBattleTestCase("\"({[]})\"", "true"),
                CodeBattleTestCase("\"(((\"", "false")
            )
        ),
        CodeBattleProblem(
            problemId = "longest-unique-substring",
            title = "Longest Unique Substring",
            difficulty = "Hard",
            description = "Given a string s, return the length of the longest contiguous substring without repeating characters.",
            examples = listOf(
                CodeBattleExample(
                    input = "s = \"abcabcbb\"",
                    output = "3",
                    explanation = "The answer is \"abc\", with length 3."
                ),
                CodeBattleExample(
                    input = "s = \"bbbbb\"",
                    output = "1"
                )
            ),
            constraints = listOf(
                "0 <= len(s) <= 5000",
                "Use a sliding window for O(n) time."
            ),
            functionName = "length_of_longest_substring",
            helperDefinitions = "",
            starterCode = "def length_of_longest_substring(s):\n    # Return an integer length\n    pass\n",
            inputMode = "string",
            sampleTests = listOf(
                CodeBattleTestCase("\"abcabcbb\"", "3"),
                CodeBattleTestCase("\"bbbbb\"", "1")
            ),
            hiddenTests = listOf(
                CodeBattleTestCase("\"pwwkew\"", "3"),
                CodeBattleTestCase("\"\"", "0")
            )
        )
    )

    private var battleWins = 0
    private var battleLosses = 0
    private var battleDraws = 0
    private val settledBattleIds = LinkedHashSet<String>()

    private val _battleConfig = MutableStateFlow(
        CodeBattleConfig(
            language = "Python",
            difficulties = defaultBattleDifficulties,
            stats = CodeBattleStats()
        )
    )
    val battleConfig: StateFlow<CodeBattleConfig> = _battleConfig.asStateFlow()

    suspend fun syncCodeBattleConfig(): CodeBattleConfig {
        if (EduSyncApiClient.hasToken()) {
            Stage2RemoteApi.fetchCodeBattleConfig().onSuccess { cfg ->
                if (cfg.difficulties.isNotEmpty()) {
                    battleWins = maxOf(battleWins, cfg.stats.wins)
                    battleLosses = maxOf(battleLosses, cfg.stats.losses)
                    battleDraws = maxOf(battleDraws, cfg.stats.draws)
                    _battleConfig.value = cfg.copy(
                        stats = CodeBattleStats(battleWins, battleLosses, battleDraws)
                    )
                    persist()
                    return _battleConfig.value
                }
            }
        }
        _battleConfig.value = CodeBattleConfig(
            language = "Python",
            difficulties = defaultBattleDifficulties,
            stats = CodeBattleStats(battleWins, battleLosses, battleDraws)
        )
        return _battleConfig.value
    }

    suspend fun startCodeBattle(difficultyKey: String): CodeBattleMatch {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.startCodeBattleRemote(difficultyKey)
            if (remote.isSuccess) return remote.getOrThrow()
        }
        val normKey = when (difficultyKey.trim().lowercase()) {
            "easy" -> "Easy"
            "normal", "medium" -> "Medium"
            "hard" -> "Hard"
            else -> "Easy"
        }
        val cfg = _battleConfig.value.difficulties.find { it.key == normKey }
            ?: defaultBattleDifficulties.first()
        val problem = curatedBattleProblems.find { it.difficulty == normKey }
            ?: curatedBattleProblems.first()
        val totalCases = problem.sampleTests.size + problem.hiddenTests.size
        val now = System.currentTimeMillis()
        val botSolveSecs = when (normKey) {
            "Easy" -> 155
            "Medium" -> 260
            else -> 390
        }
        val botPassed = when (normKey) {
            "Easy" -> (totalCases - 1).coerceAtLeast(1)
            "Medium" -> totalCases
            else -> (totalCases - 1).coerceAtLeast(1)
        }
        return CodeBattleMatch(
            matchId = "local-cb-${java.util.UUID.randomUUID()}",
            opponentName = "AlgoNinja",
            isBot = true,
            difficulty = normKey,
            durationSeconds = cfg.durationSeconds,
            xpWin = cfg.xpWin,
            xpDraw = cfg.xpDraw,
            startedAtMs = now,
            expiresAtMs = now + cfg.durationSeconds * 1000L,
            serverOffsetMs = 0L,
            botSolveTimeSecs = botSolveSecs,
            botTestsPassed = botPassed,
            problem = problem
        )
    }

    suspend fun evalCodeBattle(
        match: CodeBattleMatch,
        sourceCode: String,
        isFinal: Boolean
    ): CodeBattleEvalResult {
        if (!match.matchId.startsWith("local-cb-") && EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.evalCodeBattleRemote(match.matchId, sourceCode, isFinal)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (res.isFinal && res.outcome != null) {
                    recordLocalBattleSettlement(match.matchId, res.outcome!!, awardXp = 0)
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404") &&
                !msg.contains("500") &&
                !msg.contains("unexpected error", ignoreCase = true) &&
                !msg.contains("database error", ignoreCase = true)
            ) {
                return CodeBattleEvalResult(
                    matchId = match.matchId,
                    isFinal = false,
                    statusLabel = "Connection Error",
                    passedCount = 0,
                    totalCount = match.problem.sampleTests.size,
                    errorType = "NetworkError",
                    feedback = if (msg.isNotBlank()) {
                        "Battle runner error: ${msg.take(220)}"
                    } else {
                        "Couldn't reach the battle runner. Your draft is safe — try again."
                    }
                )
            }
        }

        val fullProblem = curatedBattleProblems.find { it.problemId == match.problem.problemId }
            ?: match.problem
        val testsToRun = if (isFinal) fullProblem.sampleTests + fullProblem.hiddenTests else fullProblem.sampleTests
        val sampleCount = fullProblem.sampleTests.size
        val totalCount = testsToRun.size

        detectUnsafePython(sourceCode)?.let { warning ->
            return CodeBattleEvalResult(
                matchId = match.matchId,
                isFinal = false,
                statusLabel = "Blocked Import",
                passedCount = 0,
                totalCount = totalCount,
                errorType = "RestrictedImport",
                feedback = warning
            )
        }

        if (!EduSyncApiClient.hasToken()) {
            return CodeBattleEvalResult(
                matchId = match.matchId,
                isFinal = false,
                statusLabel = "Sign In Required",
                passedCount = 0,
                totalCount = totalCount,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your Python solution in the sandbox."
            )
        }

        val (harness, lineOffset) = buildPythonBattleHarness(fullProblem, sourceCode, testsToRun)
        val exec = Stage2RemoteApi.executeCode("python", harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val parsed = parsePythonError(stderr)
                    val adjLine = parsed.second?.let { (it - lineOffset).coerceAtLeast(1) }
                    return@fold CodeBattleEvalResult(
                        matchId = match.matchId,
                        isFinal = false,
                        statusLabel = parsed.first ?: "Runtime Error",
                        passedCount = 0,
                        totalCount = totalCount,
                        errorType = parsed.first,
                        lineNumber = adjLine,
                        feedback = parsed.third
                    )
                }

                val marker = "__EDUSYNC_JSON__"
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith(marker) }
                    ?.removePrefix(marker)
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)
                val results = testsToRun.mapIndexed { idx, tc ->
                    val row = parsedRows.getOrNull(idx)
                    val ok = row?.first == true
                    val actual = row?.second ?: "—"
                    val hidden = idx >= sampleCount
                    CodeBattleTestResult(
                        index = idx + 1,
                        isHidden = hidden,
                        passed = ok,
                        input = if (hidden) "" else tc.inputJson,
                        expected = if (hidden) "" else tc.expectedJson,
                        actual = if (hidden) "" else actual
                    )
                }
                val passedCount = results.count { it.passed }

                if (!isFinal) {
                    return@fold CodeBattleEvalResult(
                        matchId = match.matchId,
                        isFinal = false,
                        statusLabel = if (passedCount == totalCount) "Sample Tests Passed" else "Sample Mismatch",
                        passedCount = passedCount,
                        totalCount = totalCount,
                        botTestsPassed = match.botTestsPassed,
                        botSolveTimeSecs = match.botSolveTimeSecs,
                        feedback = "$passedCount / $totalCount sample tests passed.",
                        tests = results
                    )
                }

                val nowMs = System.currentTimeMillis() + match.serverOffsetMs
                val elapsedSecs = ((nowMs - match.startedAtMs) / 1000L).coerceAtLeast(1L).toInt()
                val timedOut = nowMs >= match.expiresAtMs
                val outcome = when {
                    timedOut -> CodeBattleOutcome.TIME_UP
                    passedCount > match.botTestsPassed -> CodeBattleOutcome.VICTORY
                    passedCount == match.botTestsPassed && elapsedSecs < match.botSolveTimeSecs -> CodeBattleOutcome.VICTORY
                    passedCount == match.botTestsPassed && elapsedSecs == match.botSolveTimeSecs -> CodeBattleOutcome.DRAW
                    else -> CodeBattleOutcome.DEFEAT
                }
                val cfg = defaultBattleDifficulties.find { it.key == match.difficulty }
                    ?: defaultBattleDifficulties.first()
                val rewardXp = when (outcome) {
                    CodeBattleOutcome.VICTORY -> match.xpWin
                    CodeBattleOutcome.DRAW -> match.xpDraw
                    else -> cfg.xpParticipation
                }
                val awarded = recordLocalBattleSettlement(match.matchId, outcome, awardXp = rewardXp)
                val feedback = when (outcome) {
                    CodeBattleOutcome.VICTORY -> "All checks evaluated — you beat ${match.opponentName}!"
                    CodeBattleOutcome.DRAW -> "Dead heat! You and ${match.opponentName} tied on score and time."
                    CodeBattleOutcome.TIME_UP -> "Time expired before submission completed."
                    else -> "${match.opponentName} finished ahead this round. Review the breakdown and rematch!"
                }
                CodeBattleEvalResult(
                    matchId = match.matchId,
                    isFinal = true,
                    outcome = outcome,
                    statusLabel = if (passedCount == totalCount) "Accepted" else "Wrong Answer",
                    passedCount = passedCount,
                    totalCount = totalCount,
                    solveTimeSecs = elapsedSecs,
                    botTestsPassed = match.botTestsPassed,
                    botSolveTimeSecs = match.botSolveTimeSecs,
                    feedback = feedback,
                    xpAwarded = awarded,
                    tests = results
                )
            },
            onFailure = { err ->
                CodeBattleEvalResult(
                    matchId = match.matchId,
                    isFinal = false,
                    statusLabel = "Sandbox Unreachable",
                    passedCount = 0,
                    totalCount = totalCount,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the Python sandbox. Try again."
                )
            }
        )
    }

    suspend fun forfeitCodeBattle(match: CodeBattleMatch) {
        if (!match.matchId.startsWith("local-cb-") && EduSyncApiClient.hasToken()) {
            Stage2RemoteApi.forfeitCodeBattleRemote(match.matchId)
        }
        recordLocalBattleSettlement(match.matchId, CodeBattleOutcome.FORFEIT, awardXp = 0)
    }

    private fun recordLocalBattleSettlement(
        matchId: String,
        outcome: CodeBattleOutcome,
        awardXp: Int
    ): Int {
        val first = settledBattleIds.add(matchId)
        if (!first) return 0
        when (outcome) {
            CodeBattleOutcome.VICTORY -> battleWins++
            CodeBattleOutcome.DRAW -> battleDraws++
            CodeBattleOutcome.DEFEAT, CodeBattleOutcome.FORFEIT, CodeBattleOutcome.TIME_UP -> battleLosses++
        }
        _battleConfig.value = _battleConfig.value.copy(
            stats = CodeBattleStats(battleWins, battleLosses, battleDraws)
        )
        if (awardXp > 0) {
            SessionRepository.awardXpAndCoins(awardXp, if (outcome == CodeBattleOutcome.VICTORY) 40 else 10)
        }
        persist()
        return awardXp
    }

    private fun buildPythonBattleHarness(
        problem: CodeBattleProblem,
        sourceCode: String,
        tests: List<CodeBattleTestCase>
    ): Pair<String, Int> {
        val prefix = buildString {
            appendLine("import json")
            if (problem.inputMode == "linked_list") {
                appendLine("class ListNode:")
                appendLine("    def __init__(self, val=0, next=None):")
                appendLine("        self.val = val")
                appendLine("        self.next = next")
                appendLine("def _to_ll(arr):")
                appendLine("    d = ListNode(0)")
                appendLine("    c = d")
                appendLine("    for v in arr:")
                appendLine("        c.next = ListNode(v)")
                appendLine("        c = c.next")
                appendLine("    return d.next")
                appendLine("def _from_ll(node):")
                appendLine("    out = []")
                appendLine("    seen = set()")
                appendLine("    c = node")
                appendLine("    while c is not None:")
                appendLine("        if id(c) in seen or len(out) >= 256:")
                appendLine("            raise RuntimeError('Cycle detected in returned linked list')")
                appendLine("        seen.add(id(c))")
                appendLine("        out.append(c.val)")
                appendLine("        c = c.next")
                appendLine("    return out")
            }
        }
        val offset = prefix.count { it == '\n' }
        val casesJson = "[" + tests.joinToString(",") { tc ->
            val inpEsc = tc.inputJson.replace("\\", "\\\\").replace("\"", "\\\"")
            val expEsc = tc.expectedJson.replace("\\", "\\\\").replace("\"", "\\\"")
            "{\"input_json\":\"$inpEsc\",\"expected_json\":\"$expEsc\"}"
        } + "]"
        val casesLiteral = "'" + casesJson.replace("\\", "\\\\").replace("'", "\\'") + "'"
        val callExpr = if (problem.inputMode == "linked_list") {
            "_from_ll(${problem.functionName}(_to_ll(inp)))"
        } else {
            "${problem.functionName}(inp)"
        }
        val script = buildString {
            append(prefix)
            append(sourceCode)
            appendLine()
            appendLine("_cases = json.loads($casesLiteral)")
            appendLine("_res = []")
            appendLine("for _tc in _cases:")
            appendLine("    inp = json.loads(_tc['input_json'])")
            appendLine("    exp = json.loads(_tc['expected_json'])")
            appendLine("    try:")
            appendLine("        act = $callExpr")
            appendLine("        _res.append({'passed': bool(act == exp), 'actual': json.dumps(act)})")
            appendLine("    except Exception as _e:")
            appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
            appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
        }
        return script to offset
    }

    private fun parseBattleJsonRows(raw: String): List<Pair<Boolean, String>> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val out = mutableListOf<Pair<Boolean, String>>()
            val pattern = Regex("\\{\"passed\":\\s*(true|false),\\s*\"actual\":\\s*\"((?:\\\\.|[^\"])*)\"\\}")
            pattern.findAll(raw).forEach { m ->
                val ok = m.groupValues[1] == "true"
                val act = m.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                out += (ok to act)
            }
            out
        }.getOrDefault(emptyList())
    }

    // =========================================================
    // Stage 2 — Bug Hunter (Multi-case Edge Tests + Piston)
    // =========================================================

    private fun seedBugTickets(): List<BugHunterTicket> = listOf(
        BugHunterTicket(
            bugId = "find-max",
            title = "Find Maximum Element in Array",
            difficulty = "Easy",
            description = "Find and return the largest number in a non-empty list of integers (including all-negative lists).",
            buggyCode = "def find_max(arr):\n    max_val = 0\n    for i in arr:\n        if i < max_val:\n            max_val = i\n    return max_val\n",
            functionName = "find_max",
            sampleInput = "[3, 7, 2, 9, 4]",
            expectedOutput = "9",
            bugLine = 4,
            hints = listOf(
                "Check the comparison operator inside the loop: `<` finds smaller values instead of larger ones.",
                "Initialize `max_val = arr[0]` so all-negative arrays like `[-5, -2, -9]` return `-2` instead of `0`."
            ),
            xpReward = 50,
            coinReward = 20,
            testCases = listOf(
                BugHunterTestCase("[3, 7, 2, 9, 4]", "9", "Sample", false),
                BugHunterTestCase("[-5, -2, -9]", "-2", "All negative", false),
                BugHunterTestCase("[42]", "42", "Edge Case #1", true)
            )
        ),
        BugHunterTicket(
            bugId = "count-vowels",
            title = "Count Vowels in Sentence",
            difficulty = "Easy",
            description = "Count total vowel characters (a, e, i, o, u — case insensitive) in a string.",
            buggyCode = "def count_vowels(s):\n    vowels = 'aeiou'\n    count = 0\n    for ch in s:\n        if ch in vowels:\n            count += 2\n    return count\n",
            functionName = "count_vowels",
            sampleInput = "'hello world'",
            expectedOutput = "3",
            bugLine = 6,
            hints = listOf(
                "Check how much `count` increments for each vowel match.",
                "Use `ch.lower()` so uppercase vowels like `'AEIOU'` are counted too."
            ),
            xpReward = 50,
            coinReward = 20,
            testCases = listOf(
                BugHunterTestCase("\"hello world\"", "3", "Sample", false),
                BugHunterTestCase("\"AEIOU\"", "5", "Uppercase", false),
                BugHunterTestCase("\"rhythm\"", "0", "Edge Case #1", true)
            )
        ),
        BugHunterTicket(
            bugId = "palindrome-check",
            title = "Palindrome Checker",
            difficulty = "Medium",
            description = "Return True if a string reads the same forwards and backwards (ignoring case and spaces).",
            buggyCode = "def is_palindrome(s):\n    cleaned = s.replace(' ', '')\n    return cleaned == cleaned[1:]\n",
            functionName = "is_palindrome",
            sampleInput = "'Race car'",
            expectedOutput = "True",
            bugLine = 3,
            hints = listOf(
                "Convert `cleaned` to lowercase using `.lower()`.",
                "Reverse a string in Python with `[::-1]`, not `[1:]`."
            ),
            xpReward = 75,
            coinReward = 30,
            testCases = listOf(
                BugHunterTestCase("\"Race car\"", "true", "Sample", false),
                BugHunterTestCase("\"hello\"", "false", "Non-palindrome", false),
                BugHunterTestCase("\"Never odd or even\"", "true", "Edge Case #1", true)
            )
        ),
        BugHunterTicket(
            bugId = "second-largest",
            title = "Second Largest Unique Value",
            difficulty = "Hard",
            description = "Return the second largest distinct integer in a list, or None if fewer than 2 distinct values exist.",
            buggyCode = "def second_largest(nums):\n    nums.sort()\n    return nums[-2]\n",
            functionName = "second_largest",
            sampleInput = "[5, 5, 3, 1]",
            expectedOutput = "3",
            bugLine = 2,
            hints = listOf(
                "Deduplicate values with `set(nums)` before sorting.",
                "Return `None` when `len(unique) < 2`."
            ),
            xpReward = 110,
            coinReward = 45,
            testCases = listOf(
                BugHunterTestCase("[5, 5, 3, 1]", "3", "Sample", false),
                BugHunterTestCase("[7, 7, 7]", "null", "All equal", false),
                BugHunterTestCase("[-10, -2, -5]", "-5", "Edge Case #1", true)
            )
        )
    )

    private val solvedBugIds = LinkedHashSet<String>()
    private val awardedBugIds = LinkedHashSet<String>()
    private val bugDrafts = LinkedHashMap<String, String>()
    private val _bugTickets = MutableStateFlow(seedBugTickets())
    val bugTickets: StateFlow<List<BugHunterTicket>> = _bugTickets.asStateFlow()

    fun findBugTicket(bugId: String): BugHunterTicket? =
        _bugTickets.value.find { it.bugId == bugId }

    fun getBugDraft(bugId: String): String? = bugDrafts[bugId]

    fun saveBugDraft(bugId: String, code: String) {
        if (bugId.isBlank()) return
        bugDrafts[bugId] = code
    }

    fun clearBugDraft(bugId: String) {
        bugDrafts.remove(bugId)
    }

    private fun rebuildBugTickets(base: List<BugHunterTicket> = _bugTickets.value) {
        val src = if (base.isEmpty()) seedBugTickets() else base
        val defaultsById = seedBugTickets().associateBy { it.bugId }
        _bugTickets.value = src.map { t ->
            t.copy(
                isSolved = t.bugId in solvedBugIds,
                testCases = if (t.testCases.isNotEmpty()) t.testCases else defaultsById[t.bugId]?.testCases.orEmpty()
            )
        }
    }

    suspend fun syncBugTickets(): Result<List<BugHunterTicket>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchBugTicketsRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { if (it.isSolved) { solvedBugIds += it.bugId; awardedBugIds += it.bugId } }
                rebuildBugTickets(list)
                persist()
                return Result.success(_bugTickets.value)
            }
        }
        rebuildBugTickets(seedBugTickets())
        return Result.success(_bugTickets.value)
    }

    suspend fun verifyBugFix(bugId: String, sourceCode: String): BugHunterVerifyResult {
        val ticket = findBugTicket(bugId) ?: seedBugTickets().first()
        saveBugDraft(bugId, sourceCode)

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.verifyBugFixRemote(bugId, sourceCode)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (res.status == BugHunterVerifyStatus.PASSED) {
                    solvedBugIds += bugId
                    awardedBugIds += bugId
                    rebuildBugTickets()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404") &&
                !msg.contains("500") &&
                !msg.contains("unexpected error", ignoreCase = true) &&
                !msg.contains("database error", ignoreCase = true)
            ) {
                return BugHunterVerifyResult(
                    status = BugHunterVerifyStatus.ERROR,
                    passedCount = 0,
                    totalCount = ticket.testCases.size.coerceAtLeast(1),
                    errorType = "ConnectionError",
                    feedback = if (msg.isNotBlank()) {
                        "Verification error: ${msg.take(220)}"
                    } else {
                        "Couldn't reach the verification service. Your edits are safe — try again."
                    }
                )
            }
        }

        // Fallback: live real Python 3.10 multi-case verification via deployed /api/compiler/execute (Piston)
        detectUnsafePython(sourceCode)?.let { warning ->
            return BugHunterVerifyResult(
                status = BugHunterVerifyStatus.ERROR,
                passedCount = 0,
                totalCount = ticket.testCases.size,
                errorType = "RestrictedImport",
                feedback = warning
            )
        }
        if (!EduSyncApiClient.hasToken()) {
            return BugHunterVerifyResult(
                status = BugHunterVerifyStatus.ERROR,
                passedCount = 0,
                totalCount = ticket.testCases.size,
                errorType = "AuthRequired",
                feedback = "Sign in to run your fix against all test cases in the Python sandbox."
            )
        }

        val cases = ticket.testCases.ifEmpty {
            seedBugTickets().find { it.bugId == bugId }?.testCases.orEmpty()
        }
        val prefix = "import json\n"
        val casesJson = "[" + cases.joinToString(",") { tc ->
            val inpEsc = tc.inputJson.replace("\\", "\\\\").replace("\"", "\\\"")
            val expEsc = tc.expectedJson.replace("\\", "\\\\").replace("\"", "\\\"")
            "{\"input_json\":\"$inpEsc\",\"expected_json\":\"$expEsc\"}"
        } + "]"
        val casesLiteral = "'" + casesJson.replace("\\", "\\\\").replace("'", "\\'") + "'"
        val harness = buildString {
            append(prefix)
            append(sourceCode)
            appendLine()
            appendLine("_cases = json.loads($casesLiteral)")
            appendLine("_res = []")
            appendLine("for _tc in _cases:")
            appendLine("    inp = json.loads(_tc['input_json'])")
            appendLine("    exp = json.loads(_tc['expected_json'])")
            appendLine("    try:")
            appendLine("        act = ${ticket.functionName}(inp)")
            appendLine("        _res.append({'passed': bool(act == exp), 'actual': json.dumps(act)})")
            appendLine("    except Exception as _e:")
            appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
            appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
        }

        val exec = Stage2RemoteApi.executeCode("python", harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val parsed = parsePythonError(stderr)
                    return@fold BugHunterVerifyResult(
                        status = BugHunterVerifyStatus.ERROR,
                        passedCount = 0,
                        totalCount = cases.size,
                        errorType = parsed.first,
                        lineNumber = parsed.second?.let { (it - 1).coerceAtLeast(1) },
                        feedback = parsed.third
                    )
                }
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                    ?.removePrefix("__EDUSYNC_JSON__")
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)
                val results = cases.mapIndexed { idx, tc ->
                    val row = parsedRows.getOrNull(idx)
                    val ok = row?.first == true
                    val actual = row?.second ?: "—"
                    BugHunterTestResult(
                        index = idx + 1,
                        label = tc.label,
                        isHidden = tc.isHidden,
                        passed = ok,
                        input = if (tc.isHidden) "" else tc.inputJson,
                        expected = if (tc.isHidden) "" else tc.expectedJson,
                        actual = if (tc.isHidden) "" else actual
                    )
                }
                val passedCount = results.count { it.passed }
                if (passedCount == cases.size && cases.isNotEmpty()) {
                    val first = bugId !in awardedBugIds
                    solvedBugIds += bugId
                    awardedBugIds += bugId
                    rebuildBugTickets()
                    persist()
                    val xp = if (first) {
                        SessionRepository.awardXpAndCoins(ticket.xpReward, ticket.coinReward)
                        ticket.xpReward
                    } else 0
                    BugHunterVerifyResult(
                        status = BugHunterVerifyStatus.PASSED,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        xpAwarded = xp,
                        alreadySolved = !first,
                        feedback = if (first) "Bug Fixed! +${ticket.xpReward} XP earned." else "Already solved • Replay passed!",
                        tests = results
                    )
                } else {
                    BugHunterVerifyResult(
                        status = BugHunterVerifyStatus.FAILED,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        feedback = "$passedCount / ${cases.size} tests passed. Check the failing case below.",
                        tests = results
                    )
                }
            },
            onFailure = { err ->
                BugHunterVerifyResult(
                    status = BugHunterVerifyStatus.ERROR,
                    passedCount = 0,
                    totalCount = cases.size,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the Python sandbox. Try again."
                )
            }
        )
    }

    // =========================================================
    // Stage 2 — Boss Battle (Stub starter code + 5-test HP drain)
    // =========================================================

    private fun seedBossRaids(): List<BossBattleRaid> = listOf(
        BossBattleRaid(
            bossId = "boss-second-largest",
            tag = "ACTIVE RAID",
            title = "Sentinel of Arrays",
            challengeTitle = "Second Largest Element",
            difficulty = "Medium",
            description = "Implement find_second_largest(arr) to return the second largest distinct integer in the list.",
            edgeCaseNotes = "Ignore duplicate maximum values, handle all-negative lists, and return None when fewer than 2 distinct numbers exist (including single-element or empty lists).",
            sampleInput = "[4, 7, 2, 9, 1]",
            sampleExpected = "7",
            starterCode = "def find_second_largest(arr):\n    # Return the second largest distinct value, or None if fewer than 2\n    pass\n",
            functionName = "find_second_largest",
            hints = listOf(
                "Use set(arr) to remove duplicate numbers before comparing.",
                "If fewer than 2 distinct values remain, return None.",
                "Sort the unique values and return index -2 (or track top two values in one pass)."
            ),
            maxHp = 100,
            currentHp = 100,
            damagePerTest = 20,
            totalTests = 5,
            xpReward = 250,
            coinReward = 100,
            unlocked = true,
            testCases = listOf(
                BossTestCase("[4, 7, 2, 9, 1]", "7", "Sample Strike", isHidden = false),
                BossTestCase("[5, 9, 9, 3]", "5", "Hidden Strike #2", isHidden = true),
                BossTestCase("[-10, -3, -20, -3]", "-10", "Hidden Strike #3", isHidden = true),
                BossTestCase("[8, 8, 8]", "null", "Hidden Strike #4", isHidden = true),
                BossTestCase("[42]", "null", "Hidden Strike #5", isHidden = true)
            )
        ),
        BossBattleRaid(
            bossId = "boss-first-unique",
            tag = "WEEKLY BOSS",
            title = "Cipher Keeper",
            challengeTitle = "First Unique Character",
            difficulty = "Easy",
            description = "Implement first_unique_char(s) to return the 0-based index of the first character that appears exactly once.",
            edgeCaseNotes = "Return -1 if every character repeats or if the string is empty.",
            sampleInput = "\"edusync\"",
            sampleExpected = "0",
            starterCode = "def first_unique_char(s):\n    # Return index of first non-repeating character, or -1 if none\n    pass\n",
            functionName = "first_unique_char",
            hints = listOf(
                "Count how many times each character appears using a dictionary.",
                "Loop over s with enumerate(s) and return the first index whose count is 1.",
                "Return -1 after the loop finishes if no unique character was found."
            ),
            maxHp = 100,
            currentHp = 100,
            damagePerTest = 20,
            totalTests = 5,
            xpReward = 180,
            coinReward = 70,
            unlocked = true,
            testCases = listOf(
                BossTestCase("\"edusync\"", "0", "Sample Strike", isHidden = false),
                BossTestCase("\"leetcode\"", "0", "Hidden Strike #2", isHidden = true),
                BossTestCase("\"loveleetcode\"", "2", "Hidden Strike #3", isHidden = true),
                BossTestCase("\"aabbcc\"", "-1", "Hidden Strike #4", isHidden = true),
                BossTestCase("\"\"", "-1", "Hidden Strike #5", isHidden = true)
            )
        ),
        BossBattleRaid(
            bossId = "boss-merge-intervals",
            tag = "RAID BOSS",
            title = "Chronos Warden",
            challengeTitle = "Merge Overlapping Intervals",
            difficulty = "Hard",
            description = "Implement merge_intervals(intervals) to combine all overlapping [start, end] ranges into sorted non-overlapping intervals.",
            edgeCaseNotes = "Input intervals may be unsorted or touch at endpoints (e.g., [1, 4] and [4, 5] merge to [1, 5]). Return [] for an empty list.",
            sampleInput = "[[1, 3], [2, 6], [8, 10], [15, 18]]",
            sampleExpected = "[[1, 6], [8, 10], [15, 18]]",
            starterCode = "def merge_intervals(intervals):\n    # Return sorted list of merged non-overlapping [start, end] intervals\n    pass\n",
            functionName = "merge_intervals",
            hints = listOf(
                "Handle empty input first: if not intervals: return [].",
                "Sort intervals by their start coordinate: intervals.sort(key=lambda x: x[0]).",
                "Compare each interval's start with merged[-1][1] and extend with max(end) when overlapping."
            ),
            maxHp = 100,
            currentHp = 100,
            damagePerTest = 20,
            totalTests = 5,
            xpReward = 350,
            coinReward = 140,
            unlocked = false,
            testCases = listOf(
                BossTestCase("[[1, 3], [2, 6], [8, 10], [15, 18]]", "[[1, 6], [8, 10], [15, 18]]", "Sample Strike", isHidden = false),
                BossTestCase("[[1, 4], [4, 5]]", "[[1, 5]]", "Hidden Strike #2", isHidden = true),
                BossTestCase("[[5, 7], [1, 3], [2, 6]]", "[[1, 7]]", "Hidden Strike #3", isHidden = true),
                BossTestCase("[[1, 2]]", "[[1, 2]]", "Hidden Strike #4", isHidden = true),
                BossTestCase("[]", "[]", "Hidden Strike #5", isHidden = true)
            )
        )
    )

    private val bossBestPassed = LinkedHashMap<String, Int>()
    private val bossDefeatedIds = LinkedHashSet<String>()
    private val bossAwardedIds = LinkedHashSet<String>()
    private val bossDrafts = LinkedHashMap<String, String>()
    private val _bossRaids = MutableStateFlow(seedBossRaids())
    val bossRaids: StateFlow<List<BossBattleRaid>> = _bossRaids.asStateFlow()

    fun findBossRaid(bossId: String): BossBattleRaid? =
        _bossRaids.value.find { it.bossId == bossId }

    fun getBossDraft(bossId: String): String? = bossDrafts[bossId]

    fun saveBossDraft(bossId: String, code: String, persistNow: Boolean = false, syncRemote: Boolean = false) {
        if (bossId.isBlank()) return
        bossDrafts[bossId] = code
        if (persistNow || syncRemote) persist()
        if (syncRemote && EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                Stage2RemoteApi.saveBossDraftRemote(bossId, code)
            }
        }
    }

    fun clearBossDraft(bossId: String) {
        bossDrafts.remove(bossId)
        persist()
    }

    private fun rebuildBossRaids(base: List<BossBattleRaid> = _bossRaids.value) {
        val src = if (base.isEmpty()) seedBossRaids() else base
        val defaultsById = seedBossRaids().associateBy { it.bossId }
        val activeDefeated = "boss-second-largest" in bossDefeatedIds
        _bossRaids.value = src.map { b ->
            val fallback = defaultsById[b.bossId]
            val best = maxOf(bossBestPassed[b.bossId] ?: 0, b.bestPassedCount)
            bossBestPassed[b.bossId] = best
            val defeated = (b.bossId in bossDefeatedIds) || b.isDefeated
            if (defeated) bossDefeatedIds += b.bossId
            val hp = if (defeated) 0 else (b.maxHp - best * b.damagePerTest).coerceAtLeast(0)
            b.copy(
                currentHp = hp,
                bestPassedCount = best,
                isDefeated = defeated,
                unlocked = if (b.bossId == "boss-merge-intervals") activeDefeated else true,
                lastDraft = bossDrafts[b.bossId] ?: b.lastDraft,
                testCases = if (b.testCases.isNotEmpty()) b.testCases else fallback?.testCases.orEmpty()
            )
        }
    }

    suspend fun syncBossRaids(): Result<List<BossBattleRaid>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchBossesRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { b ->
                    val mergedBest = maxOf(bossBestPassed[b.bossId] ?: 0, b.bestPassedCount)
                    bossBestPassed[b.bossId] = mergedBest
                    if (b.isDefeated) {
                        bossDefeatedIds += b.bossId
                        bossAwardedIds += b.bossId
                    }
                    if (!b.lastDraft.isNullOrBlank() && bossDrafts[b.bossId].isNullOrBlank()) {
                        bossDrafts[b.bossId] = b.lastDraft!!
                    }
                }
                rebuildBossRaids(list)
                persist()
                return Result.success(_bossRaids.value)
            }
        }
        rebuildBossRaids(seedBossRaids())
        return Result.success(_bossRaids.value)
    }

    suspend fun executeBossAction(
        bossId: String,
        sourceCode: String,
        sampleOnly: Boolean
    ): BossBattleResult {
        val list = _bossRaids.value
        val idx = list.indexOfFirst { it.bossId == bossId }.takeIf { it >= 0 } ?: 0
        val boss = list[idx]
        val nextBossId = list.getOrNull(idx + 1)?.bossId
        val prevHp = boss.currentHp
        saveBossDraft(bossId, sourceCode, persistNow = true, syncRemote = false)

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.executeBossActionRemote(bossId, sourceCode, sampleOnly)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (!sampleOnly && res.status != BossBattleStatus.ERROR) {
                    val best = maxOf(bossBestPassed[bossId] ?: 0, res.passedCount)
                    bossBestPassed[bossId] = best
                    if (res.isDefeated) {
                        bossDefeatedIds += bossId
                        bossAwardedIds += bossId
                    }
                    rebuildBossRaids()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404") &&
                !msg.contains("500") &&
                !msg.contains("unexpected error", ignoreCase = true) &&
                !msg.contains("database error", ignoreCase = true)
            ) {
                return BossBattleResult(
                    status = BossBattleStatus.ERROR,
                    previousHp = prevHp,
                    newHp = prevHp,
                    maxHp = boss.maxHp,
                    errorType = "ConnectionError",
                    feedback = if (msg.isNotBlank()) {
                        "Raid server error: ${msg.take(220)}"
                    } else {
                        "Couldn't reach the raid server. Your draft is safe — try again."
                    },
                    nextBossId = nextBossId
                )
            }
        }

        // Fallback: live real Python 3.10 function-level execution via deployed /api/compiler/execute (Piston)
        val allCases = boss.testCases.ifEmpty {
            seedBossRaids().find { it.bossId == bossId }?.testCases.orEmpty()
        }
        val cases = if (sampleOnly) allCases.filter { !it.isHidden } else allCases

        detectUnsafePython(sourceCode)?.let { warning ->
            return BossBattleResult(
                status = BossBattleStatus.ERROR,
                previousHp = prevHp,
                newHp = prevHp,
                maxHp = boss.maxHp,
                totalCount = cases.size,
                isDefeated = boss.isDefeated,
                alreadyDefeated = boss.isDefeated,
                errorType = "RestrictedImport",
                feedback = warning,
                nextBossId = nextBossId
            )
        }
        if (!EduSyncApiClient.hasToken()) {
            return BossBattleResult(
                status = BossBattleStatus.ERROR,
                previousHp = prevHp,
                newHp = prevHp,
                maxHp = boss.maxHp,
                totalCount = cases.size,
                isDefeated = boss.isDefeated,
                alreadyDefeated = boss.isDefeated,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your code against the boss in the Python sandbox.",
                nextBossId = nextBossId
            )
        }

        val prefix = "import json\n"
        val casesJson = "[" + cases.joinToString(",") { tc ->
            val inpEsc = tc.inputJson.replace("\\", "\\\\").replace("\"", "\\\"")
            val expEsc = tc.expectedJson.replace("\\", "\\\\").replace("\"", "\\\"")
            "{\"input_json\":\"$inpEsc\",\"expected_json\":\"$expEsc\"}"
        } + "]"
        val casesLiteral = "'" + casesJson.replace("\\", "\\\\").replace("'", "\\'") + "'"
        val harness = buildString {
            append(prefix)
            append(sourceCode)
            appendLine()
            appendLine("_cases = json.loads($casesLiteral)")
            appendLine("_res = []")
            appendLine("for _tc in _cases:")
            appendLine("    inp = json.loads(_tc['input_json'])")
            appendLine("    exp = json.loads(_tc['expected_json'])")
            appendLine("    try:")
            appendLine("        act = ${boss.functionName}(inp)")
            appendLine("        _res.append({'passed': bool(act == exp), 'actual': json.dumps(act)})")
            appendLine("    except Exception as _e:")
            appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
            appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
        }

        val exec = Stage2RemoteApi.executeCode("python", harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val parsed = parsePythonError(stderr)
                    return@fold BossBattleResult(
                        status = BossBattleStatus.ERROR,
                        previousHp = prevHp,
                        newHp = prevHp,
                        maxHp = boss.maxHp,
                        totalCount = cases.size,
                        isDefeated = boss.isDefeated,
                        alreadyDefeated = boss.isDefeated,
                        errorType = parsed.first,
                        lineNumber = parsed.second?.let { (it - 1).coerceAtLeast(1) },
                        feedback = parsed.third,
                        nextBossId = nextBossId
                    )
                }
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                    ?.removePrefix("__EDUSYNC_JSON__")
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)
                val strikes = cases.mapIndexed { i, tc ->
                    val row = parsedRows.getOrNull(i)
                    val ok = row?.first == true
                    val actual = row?.second ?: "—"
                    BossStrikeResult(
                        index = i + 1,
                        label = tc.label,
                        isHidden = tc.isHidden,
                        passed = ok,
                        damageDealt = if (!sampleOnly && ok) boss.damagePerTest else 0,
                        input = if (tc.isHidden) "" else tc.inputJson,
                        expected = if (tc.isHidden) "" else tc.expectedJson,
                        actual = if (tc.isHidden) "" else actual
                    )
                }
                val passedCount = strikes.count { it.passed }

                if (sampleOnly) {
                    val ok = passedCount == cases.size && cases.isNotEmpty()
                    return@fold BossBattleResult(
                        status = if (ok) BossBattleStatus.SAMPLE_PASSED else BossBattleStatus.SAMPLE_FAILED,
                        previousHp = prevHp,
                        newHp = prevHp,
                        maxHp = boss.maxHp,
                        damageDealt = 0,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        isDefeated = boss.isDefeated,
                        alreadyDefeated = boss.isDefeated,
                        feedback = if (ok) "Sample check passed! Tap Attack Boss to run all 5 strikes." else "Sample output didn't match expected value. Review the comparison below.",
                        nextBossId = nextBossId,
                        tests = strikes
                    )
                }

                val prevBest = bossBestPassed[bossId] ?: 0
                val newBest = maxOf(prevBest, passedCount)
                val alreadyDefeated = bossId in bossDefeatedIds
                val defeatedNow = passedCount == allCases.size || alreadyDefeated
                val firstDefeat = defeatedNow && bossId !in bossAwardedIds
                bossBestPassed[bossId] = newBest
                if (defeatedNow) bossDefeatedIds += bossId
                if (firstDefeat) bossAwardedIds += bossId
                val newHp = if (defeatedNow) 0 else (boss.maxHp - newBest * boss.damagePerTest).coerceAtLeast(0)
                rebuildBossRaids()
                persist()

                val xpAwarded = if (firstDefeat) {
                    SessionRepository.awardXpAndCoins(boss.xpReward, boss.coinReward)
                    boss.xpReward
                } else 0
                val damageDealt = passedCount * boss.damagePerTest
                val status = when {
                    passedCount == allCases.size && allCases.isNotEmpty() -> BossBattleStatus.VICTORY
                    passedCount > 0 -> BossBattleStatus.PARTIAL_DAMAGE
                    else -> BossBattleStatus.FAILED
                }
                val feedback = when (status) {
                    BossBattleStatus.VICTORY -> if (firstDefeat) "Boss Defeated! +${boss.xpReward} XP earned." else "Already defeated • Replay cleared!"
                    BossBattleStatus.PARTIAL_DAMAGE -> "Boss Hit! $passedCount / ${allCases.size} Strikes Landed ($damageDealt HP dealt)"
                    else -> "Attack Missed (0 / ${allCases.size} Passed)"
                }
                BossBattleResult(
                    status = status,
                    previousHp = prevHp,
                    newHp = newHp,
                    maxHp = boss.maxHp,
                    damageDealt = damageDealt,
                    passedCount = passedCount,
                    totalCount = allCases.size,
                    isDefeated = defeatedNow,
                    alreadyDefeated = alreadyDefeated,
                    xpAwarded = xpAwarded,
                    feedback = feedback,
                    nextBossId = nextBossId,
                    tests = strikes
                )
            },
            onFailure = { err ->
                BossBattleResult(
                    status = BossBattleStatus.ERROR,
                    previousHp = prevHp,
                    newHp = prevHp,
                    maxHp = boss.maxHp,
                    totalCount = cases.size,
                    isDefeated = boss.isDefeated,
                    alreadyDefeated = boss.isDefeated,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the Python sandbox. Try again.",
                    nextBossId = nextBossId
                )
            }
        )
    }

    // =========================================================
    // Stage 2 — Coding Arena (Multi-language Piston Judge + XP)
    // =========================================================

    private fun seedArenaProblems(): List<ArenaProblem> = listOf(
        ArenaProblem(
            problemId = "two-sum",
            title = "Two Sum",
            difficulty = "Easy",
            xpReward = 100,
            coinReward = 50,
            description = "Given a list of integers nums and an integer target, return the indices [i, j] of two distinct numbers that add up to target.",
            constraints = listOf(
                "Do not use the same element twice (i != j).",
                "Exactly one valid answer exists for each input.",
                "Return the pair in ascending index order [i, j]."
            ),
            examples = listOf(
                ArenaExample("nums = [2, 7, 11, 15], target = 9", "[0, 1]", "nums[0] + nums[1] = 2 + 7 = 9."),
                ArenaExample("nums = [3, 2, 4], target = 6", "[1, 2]")
            ),
            supportedLanguages = listOf("python", "javascript"),
            starterCodeByLang = mapOf(
                "python" to "def twoSum(nums, target):\n    # Return indices [i, j] such that nums[i] + nums[j] == target\n    pass\n",
                "javascript" to "function twoSum(nums, target) {\n    // Return indices [i, j] such that nums[i] + nums[j] === target\n    return [];\n}\n"
            ),
            functionName = "twoSum",
            hints = listOf(
                "Store each number's index in a dictionary / Map as you scan the list.",
                "For each element x, compute complement = target - x and check if it was seen before."
            ),
            sampleCount = 2,
            hiddenCount = 2,
            testCases = listOf(
                ArenaTestCase("[[2, 7, 11, 15], 9]", "[0, 1]", "Sample #1", false),
                ArenaTestCase("[[3, 2, 4], 6]", "[1, 2]", "Sample #2", false),
                ArenaTestCase("[[3, 3], 6]", "[0, 1]", "Hidden Case #1", true),
                ArenaTestCase("[[-3, 4, 3, 90], 0]", "[0, 2]", "Hidden Case #2", true)
            )
        ),
        ArenaProblem(
            problemId = "reverse-string",
            title = "Reverse String",
            difficulty = "Easy",
            xpReward = 75,
            coinReward = 35,
            description = "Write a function that accepts a string s and returns a new string with all characters in reverse order.",
            constraints = listOf(
                "Preserve character casing exactly.",
                "Handle empty strings safely."
            ),
            examples = listOf(
                ArenaExample("s = \"hello\"", "\"olleh\""),
                ArenaExample("s = \"Hannah\"", "\"hannaH\"")
            ),
            supportedLanguages = listOf("python", "javascript"),
            starterCodeByLang = mapOf(
                "python" to "def reverseString(s):\n    # Return the reversed string\n    pass\n",
                "javascript" to "function reverseString(s) {\n    // Return the reversed string\n    return \"\";\n}\n"
            ),
            functionName = "reverseString",
            hints = listOf(
                "In Python, slice with step -1: s[::-1].",
                "In JavaScript, split into characters, reverse, and join back."
            ),
            sampleCount = 2,
            hiddenCount = 2,
            testCases = listOf(
                ArenaTestCase("[\"hello\"]", "\"olleh\"", "Sample #1", false),
                ArenaTestCase("[\"Hannah\"]", "\"hannaH\"", "Sample #2", false),
                ArenaTestCase("[\"a\"]", "\"a\"", "Hidden Case #1", true),
                ArenaTestCase("[\"\"]", "\"\"", "Hidden Case #2", true)
            )
        ),
        ArenaProblem(
            problemId = "factorial",
            title = "Factorial",
            difficulty = "Medium",
            xpReward = 120,
            coinReward = 60,
            description = "Given a non-negative integer n, return n! (the product of all positive integers up to n).",
            constraints = listOf(
                "0 <= n <= 15",
                "By definition, factorial(0) == 1."
            ),
            examples = listOf(
                ArenaExample("n = 5", "120", "5 * 4 * 3 * 2 * 1 = 120."),
                ArenaExample("n = 3", "6")
            ),
            supportedLanguages = listOf("python", "javascript"),
            starterCodeByLang = mapOf(
                "python" to "def factorial(n):\n    # Return n! for non-negative integer n\n    pass\n",
                "javascript" to "function factorial(n) {\n    // Return n! for non-negative integer n\n    return 1;\n}\n"
            ),
            functionName = "factorial",
            hints = listOf(
                "Base case: when n <= 1, return 1.",
                "Recursive step: return n * factorial(n - 1) (or multiply in a loop from 2 to n)."
            ),
            sampleCount = 2,
            hiddenCount = 2,
            testCases = listOf(
                ArenaTestCase("[5]", "120", "Sample #1", false),
                ArenaTestCase("[3]", "6", "Sample #2", false),
                ArenaTestCase("[0]", "1", "Hidden Case #1", true),
                ArenaTestCase("[7]", "5040", "Hidden Case #2", true)
            )
        ),
        ArenaProblem(
            problemId = "max-subarray",
            title = "Maximum Subarray",
            difficulty = "Hard",
            xpReward = 180,
            coinReward = 85,
            description = "Given an integer array nums, find the contiguous non-empty subarray with the largest sum and return its sum.",
            constraints = listOf(
                "1 <= len(nums) <= 10000",
                "Array may contain all negative integers."
            ),
            examples = listOf(
                ArenaExample("nums = [-2, 1, -3, 4, -1, 2, 1, -5, 4]", "6", "Subarray [4, -1, 2, 1] has sum 6."),
                ArenaExample("nums = [1]", "1")
            ),
            supportedLanguages = listOf("python", "javascript"),
            starterCodeByLang = mapOf(
                "python" to "def maxSubArray(nums):\n    # Return the largest contiguous subarray sum\n    pass\n",
                "javascript" to "function maxSubArray(nums) {\n    // Return the largest contiguous subarray sum\n    return 0;\n}\n"
            ),
            functionName = "maxSubArray",
            hints = listOf(
                "Initialize both current and best sums to nums[0] so all-negative lists work.",
                "At each element x: cur = max(x, cur + x) and best = max(best, cur)."
            ),
            sampleCount = 2,
            hiddenCount = 2,
            testCases = listOf(
                ArenaTestCase("[[-2, 1, -3, 4, -1, 2, 1, -5, 4]]", "6", "Sample #1", false),
                ArenaTestCase("[[1]]", "1", "Sample #2", false),
                ArenaTestCase("[[-5, -2, -9]]", "-2", "Hidden Case #1", true),
                ArenaTestCase("[[5, 4, -1, 7, 8]]", "23", "Hidden Case #2", true)
            )
        )
    )

    private val arenaSolvedIds = LinkedHashSet<String>()
    private val arenaAwardedIds = LinkedHashSet<String>()
    private val arenaDrafts = LinkedHashMap<String, String>() // key = "$problemId|$lang"
    private val _arenaProblems = MutableStateFlow(seedArenaProblems())
    val arenaProblems: StateFlow<List<ArenaProblem>> = _arenaProblems.asStateFlow()

    fun findArenaProblem(problemId: String): ArenaProblem? =
        _arenaProblems.value.find { it.problemId == problemId }

    fun getArenaDraft(problemId: String, lang: String): String? =
        arenaDrafts["$problemId|${lang.lowercase()}"]

    fun saveArenaDraft(problemId: String, lang: String, code: String, persistNow: Boolean = false) {
        if (problemId.isBlank()) return
        arenaDrafts["$problemId|${lang.lowercase()}"] = code
        if (persistNow) persist()
    }

    fun clearArenaDraft(problemId: String, lang: String) {
        arenaDrafts.remove("$problemId|${lang.lowercase()}")
        persist()
    }

    private fun detectUnsafeJs(code: String): String? {
        val lower = code.lowercase()
        val blocked = listOf("require(", "import ", "child_process", "process.", "fs.", "fetch(", "xmlhttprequest", "eval(", "new function(")
        val hit = blocked.firstOrNull { lower.contains(it) }
        return hit?.let { "Restricted JavaScript API detected (`$it`). Pure algorithm code only." }
    }

    private fun rebuildArenaProblems(base: List<ArenaProblem> = _arenaProblems.value) {
        val src = if (base.isEmpty()) seedArenaProblems() else base
        val defaultsById = seedArenaProblems().associateBy { it.problemId }
        _arenaProblems.value = src.map { p ->
            val fallback = defaultsById[p.problemId]
            p.copy(
                isSolved = p.problemId in arenaSolvedIds || p.isSolved,
                testCases = if (p.testCases.isNotEmpty()) p.testCases else fallback?.testCases.orEmpty()
            )
        }
    }

    suspend fun syncArenaProblems(): Result<List<ArenaProblem>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchArenaProblemsRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { if (it.isSolved) { arenaSolvedIds += it.problemId; arenaAwardedIds += it.problemId } }
                rebuildArenaProblems(list)
                persist()
                return Result.success(_arenaProblems.value)
            }
        }
        rebuildArenaProblems(seedArenaProblems())
        return Result.success(_arenaProblems.value)
    }

    suspend fun judgeArenaProblem(
        problemId: String,
        language: String,
        sourceCode: String,
        sampleOnly: Boolean
    ): ArenaJudgeResult {
        val lang = language.trim().lowercase()
        val list = _arenaProblems.value
        val idx = list.indexOfFirst { it.problemId == problemId }.takeIf { it >= 0 } ?: 0
        val problem = list[idx]
        val nextProblemId = list.getOrNull(idx + 1)?.problemId
        saveArenaDraft(problemId, lang, sourceCode, persistNow = true)

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.judgeArenaRemote(problemId, lang, sourceCode, sampleOnly)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (!sampleOnly && res.status == ArenaRunStatus.PASSED) {
                    arenaSolvedIds += problemId
                    arenaAwardedIds += problemId
                    rebuildArenaProblems()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404") &&
                !msg.contains("500") &&
                !msg.contains("unexpected error", ignoreCase = true) &&
                !msg.contains("database error", ignoreCase = true)
            ) {
                return ArenaJudgeResult(
                    status = ArenaRunStatus.ERROR,
                    passedCount = 0,
                    totalCount = if (sampleOnly) problem.sampleCount else problem.testCases.size,
                    errorType = "ConnectionError",
                    feedback = if (msg.isNotBlank()) {
                        "Judge error: ${msg.take(220)}"
                    } else {
                        "Couldn't reach the judge server. Your code is safe — try again."
                    },
                    nextProblemId = nextProblemId
                )
            }
        }

        val allCases = problem.testCases.ifEmpty {
            seedArenaProblems().find { it.problemId == problemId }?.testCases.orEmpty()
        }
        val cases = if (sampleOnly) allCases.filter { !it.isHidden } else allCases

        val unsafe = if (lang == "python") detectUnsafePython(sourceCode) else detectUnsafeJs(sourceCode)
        if (unsafe != null) {
            return ArenaJudgeResult(
                status = ArenaRunStatus.ERROR,
                passedCount = 0,
                totalCount = cases.size,
                errorType = "RestrictedImport",
                feedback = unsafe,
                nextProblemId = nextProblemId
            )
        }
        if (!EduSyncApiClient.hasToken()) {
            return ArenaJudgeResult(
                status = ArenaRunStatus.ERROR,
                passedCount = 0,
                totalCount = cases.size,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your solution in the sandbox.",
                nextProblemId = nextProblemId
            )
        }

        val casesJson = "[" + cases.joinToString(",") { tc ->
            val argsEsc = tc.argsJson.replace("\\", "\\\\").replace("\"", "\\\"")
            val expEsc = tc.expectedJson.replace("\\", "\\\\").replace("\"", "\\\"")
            "{\"args_json\":\"$argsEsc\",\"expected_json\":\"$expEsc\"}"
        } + "]"
        val casesPyLit = "'" + casesJson.replace("\\", "\\\\").replace("'", "\\'") + "'"
        val harness = if (lang == "python") {
            buildString {
                append("import json\n")
                append(sourceCode)
                appendLine()
                appendLine("_cases = json.loads($casesPyLit)")
                appendLine("_res = []")
                appendLine("for _tc in _cases:")
                appendLine("    args = json.loads(_tc['args_json'])")
                appendLine("    exp = json.loads(_tc['expected_json'])")
                appendLine("    try:")
                appendLine("        act = ${problem.functionName}(*args)")
                appendLine("        _res.append({'passed': bool(act == exp), 'actual': json.dumps(act)})")
                appendLine("    except Exception as _e:")
                appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
                appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
            }
        } else {
            val jsLit = "\"" + casesJson.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            buildString {
                append(sourceCode)
                appendLine()
                appendLine("const _cases = JSON.parse($jsLit);")
                appendLine("const _res = [];")
                appendLine("for (const _tc of _cases) {")
                appendLine("  const args = JSON.parse(_tc.args_json);")
                appendLine("  const exp = JSON.parse(_tc.expected_json);")
                appendLine("  try {")
                appendLine("    const act = ${problem.functionName}(...args);")
                appendLine("    _res.push({ passed: JSON.stringify(act) === JSON.stringify(exp), actual: JSON.stringify(act) });")
                appendLine("  } catch (e) {")
                appendLine("    _res.push({ passed: false, actual: (e && e.name ? e.name : 'Error') + ': ' + (e && e.message ? e.message : String(e)) });")
                appendLine("  }")
                appendLine("}")
                appendLine("console.log('__EDUSYNC_JSON__' + JSON.stringify(_res));")
            }
        }

        val exec = Stage2RemoteApi.executeCode(lang, harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val (errType, lineNo, msg) = if (lang == "python") {
                        val p = parsePythonError(stderr)
                        Triple(p.first, p.second?.let { (it - 1).coerceAtLeast(1) }, p.third)
                    } else {
                        Triple("RuntimeError", null, stderr.lineSequence().take(3).joinToString(" ").ifBlank { "Execution failed." })
                    }
                    return@fold ArenaJudgeResult(
                        status = ArenaRunStatus.ERROR,
                        passedCount = 0,
                        totalCount = cases.size,
                        errorType = errType,
                        lineNumber = lineNo,
                        feedback = msg,
                        nextProblemId = nextProblemId
                    )
                }
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                    ?.removePrefix("__EDUSYNC_JSON__")
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)
                val results = cases.mapIndexed { i, tc ->
                    val row = parsedRows.getOrNull(i)
                    val ok = row?.first == true
                    val actual = row?.second ?: "—"
                    ArenaTestResult(
                        index = i + 1,
                        label = tc.label,
                        isHidden = tc.isHidden,
                        passed = ok,
                        input = if (tc.isHidden) "" else tc.argsJson,
                        expected = if (tc.isHidden) "" else tc.expectedJson,
                        actual = if (tc.isHidden) "" else actual
                    )
                }
                val passedCount = results.count { it.passed }

                if (sampleOnly) {
                    val ok = passedCount == cases.size && cases.isNotEmpty()
                    return@fold ArenaJudgeResult(
                        status = if (ok) ArenaRunStatus.SAMPLE_PASSED else ArenaRunStatus.FAILED,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        feedback = if (ok) {
                            "Sample Cases Passed ($passedCount / ${cases.size}). Tap Submit to run hidden test cases & claim XP."
                        } else {
                            "Wrong Answer ($passedCount / ${cases.size} Sample Cases Passed)"
                        },
                        nextProblemId = nextProblemId,
                        tests = results
                    )
                }

                if (passedCount == allCases.size && allCases.isNotEmpty()) {
                    val first = problemId !in arenaAwardedIds
                    arenaSolvedIds += problemId
                    arenaAwardedIds += problemId
                    rebuildArenaProblems()
                    persist()
                    val xp = if (first) {
                        SessionRepository.awardXpAndCoins(problem.xpReward, problem.coinReward)
                        problem.xpReward
                    } else 0
                    ArenaJudgeResult(
                        status = ArenaRunStatus.PASSED,
                        passedCount = passedCount,
                        totalCount = allCases.size,
                        xpAwarded = xp,
                        alreadySolved = !first,
                        feedback = if (first) {
                            "Accepted! ($passedCount / ${allCases.size} Passed) • +${problem.xpReward} XP earned."
                        } else {
                            "Accepted! ($passedCount / ${allCases.size} Passed) • Already solved."
                        },
                        nextProblemId = nextProblemId,
                        tests = results
                    )
                } else {
                    ArenaJudgeResult(
                        status = ArenaRunStatus.FAILED,
                        passedCount = passedCount,
                        totalCount = allCases.size,
                        feedback = "Wrong Answer ($passedCount / ${allCases.size} Passed)",
                        nextProblemId = nextProblemId,
                        tests = results
                    )
                }
            },
            onFailure = { err ->
                ArenaJudgeResult(
                    status = ArenaRunStatus.ERROR,
                    passedCount = 0,
                    totalCount = cases.size,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the execution sandbox. Try again.",
                    nextProblemId = nextProblemId
                )
            }
        )
    }

    val bugChallenges = listOf(
        BugChallenge(
            id = "find-max",
            title = "Find Maximum Element in Array",
            description = "Find the largest number in a list of integers.",
            difficulty = "Easy",
            buggyCode = "def find_max(arr):\n    max_val = 0\n    for i in arr:\n        if i < max_val:\n            max_val = i\n    return max_val\n\nprint(find_max([3, 7, 2, 9, 4]))",
            bugLine = 4,
            bugExplanation = "The comparison operator `if i < max_val:` is inverted! It should be `if i > max_val:`.",
            hint = "Check the comparison operator inside the for loop: `<` vs `>`.",
            expectedOutput = "9"
        ),
        BugChallenge(
            id = "count-vowels",
            title = "Count Vowels in Sentence",
            description = "Count total vowel characters in a string.",
            difficulty = "Easy",
            buggyCode = "def count_vowels(s):\n    vowels = 'aeiou'\n    count = 0\n    for char in s:\n        if char in vowels:\n            count += 2\n    return count\n\nprint(count_vowels('hello world'))",
            bugLine = 6,
            bugExplanation = "Counter increments by 2 instead of 1 (`count += 2`).",
            hint = "Check how much `count` increases per vowel.",
            expectedOutput = "3"
        )
    )

    val puzzleItems = listOf(
        CodePuzzleItem(
            id = "fib-lock",
            doorTitle = "Fibonacci Password",
            story = "The ancient vault door requires a Fibonacci sequence function to release its magnetic lock.",
            clues = listOf(
                "0-based indexing: F(0) = 0, F(1) = 1.",
                "Rule: F(n) = F(n - 1) + F(n - 2) for n >= 2.",
                "Implement fib(n) returning the nth value, then print(fib(10))."
            ),
            initialCode = "def fib(n):\n    # Compute and return the nth Fibonacci number (F(0) = 0, F(1) = 1)\n    pass\n\n# Call fib(10) and print the unlocking key\n",
            expectedKey = "55"
        ),
        CodePuzzleItem(
            id = "cipher-lock",
            doorTitle = "Caesar Shift Password",
            story = "Decipher the encrypted gate password 'KHOOR' shifted backwards by 3 letters.",
            clues = listOf(
                "Shift every uppercase A-Z letter backwards by `shift` positions.",
                "Wrap around the alphabet (e.g., shifting 'A' back by 1 gives 'Z').",
                "Implement caesar_decode(text, shift) and print(caesar_decode('KHOOR', 3))."
            ),
            initialCode = "def caesar_decode(text, shift):\n    # Shift each uppercase A-Z letter backwards by `shift` with wrap-around\n    pass\n\n# Call caesar_decode('KHOOR', 3) and print the password\n",
            expectedKey = "HELLO"
        )
    )

    // =========================================================
    // Stage 2 — Output Predictor (Server-Checked + Persistent Streak)
    // =========================================================

    private data class SeedPredictorEntry(
        val id: String,
        val language: String,
        val filename: String,
        val difficulty: String, // "Easy" | "Medium" | "Hard"
        val code: String,
        val options: List<String>,
        val correctIndex: Int,
        val explanation: String,
        val xpReward: Int,
        val coinReward: Int
    )

    // All 10 snippets verified via isolated Python 3.10 (-I) subprocess.
    private val predictorCatalog = listOf(
        SeedPredictorEntry(
            id = "oq1",
            language = "Python",
            filename = "trace_slice.py",
            difficulty = "Easy",
            code = "x = [1, 2, 3]\nprint(x[::-1])",
            options = listOf("[1, 2, 3]", "[3, 2, 1]", "3", "SyntaxError"),
            correctIndex = 1,
            explanation = "Step 1: x holds [1, 2, 3].\nStep 2: Slicing [start:stop:step] with step = -1 walks backwards from the last element.\nResult: Returns a new reversed list [3, 2, 1] without mutating x.",
            xpReward = 25,
            coinReward = 10
        ),
        SeedPredictorEntry(
            id = "oq2",
            language = "Python",
            filename = "trace_cast.py",
            difficulty = "Easy",
            code = "a = '5' + '5'\nprint(int(a) * 2)",
            options = listOf("10", "55", "110", "25"),
            correctIndex = 2,
            explanation = "Step 1: '+' joins strings, so '5' + '5' becomes '55' (not 10).\nStep 2: int('55') converts it to integer 55.\nResult: 55 * 2 prints 110.",
            xpReward = 25,
            coinReward = 10
        ),
        SeedPredictorEntry(
            id = "oq3",
            language = "Python",
            filename = "trace_division.py",
            difficulty = "Easy",
            code = "print(type(1 / 2))",
            options = listOf("<class 'int'>", "<class 'float'>", "<class 'double'>", "0.5"),
            correctIndex = 1,
            explanation = "Step 1: In Python 3, true division '/' always yields a float (even for whole numbers).\nStep 2: 1 / 2 evaluates to 0.5.\nResult: type(0.5) prints <class 'float'>.",
            xpReward = 25,
            coinReward = 10
        ),
        SeedPredictorEntry(
            id = "oq4",
            language = "Python",
            filename = "trace_range.py",
            difficulty = "Easy",
            code = "for i in range(1, 5, 2):\n    print(i)",
            options = listOf("1\n3", "1\n2\n3\n4", "2\n4", "1\n3\n5"),
            correctIndex = 0,
            explanation = "Step 1: range(1, 5, 2) starts at 1, stops before 5, stepping by 2.\nStep 2: Generated values are 1 and 3 (5 is excluded).\nResult: Prints 1 then 3 on separate lines.",
            xpReward = 25,
            coinReward = 10
        ),
        SeedPredictorEntry(
            id = "oq5",
            language = "Python",
            filename = "trace_alias.py",
            difficulty = "Medium",
            code = "a = [1, 2]\nb = a\nb.append(3)\nprint(len(a), len(b))",
            options = listOf("2 3", "3 3", "2 2", "TypeError"),
            correctIndex = 1,
            explanation = "Step 1: b = a does NOT copy the list — both variables reference the same object.\nStep 2: b.append(3) mutates that shared list to [1, 2, 3].\nResult: Both len(a) and len(b) are 3, printing 3 3.",
            xpReward = 35,
            coinReward = 15
        ),
        SeedPredictorEntry(
            id = "oq6",
            language = "Python",
            filename = "trace_dict_get.py",
            difficulty = "Medium",
            code = "d = {'a': 1, 'b': 2}\nprint(d.get('c', 0) + d['a'])",
            options = listOf("KeyError", "0", "1", "3"),
            correctIndex = 2,
            explanation = "Step 1: d.get('c', 0) safely returns the default 0 instead of raising KeyError.\nStep 2: d['a'] evaluates to 1.\nResult: 0 + 1 prints 1.",
            xpReward = 35,
            coinReward = 15
        ),
        SeedPredictorEntry(
            id = "oq7",
            language = "Python",
            filename = "trace_default_arg.py",
            difficulty = "Medium",
            code = "def f(x, acc=[]):\n    acc.append(x)\n    return acc\nprint(f(1))\nprint(f(2))",
            options = listOf("[1]\n[2]", "[1]\n[1, 2]", "[1, 2]\n[1, 2]", "TypeError"),
            correctIndex = 1,
            explanation = "Step 1: Default mutable list acc=[] is created once when def f executes.\nStep 2: f(1) appends 1 and returns [1].\nStep 3: f(2) reuses that same list, printing [1, 2].",
            xpReward = 35,
            coinReward = 15
        ),
        SeedPredictorEntry(
            id = "oq8",
            language = "Python",
            filename = "trace_neg_slice.py",
            difficulty = "Hard",
            code = "nums = [10, 20, 30, 40]\nprint(nums[-3:-1])",
            options = listOf("[20, 30]", "[20, 30, 40]", "[10, 20]", "IndexError"),
            correctIndex = 0,
            explanation = "Step 1: Index -3 points to 20; index -1 points to 40.\nStep 2: Slice end index -1 is exclusive.\nResult: Returns [20, 30].",
            xpReward = 45,
            coinReward = 20
        ),
        SeedPredictorEntry(
            id = "oq9",
            language = "Python",
            filename = "trace_truthy.py",
            difficulty = "Hard",
            code = "print(bool(\"False\"), bool(\"\"), bool([]))",
            options = listOf("False False False", "True False False", "True True False", "ValueError"),
            correctIndex = 1,
            explanation = "Step 1: Any non-empty string (even \"False\") is truthy -> True.\nStep 2: Empty string \"\" and empty list [] are falsy -> False.\nResult: Prints True False False.",
            xpReward = 45,
            coinReward = 20
        ),
        SeedPredictorEntry(
            id = "oq10",
            language = "Python",
            filename = "trace_comp.py",
            difficulty = "Hard",
            code = "x = [i * i for i in range(4) if i % 2 == 0]\nprint(sum(x))",
            options = listOf("4", "10", "14", "6"),
            correctIndex = 0,
            explanation = "Step 1: range(4) produces 0, 1, 2, 3.\nStep 2: Even filter (i % 2 == 0) keeps 0 and 2.\nStep 3: Squares are [0, 4], and sum([0, 4]) prints 4.",
            xpReward = 45,
            coinReward = 20
        )
    )

    val outputQuestions = predictorCatalog.map {
        OutputPredictQuestion(it.id, it.code, it.options, it.correctIndex, it.explanation)
    }

    private var predictorCurrentStreak: Int = 0
    private var predictorBestStreak: Int = 0
    private var predictorLastSnippetId: String? = null
    private val predictorSolvedIds = LinkedHashSet<String>()
    private val predictorSeenIds = LinkedHashSet<String>()
    var predictorSession: PredictorCachedSession = PredictorCachedSession()

    private fun SeedPredictorEntry.toPublicDto(): PredictorSnippet = PredictorSnippet(
        snippetId = id,
        language = language,
        filename = filename,
        difficulty = difficulty,
        code = code,
        options = options,
        xpReward = xpReward,
        coinReward = coinReward,
        isSolved = id in predictorSolvedIds
    )

    suspend fun fetchNextPredictorSnippet(
        difficultyFilter: String,
        excludeId: String?
    ): Result<PredictorNextResult> {
        val backendDiff = when (difficultyFilter.trim().lowercase()) {
            "easy" -> "Easy"
            "normal", "medium" -> "Medium"
            "hard" -> "Hard"
            else -> "All"
        }
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchNextPredictorSnippetRemote(backendDiff, excludeId)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                predictorCurrentStreak = res.currentStreak
                predictorBestStreak = maxOf(predictorBestStreak, res.bestStreak)
                res.snippet?.let {
                    predictorLastSnippetId = it.snippetId
                    predictorSeenIds += it.snippetId
                    if (it.isSolved) predictorSolvedIds += it.snippetId
                }
                persist()
                return Result.success(res)
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return Result.failure(remote.exceptionOrNull() ?: Exception("Connection failed"))
            }
        }

        val pool = predictorCatalog.filter {
            backendDiff == "All" || it.difficulty.equals(backendDiff, ignoreCase = true)
        }
        val pick = pool.firstOrNull { it.id !in predictorSeenIds && it.id != excludeId }
            ?: pool.firstOrNull { it.id != excludeId && it.id != predictorLastSnippetId }
            ?: pool.firstOrNull { it.id != excludeId }
            ?: pool.firstOrNull()

        if (pick != null) {
            predictorLastSnippetId = pick.id
            predictorSeenIds += pick.id
            persist()
        }

        return Result.success(
            PredictorNextResult(
                snippet = pick?.toPublicDto(),
                currentStreak = predictorCurrentStreak,
                bestStreak = predictorBestStreak,
                solvedCount = predictorSolvedIds.size,
                totalCount = predictorCatalog.size
            )
        )
    }

    suspend fun submitPredictorAnswer(
        snippetId: String,
        selectedIndex: Int
    ): Result<PredictorSubmitResult> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.submitPredictorAnswerRemote(snippetId, selectedIndex)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                predictorCurrentStreak = res.streak
                predictorBestStreak = maxOf(predictorBestStreak, res.bestStreak)
                predictorSeenIds += snippetId
                if (res.isCorrect) predictorSolvedIds += snippetId
                persist()
                if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                return Result.success(res)
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return Result.failure(remote.exceptionOrNull() ?: Exception("Connection failed"))
            }
        }

        val entry = predictorCatalog.find { it.id == snippetId }
            ?: return Result.failure(Exception("Snippet not found"))
        val isCorrect = selectedIndex == entry.correctIndex
        val prevStreak = predictorCurrentStreak
        val firstSolve = isCorrect && (snippetId !in predictorSolvedIds)
        predictorSeenIds += snippetId
        if (isCorrect) {
            predictorCurrentStreak += 1
            predictorBestStreak = maxOf(predictorBestStreak, predictorCurrentStreak)
            predictorSolvedIds += snippetId
        } else {
            predictorCurrentStreak = 0
        }
        val xpAwarded = if (firstSolve) {
            SessionRepository.awardXpAndCoins(entry.xpReward, entry.coinReward)
            entry.xpReward
        } else 0
        persist()

        return Result.success(
            PredictorSubmitResult(
                isCorrect = isCorrect,
                correctIndex = entry.correctIndex,
                correctOption = entry.options[entry.correctIndex],
                explanation = entry.explanation,
                streak = predictorCurrentStreak,
                bestStreak = predictorBestStreak,
                previousStreak = prevStreak,
                xpAwarded = xpAwarded,
                alreadySolved = isCorrect && !firstSolve,
                solvedCount = predictorSolvedIds.size,
                totalCount = predictorCatalog.size
            )
        )
    }

    suspend fun skipPredictorSnippet(snippetId: String): Pair<Int, Int> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.skipPredictorSnippetRemote(snippetId)
            if (remote.isSuccess) {
                val (st, best) = remote.getOrThrow()
                predictorCurrentStreak = st
                predictorBestStreak = maxOf(predictorBestStreak, best)
                predictorSeenIds += snippetId
                persist()
                return st to predictorBestStreak
            }
        }
        predictorCurrentStreak = 0
        predictorSeenIds += snippetId
        persist()
        return 0 to predictorBestStreak
    }

    // =========================================================
    // Stage 2 — Code Playground (Drafts + Live Multi-Lang Runner)
    // =========================================================

    private var playgroundRunsCount: Int = 0
    private val playgroundDrafts = LinkedHashMap<String, String>()
    var playgroundSession: PlaygroundCachedSession = PlaygroundCachedSession()

    fun defaultPlaygroundCode(lang: String): String = when (lang.trim().lowercase()) {
        "javascript" -> "console.log('Hello, EduSync Playground!');\n"
        "cpp" -> "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, EduSync Playground!\" << std::endl;\n    return 0;\n}\n"
        else -> "print('Hello, EduSync Playground!')\n"
    }

    fun playgroundTemplates(lang: String): List<PlaygroundTemplate> = when (lang.trim().lowercase()) {
        "javascript" -> listOf(
            PlaygroundTemplate(
                "Hello World",
                "Basic console output",
                "console.log('Hello, EduSync Playground!');\n"
            ),
            PlaygroundTemplate(
                "Loops & Arrays",
                "Map and sum values",
                "const nums = [1, 2, 3, 4, 5];\nconst squares = nums.map(n => n * n);\nconsole.log('Squares:', squares.join(', '));\n"
            ),
            PlaygroundTemplate(
                "Functions",
                "Reusable helper function",
                "function greet(name) {\n  return `Welcome, ${'$'}{name}!`;\n}\n\nconsole.log(greet('Developer'));\n"
            ),
            PlaygroundTemplate(
                "Input (stdin)",
                "Read line from stdin",
                "const fs = require('fs');\nconst input = fs.readFileSync(0, 'utf8').trim();\nconsole.log('You typed:', input || '(empty)');\n",
                sampleStdin = "EduSync"
            )
        )
        "cpp" -> listOf(
            PlaygroundTemplate(
                "Hello World",
                "Standard cout example",
                "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, EduSync Playground!\" << std::endl;\n    return 0;\n}\n"
            ),
            PlaygroundTemplate(
                "Loops",
                "Sum numbers 1 to 5",
                "#include <iostream>\n\nint main() {\n    int sum = 0;\n    for (int i = 1; i <= 5; ++i) {\n        sum += i;\n    }\n    std::cout << \"Sum: \" << sum << std::endl;\n    return 0;\n}\n"
            ),
            PlaygroundTemplate(
                "Functions",
                "Clean helper function",
                "#include <iostream>\n\nint square(int x) {\n    return x * x;\n}\n\nint main() {\n    std::cout << \"7^2 = \" << square(7) << std::endl;\n    return 0;\n}\n"
            ),
            PlaygroundTemplate(
                "Input (stdin)",
                "Read using std::cin",
                "#include <iostream>\n#include <string>\n\nint main() {\n    std::string name;\n    std::getline(std::cin, name);\n    std::cout << \"Hello, \" << (name.empty() ? \"Guest\" : name) << \"!\" << std::endl;\n    return 0;\n}\n",
                sampleStdin = "EduSync"
            )
        )
        else -> listOf(
            PlaygroundTemplate(
                "Hello World",
                "Basic print statement",
                "print('Hello, EduSync Playground!')\n"
            ),
            PlaygroundTemplate(
                "Loops",
                "Iterate with range()",
                "total = 0\nfor i in range(1, 6):\n    total += i\nprint('Sum:', total)\n"
            ),
            PlaygroundTemplate(
                "Functions",
                "Define & call a function",
                "def greet(name):\n    return f'Welcome, {name}!'\n\nprint(greet('Developer'))\n"
            ),
            PlaygroundTemplate(
                "Input (stdin)",
                "Read using input()",
                "name = input()\nprint(f'Hello, {name}!')\n",
                sampleStdin = "EduSync"
            )
        )
    }

    fun getPlaygroundDraft(lang: String): String {
        val k = lang.trim().lowercase()
        return playgroundDrafts[k] ?: playgroundSession.drafts[k] ?: defaultPlaygroundCode(k)
    }

    fun savePlaygroundDraft(lang: String, code: String, persistNow: Boolean = false) {
        val k = lang.trim().lowercase()
        playgroundDrafts[k] = code
        playgroundSession.drafts[k] = code
        if (persistNow) persist()
    }

    fun getPlaygroundRunsCount(): Int = maxOf(playgroundRunsCount, playgroundSession.runsCount)

    suspend fun runPlaygroundCode(
        lang: String,
        sourceCode: String,
        stdin: String
    ): PlaygroundRunResult {
        val normLang = lang.trim().lowercase()
        savePlaygroundDraft(normLang, sourceCode, persistNow = true)

        if (sourceCode.trim().isEmpty()) {
            return PlaygroundRunResult(
                status = PlaygroundOutputStatus.ERROR,
                language = normLang,
                stderr = "Write some code before running.",
                exitCode = 1,
                runsCount = getPlaygroundRunsCount(),
                errorType = "EmptyCode"
            )
        }

        if (normLang == "python") {
            detectUnsafePython(sourceCode)?.let { warning ->
                return PlaygroundRunResult(
                    status = PlaygroundOutputStatus.ERROR,
                    language = normLang,
                    stderr = warning,
                    exitCode = 1,
                    runsCount = getPlaygroundRunsCount(),
                    errorType = "RestrictedImport",
                    message = warning
                )
            }
        }

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.runPlaygroundRemote(normLang, sourceCode, stdin)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                playgroundRunsCount = maxOf(playgroundRunsCount, res.runsCount)
                playgroundSession = playgroundSession.copy(
                    runsCount = playgroundRunsCount,
                    lastResult = res
                )
                persist()
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404") && !msg.contains("Not Found", ignoreCase = true)) {
                return PlaygroundRunResult(
                    status = PlaygroundOutputStatus.UNAVAILABLE,
                    language = normLang,
                    exitCode = -1,
                    runsCount = getPlaygroundRunsCount(),
                    errorType = "NetworkError",
                    message = "Couldn't reach the execution sandbox right now. Your code is safe — try again."
                )
            }
        }

        // Fallback to live /api/compiler/execute (Wandbox -> Codapi -> Piston)
        val startNs = System.nanoTime()
        val apiLang = when (normLang) {
            "cpp", "c++" -> "cpp"
            "javascript" -> "javascript"
            else -> "python"
        }
        val exec = Stage2RemoteApi.executeCode(apiLang, sourceCode, stdin, null)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        return exec.fold(
            onSuccess = { r ->
                val cap = 8192
                val out = r.stdout.take(cap)
                val err = r.stderr.take((cap - out.length).coerceAtLeast(1024))
                playgroundRunsCount += 1
                val isOk = r.exitCode == 0
                val errType = if (isOk) null else when {
                    normLang == "cpp" && err.contains("error:", ignoreCase = true) -> "Compile Error"
                    normLang == "python" && err.contains("SyntaxError") -> "Syntax Error"
                    err.contains("timeout", ignoreCase = true) || err.contains("timed out", ignoreCase = true) -> "Timed Out"
                    else -> "Runtime Error"
                }
                val result = PlaygroundRunResult(
                    status = if (isOk) PlaygroundOutputStatus.SUCCESS else PlaygroundOutputStatus.ERROR,
                    language = normLang,
                    stdout = out,
                    stderr = err,
                    exitCode = r.exitCode,
                    executionTimeMs = elapsedMs,
                    runsCount = playgroundRunsCount,
                    errorType = errType
                )
                playgroundSession = playgroundSession.copy(
                    runsCount = playgroundRunsCount,
                    lastResult = result
                )
                persist()
                result
            },
            onFailure = { e ->
                PlaygroundRunResult(
                    status = PlaygroundOutputStatus.UNAVAILABLE,
                    language = normLang,
                    exitCode = -1,
                    executionTimeMs = elapsedMs,
                    runsCount = getPlaygroundRunsCount(),
                    errorType = "RuntimeUnavailable",
                    message = "The ${normLang.replaceFirstChar { it.uppercase() }} sandbox is currently unavailable (${e.message?.take(80) ?: "offline"})."
                )
            }
        )
    }

    private fun seedCourses(): List<LanguageCourse> = listOf(
        LanguageCourse(
            id = "c",
            title = "C Programming Mastery",
            description = "Fundamentals of C programming — the foundation of modern systems languages.",
            difficulty = "Beginner",
            duration = "6 Weeks",
            totalCredits = 500,
            modules = listOf(
                CourseModuleTopic(
                    "c_1",
                    "Introduction to C",
                    listOf("History", "Environment", "First Program"),
                    30,
                    summary = "Set up a C compiler, understand the compilation pipeline, and write your first main() program.",
                    codeSnippet = "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, EduSync!\\n\");\n    return 0;\n}"
                ),
                CourseModuleTopic(
                    "c_2",
                    "Variables & Data Types",
                    listOf("Types", "Constants", "Type Casting"),
                    40,
                    summary = "Work with int, float, double, char, const qualifiers, and explicit type conversions safely.",
                    codeSnippet = "int score = 95;\nconst float weight = 0.5f;\ndouble weighted = (double)score * weight;\nprintf(\"%.1f\\n\", weighted);"
                ),
                CourseModuleTopic(
                    "c_3",
                    "Operators & Control Flow",
                    listOf("Loops", "Switch", "Bitwise"),
                    50,
                    summary = "Control execution using for/while loops, switch statements, and bitwise masks.",
                    codeSnippet = "for (int i = 1; i <= 5; i++) {\n    if (i & 1) printf(\"%d odd\\n\", i);\n}"
                ),
                CourseModuleTopic(
                    "c_4",
                    "Pointers & Memory",
                    listOf("Pointer Basics", "malloc/free", "Arrays"),
                    65,
                    summary = "Understand memory addresses, pointer arithmetic, dynamic allocation with malloc, and freeing heap memory.",
                    codeSnippet = "int *arr = malloc(3 * sizeof(int));\nif (arr != NULL) {\n    arr[0] = 10;\n    free(arr);\n}"
                )
            )
        ),
        LanguageCourse(
            id = "cpp",
            title = "C++ Object-Oriented Programming",
            description = "Master OOP concepts, inheritance, polymorphism, templates, and the STL.",
            difficulty = "Intermediate",
            duration = "5 Weeks",
            totalCredits = 600,
            modules = listOf(
                CourseModuleTopic(
                    "cpp_1",
                    "C++ Basics & I/O",
                    listOf("Namespaces", "cin/cout", "References"),
                    35,
                    summary = "Use standard streams, namespaces, and references to write cleaner, safer C++ code.",
                    codeSnippet = "#include <iostream>\n\nint main() {\n    int x = 10;\n    int& ref = x;\n    ref += 5;\n    std::cout << x << '\\n';\n}"
                ),
                CourseModuleTopic(
                    "cpp_2",
                    "OOP Fundamentals",
                    listOf("Classes", "Constructors", "Encapsulation"),
                    45,
                    summary = "Design reusable classes with constructors, member initializer lists, and private invariants.",
                    codeSnippet = "class Counter {\n    int value = 0;\npublic:\n    void inc() { ++value; }\n    int get() const { return value; }\n};"
                ),
                CourseModuleTopic(
                    "cpp_3",
                    "Inheritance & Polymorphism",
                    listOf("Virtual Functions", "Override"),
                    60,
                    summary = "Build extensible hierarchies using virtual methods, override checks, and base pointers.",
                    codeSnippet = "struct Shape {\n    virtual double area() const = 0;\n    virtual ~Shape() = default;\n};\nstruct Square : Shape {\n    double s;\n    double area() const override { return s * s; }\n};"
                ),
                CourseModuleTopic(
                    "cpp_4",
                    "STL Containers & Algorithms",
                    listOf("Vector", "Map", "Sort"),
                    65,
                    summary = "Leverage std::vector, std::unordered_map, and std::sort to solve problems efficiently.",
                    codeSnippet = "#include <algorithm>\n#include <vector>\n\nstd::vector<int> nums{5, 2, 9, 1};\nstd::sort(nums.begin(), nums.end());"
                )
            )
        ),
        LanguageCourse(
            id = "python",
            title = "Python Programming & Data Science",
            description = "Learn Python for automation, data structures, and ML workflows.",
            difficulty = "Intermediate",
            duration = "8 Weeks",
            totalCredits = 800,
            modules = listOf(
                CourseModuleTopic(
                    "py_1",
                    "Python Basics",
                    listOf("Variables", "Types", "Slicing"),
                    30,
                    summary = "Explore dynamic typing, f-strings, and slice notation for clean sequence handling.",
                    codeSnippet = "word = \"EduSync\"\nprint(word[:3], word[::-1])"
                ),
                CourseModuleTopic(
                    "py_2",
                    "Control Structures & Functions",
                    listOf("Loops", "Lambda", "Recursion"),
                    45,
                    summary = "Compose readable functions, default parameters, lambdas, and recursive base cases.",
                    codeSnippet = "def fact(n):\n    return 1 if n <= 1 else n * fact(n - 1)\n\nprint(fact(5))"
                ),
                CourseModuleTopic(
                    "py_3",
                    "Data Structures",
                    listOf("Lists", "Dicts", "Sets", "Tuples"),
                    55,
                    summary = "Choose between lists, dictionaries, sets, and tuples based on lookup and mutability needs.",
                    codeSnippet = "counts = {}\nfor ch in \"banana\":\n    counts[ch] = counts.get(ch, 0) + 1\nprint(counts)"
                ),
                CourseModuleTopic(
                    "py_4",
                    "Boss: Snake Charmer Engine",
                    listOf("Grid Movement", "Coordinates"),
                    100,
                    summary = "Track 2D grid coordinates across directional move commands using tuples and dicts.",
                    codeSnippet = "def move(commands):\n    x, y = 0, 0\n    delta = {'U': (0, 1), 'D': (0, -1), 'R': (1, 0), 'L': (-1, 0)}\n    for cmd in commands:\n        dx, dy = delta.get(cmd, (0, 0))\n        x, y = x + dx, y + dy\n    return (x, y)",
                    coinReward = 25
                )
            )
        )
    )

    private val completedCourseModules = LinkedHashSet<String>() // "courseId:moduleId"
    private val awardedCourseModules = LinkedHashSet<String>()   // idempotent XP guard
    var selectedCourseTabId: String = "c"
    private val _courses = MutableStateFlow(seedCourses())
    val courses: StateFlow<List<LanguageCourse>> = _courses.asStateFlow()

    private fun rebuildCourses(base: List<LanguageCourse> = _courses.value) {
        val src = if (base.isEmpty()) seedCourses() else base
        val seedByCourse = seedCourses().associateBy { it.id }
        _courses.value = src.map { c ->
            val seedMods = seedByCourse[c.id]?.modules?.associateBy { it.id }.orEmpty()
            c.copy(
                modules = c.modules.map { m ->
                    val key = "${c.id}:${m.id}"
                    val fallback = seedMods[m.id]
                    val done = m.completed || (key in completedCourseModules)
                    if (done) completedCourseModules += key
                    m.copy(
                        completed = done,
                        summary = m.summary.ifBlank { fallback?.summary.orEmpty() },
                        codeSnippet = m.codeSnippet.ifBlank { fallback?.codeSnippet.orEmpty() }
                    )
                }
            )
        }
    }

    suspend fun syncCourses(): Result<List<LanguageCourse>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchCoursesRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { c ->
                    c.modules.forEach { m ->
                        if (m.completed) {
                            val key = "${c.id}:${m.id}"
                            completedCourseModules += key
                            awardedCourseModules += key
                        }
                    }
                }
                rebuildCourses(list)
                persist()
                return Result.success(_courses.value)
            }
        }
        rebuildCourses(seedCourses())
        return Result.success(_courses.value)
    }

    suspend fun completeCourseModule(courseId: String, moduleId: String): CourseModuleCompleteResult {
        val course = _courses.value.find { it.id == courseId }
            ?: return CourseModuleCompleteResult(courseId, moduleId, false, false, 0, 0)
        val mod = course.modules.find { it.id == moduleId }
            ?: return CourseModuleCompleteResult(courseId, moduleId, false, false, 0, 0)
        val key = "$courseId:$moduleId"

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.completeCourseModuleRemote(courseId, moduleId)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                completedCourseModules += key
                awardedCourseModules += key
                rebuildCourses()
                persist()
                if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                return res
            }
        }

        // Idempotent local fallback (never awards duplicate XP on replay/toggle)
        val firstAward = key !in awardedCourseModules
        completedCourseModules += key
        awardedCourseModules += key
        rebuildCourses()
        persist()
        val xp = if (firstAward) {
            SessionRepository.awardXpAndCoins(mod.credits, mod.coinReward)
            mod.credits
        } else 0
        val coins = if (firstAward) mod.coinReward else 0
        return CourseModuleCompleteResult(
            courseId = courseId,
            moduleId = moduleId,
            completed = true,
            alreadyCompleted = !firstAward,
            xpAwarded = xp,
            coinsAwarded = coins
        )
    }

    // =========================================================
    // Stage 2 — Code Coach (Progressive Hints + Piston Judge)
    // =========================================================

    private fun seedCoachDrills(): List<CoachDrill> = listOf(
        CoachDrill(
            drillId = "valid-parentheses",
            title = "Valid Parentheses",
            topic = "Stacks",
            difficulty = "Easy",
            description = "Given a string s containing only '(', ')', '{', '}', '[' and ']', return True if every opening bracket is closed by the same type in the correct nesting order.",
            constraints = listOf(
                "0 <= len(s) <= 10000",
                "An empty string \"\" is considered valid (return True).",
                "Return a Python bool (True or False)."
            ),
            examples = listOf(
                CoachExample("s = \"()[]{}\"", "True", "Each bracket opens and closes in matching order."),
                CoachExample("s = \"(]\"", "False", "Mismatched bracket types."),
                CoachExample("s = \"([)]\"", "False", "Brackets close in the wrong interleaved order.")
            ),
            filename = "valid_parentheses.py",
            functionName = "isValid",
            starterCode = "def isValid(s):\n    stack = []\n    # Complete guided solution\n    return len(stack) == 0\n",
            fallbackHints = listOf(
                "Use a dictionary mapping each closing bracket to its expected opening bracket (e.g., ')' -> '('). Push opening brackets onto the stack.",
                "When you see a closing bracket, check if the stack is empty FIRST before popping, then compare the popped value against the map.",
                "Pseudocode:\n1. pairs = {')': '(', ']': '[', '}': '{'}\n2. For each char ch in s:\n   - If ch in pairs: if stack empty or top != pairs[ch], return False; pop stack\n   - Else: push ch onto stack\n3. Return whether stack is empty."
            ),
            xpReward = 60,
            coinReward = 25,
            sampleCount = 3,
            hiddenCount = 6,
            complexityNote = "Time: O(n) • Space: O(n)",
            followUpQuestion = "How would you handle a string that also contains regular letters or digits alongside brackets?",
            testCases = listOf(
                CoachTestCase("[\"()\"]", "true", "Sample #1", false),
                CoachTestCase("[\"()[]{}\"]", "true", "Sample #2", false),
                CoachTestCase("[\"(]\"]", "false", "Sample #3", false),
                CoachTestCase("[\"([)]\"]", "false", "Hidden Case #1", true),
                CoachTestCase("[\"{[]}\"]", "true", "Hidden Case #2", true),
                CoachTestCase("[\"\"]", "true", "Hidden Case #3", true),
                CoachTestCase("[\"(\"]", "false", "Hidden Case #4", true),
                CoachTestCase("[\")(\"]", "false", "Hidden Case #5", true),
                CoachTestCase("[\"]\"]", "false", "Hidden Case #6", true)
            )
        ),
        CoachDrill(
            drillId = "two-sum-coach",
            title = "Two Sum",
            topic = "Hash Maps",
            difficulty = "Easy",
            description = "Given a list of integers nums and an integer target, return indices [i, j] (i < j) of the two distinct numbers that add up to target.",
            constraints = listOf(
                "Do not reuse the same element twice.",
                "Return the pair in ascending order [i, j]."
            ),
            examples = listOf(
                CoachExample("nums = [2, 7, 11, 15], target = 9", "[0, 1]", "nums[0] + nums[1] == 9."),
                CoachExample("nums = [3, 3], target = 6", "[0, 1]")
            ),
            filename = "two_sum.py",
            functionName = "twoSum",
            starterCode = "def twoSum(nums, target):\n    seen = {}\n    # Return [i, j] in ascending order\n    return []\n",
            fallbackHints = listOf(
                "Think about what number you need to reach target when standing at element x: complement = target - x.",
                "Check if complement is already in `seen` BEFORE storing the current element so duplicates like [3, 3] don't match the same index.",
                "Pseudocode:\n1. seen = {}\n2. Loop i, num in enumerate(nums):\n   - need = target - num\n   - If need in seen: return [seen[need], i]\n   - seen[num] = i"
            ),
            xpReward = 70,
            coinReward = 30,
            sampleCount = 2,
            hiddenCount = 2,
            complexityNote = "Time: O(n) • Space: O(n)",
            followUpQuestion = "If the input array were already sorted, how could you reduce extra space to O(1)?",
            testCases = listOf(
                CoachTestCase("[[2, 7, 11, 15], 9]", "[0, 1]", "Sample #1", false),
                CoachTestCase("[[3, 3], 6]", "[0, 1]", "Sample #2", false),
                CoachTestCase("[[3, 2, 4], 6]", "[1, 2]", "Hidden Case #1", true),
                CoachTestCase("[[-3, 4, 3, 90], 0]", "[0, 2]", "Hidden Case #2", true)
            )
        ),
        CoachDrill(
            drillId = "valid-anagram",
            title = "Valid Anagram",
            topic = "Strings",
            difficulty = "Medium",
            description = "Given two strings s and t, return True if t is an anagram of s (same characters with identical frequencies), and False otherwise.",
            constraints = listOf(
                "Lowercase English letters only.",
                "Two strings of different lengths can never be anagrams."
            ),
            examples = listOf(
                CoachExample("s = \"anagram\", t = \"nagaram\"", "True"),
                CoachExample("s = \"rat\", t = \"car\"", "False")
            ),
            filename = "valid_anagram.py",
            functionName = "isAnagram",
            starterCode = "def isAnagram(s, t):\n    # Compare character frequencies cleanly\n    pass\n",
            fallbackHints = listOf(
                "Start with a quick early exit: if len(s) != len(t), return False.",
                "Count each character in s using a dictionary, then subtract counts while scanning t.",
                "Pseudocode:\n1. If len(s) != len(t): return False\n2. Build counts dict from s\n3. Subtract each ch in t; return False if missing or < 0\n4. Return True"
            ),
            xpReward = 90,
            coinReward = 35,
            sampleCount = 2,
            hiddenCount = 2,
            complexityNote = "Time: O(n) • Space: O(1) alphabet",
            followUpQuestion = "How would your solution adapt if the inputs contained full Unicode characters?",
            testCases = listOf(
                CoachTestCase("[\"anagram\", \"nagaram\"]", "true", "Sample #1", false),
                CoachTestCase("[\"rat\", \"car\"]", "false", "Sample #2", false),
                CoachTestCase("[\"\", \"\"]", "true", "Hidden Case #1", true),
                CoachTestCase("[\"aacc\", \"ccac\"]", "false", "Hidden Case #2", true)
            )
        ),
        CoachDrill(
            drillId = "longest-common-prefix",
            title = "Longest Common Prefix",
            topic = "Strings",
            difficulty = "Hard",
            description = "Given a list of strings strs, return the longest shared prefix string across all elements. Return \"\" if there is no common prefix.",
            constraints = listOf(
                "0 <= len(strs) <= 200",
                "Return \"\" for an empty list."
            ),
            examples = listOf(
                CoachExample("strs = [\"flower\", \"flow\", \"flight\"]", "\"fl\""),
                CoachExample("strs = [\"dog\", \"racecar\", \"car\"]", "\"\"")
            ),
            filename = "longest_prefix.py",
            functionName = "longestCommonPrefix",
            starterCode = "def longestCommonPrefix(strs):\n    # Return the longest shared prefix, or \"\"\n    pass\n",
            fallbackHints = listOf(
                "Handle empty input first: if not strs: return \"\". Then use strs[0] as your starting candidate prefix.",
                "Scan each remaining string and shrink the prefix from the right until word.startswith(prefix) is True.",
                "Pseudocode:\n1. If not strs: return \"\"\n2. prefix = strs[0]\n3. For word in strs[1:]:\n   - While not word.startswith(prefix): prefix = prefix[:-1]\n   - If not prefix: return \"\"\n4. Return prefix"
            ),
            xpReward = 120,
            coinReward = 50,
            sampleCount = 2,
            hiddenCount = 2,
            complexityNote = "Time: O(S) total chars • Space: O(1)",
            followUpQuestion = "How could a Trie or binary search solve this when strings are extremely long?",
            testCases = listOf(
                CoachTestCase("[[\"flower\", \"flow\", \"flight\"]]", "\"fl\"", "Sample #1", false),
                CoachTestCase("[[\"dog\", \"racecar\", \"car\"]]", "\"\"", "Sample #2", false),
                CoachTestCase("[[]]", "\"\"", "Hidden Case #1", true),
                CoachTestCase("[[\"interview\", \"inter\", \"internal\"]]", "\"inter\"", "Hidden Case #2", true)
            )
        )
    )

    private val coachCompletedIds = LinkedHashSet<String>()
    private val coachAwardedIds = LinkedHashSet<String>()
    private val coachUnlockedHints = LinkedHashMap<String, Int>()
    private val coachDrafts = LinkedHashMap<String, String>()
    private val _coachDrills = MutableStateFlow(seedCoachDrills())
    val coachDrills: StateFlow<List<CoachDrill>> = _coachDrills.asStateFlow()

    fun findCoachDrill(drillId: String): CoachDrill? =
        _coachDrills.value.find { it.drillId == drillId }

    fun getCoachDraft(drillId: String): String? = coachDrafts[drillId]

    fun saveCoachDraft(drillId: String, code: String, persistNow: Boolean = false) {
        if (drillId.isBlank()) return
        coachDrafts[drillId] = code
        if (persistNow) persist()
    }

    fun clearCoachDraft(drillId: String) {
        coachDrafts.remove(drillId)
        persist()
    }

    private fun rebuildCoachDrills(base: List<CoachDrill> = _coachDrills.value) {
        val src = if (base.isEmpty()) seedCoachDrills() else base
        val defaults = seedCoachDrills().associateBy { it.drillId }
        _coachDrills.value = src.map { d ->
            val fb = defaults[d.drillId]
            val unlocked = maxOf(coachUnlockedHints[d.drillId] ?: 0, d.unlockedHints).coerceIn(0, 3)
            coachUnlockedHints[d.drillId] = unlocked
            d.copy(
                isCompleted = d.isCompleted || (d.drillId in coachCompletedIds),
                unlockedHints = unlocked,
                complexityNote = fb?.complexityNote ?: d.complexityNote,
                followUpQuestion = fb?.followUpQuestion ?: d.followUpQuestion,
                testCases = if (d.testCases.isNotEmpty()) d.testCases else fb?.testCases.orEmpty()
            )
        }
    }

    suspend fun syncCoachDrills(): Result<List<CoachDrill>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchCoachDrillsRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { d ->
                    if (d.isCompleted) {
                        coachCompletedIds += d.drillId
                        coachAwardedIds += d.drillId
                    }
                    coachUnlockedHints[d.drillId] = maxOf(coachUnlockedHints[d.drillId] ?: 0, d.unlockedHints)
                }
                rebuildCoachDrills(list)
                persist()
                return Result.success(_coachDrills.value)
            }
        }
        rebuildCoachDrills(seedCoachDrills())
        return Result.success(_coachDrills.value)
    }

    suspend fun requestCoachHint(drillId: String, code: String, step: Int): CoachHintResult {
        val clampedStep = step.coerceIn(1, 3)
        val drill = findCoachDrill(drillId) ?: seedCoachDrills().first()
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.requestCoachHintRemote(drillId, code, clampedStep)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                coachUnlockedHints[drillId] = maxOf(coachUnlockedHints[drillId] ?: 0, res.unlockedHints)
                rebuildCoachDrills()
                persist()
                return res
            }
        }
        val prev = coachUnlockedHints[drillId] ?: 0
        val unlocked = maxOf(prev, clampedStep).coerceIn(1, 3)
        coachUnlockedHints[drillId] = unlocked
        rebuildCoachDrills()
        persist()
        val baseHint = drill.fallbackHints.getOrNull(clampedStep - 1)
            ?: "Break the task down into smaller edge cases first."
        val (title, body) = when (clampedStep) {
            1 -> "Step 1 • Concept & Approach" to baseHint
            2 -> {
                val note = if (code.contains("pass") || code.trim().lines().size <= 4) {
                    "\n\nDraft check: You're still near the starter scaffold — try writing the loop over the input first."
                } else ""
                "Step 2 • Edge Case Check" to (baseHint + note)
            }
            else -> "Step 3 • Structured Pseudocode" to baseHint
        }
        return CoachHintResult(drillId, clampedStep, title, body, unlocked)
    }

    suspend fun runCoachDrill(drillId: String, sourceCode: String): CoachRunResult {
        val list = _coachDrills.value
        val idx = list.indexOfFirst { it.drillId == drillId }.takeIf { it >= 0 } ?: 0
        val drill = list[idx]
        val nextDrillId = list.getOrNull(idx + 1)?.drillId
        saveCoachDraft(drillId, sourceCode, persistNow = true)

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.runCoachDrillRemote(drillId, sourceCode)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (res.status == CoachRunStatus.PASSED) {
                    coachCompletedIds += drillId
                    coachAwardedIds += drillId
                    rebuildCoachDrills()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return CoachRunResult(
                    status = CoachRunStatus.ERROR,
                    passedCount = 0,
                    totalCount = drill.testCases.size.coerceAtLeast(1),
                    errorType = "ConnectionError",
                    feedback = "Couldn't reach the Code Coach runner. Your draft is safe — try again.",
                    nextDrillId = nextDrillId
                )
            }
        }

        val cases = drill.testCases.ifEmpty {
            seedCoachDrills().find { it.drillId == drillId }?.testCases.orEmpty()
        }
        detectUnsafePython(sourceCode)?.let { warning ->
            return CoachRunResult(
                status = CoachRunStatus.ERROR,
                passedCount = 0,
                totalCount = cases.size,
                errorType = "RestrictedImport",
                feedback = warning,
                coachNudge = "Remove restricted imports and write pure algorithm logic.",
                nextDrillId = nextDrillId
            )
        }
        if (!EduSyncApiClient.hasToken()) {
            return CoachRunResult(
                status = CoachRunStatus.ERROR,
                passedCount = 0,
                totalCount = cases.size,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your solution against all test cases in the Python sandbox.",
                nextDrillId = nextDrillId
            )
        }

        val casesJson = "[" + cases.joinToString(",") { tc ->
            val argsEsc = tc.argsJson.replace("\\", "\\\\").replace("\"", "\\\"")
            val expEsc = tc.expectedJson.replace("\\", "\\\\").replace("\"", "\\\"")
            "{\"args_json\":\"$argsEsc\",\"expected_json\":\"$expEsc\"}"
        } + "]"
        val casesPyLit = "'" + casesJson.replace("\\", "\\\\").replace("'", "\\'") + "'"
        val harness = buildString {
            append("import json\n")
            append(sourceCode)
            appendLine()
            appendLine("_cases = json.loads($casesPyLit)")
            appendLine("_res = []")
            appendLine("for _tc in _cases:")
            appendLine("    args = json.loads(_tc['args_json'])")
            appendLine("    exp = json.loads(_tc['expected_json'])")
            appendLine("    try:")
            appendLine("        act = ${drill.functionName}(*args)")
            appendLine("        _res.append({'passed': bool(act == exp), 'actual': json.dumps(act)})")
            appendLine("    except Exception as _e:")
            appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
            appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
        }

        val exec = Stage2RemoteApi.executeCode("python", harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val p = parsePythonError(stderr)
                    return@fold CoachRunResult(
                        status = CoachRunStatus.ERROR,
                        passedCount = 0,
                        totalCount = cases.size,
                        errorType = p.first,
                        lineNumber = p.second?.let { (it - 1).coerceAtLeast(1) },
                        feedback = p.third,
                        coachNudge = "Check syntax and indentation on the highlighted line — your draft is safe.",
                        nextDrillId = nextDrillId
                    )
                }
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                    ?.removePrefix("__EDUSYNC_JSON__")
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)
                val results = cases.mapIndexed { i, tc ->
                    val row = parsedRows.getOrNull(i)
                    val ok = row?.first == true
                    val actual = row?.second ?: "—"
                    CoachTestResult(
                        index = i + 1,
                        label = tc.label,
                        isHidden = tc.isHidden,
                        passed = ok,
                        input = if (tc.isHidden) "" else tc.argsJson,
                        expected = if (tc.isHidden) "" else tc.expectedJson,
                        actual = if (tc.isHidden) "" else actual
                    )
                }
                val passedCount = results.count { it.passed }

                if (passedCount == cases.size && cases.isNotEmpty()) {
                    val first = drillId !in coachAwardedIds
                    coachCompletedIds += drillId
                    coachAwardedIds += drillId
                    rebuildCoachDrills()
                    persist()
                    val xp = if (first) {
                        SessionRepository.awardXpAndCoins(drill.xpReward, drill.coinReward)
                        drill.xpReward
                    } else 0
                    val tip = if (sourceCode.lines().size <= 14) {
                        "Clean and concise implementation with clear control flow."
                    } else {
                        "Good correctness! Consider simplifying redundant branches or lookups for readability."
                    }
                    CoachRunResult(
                        status = CoachRunStatus.PASSED,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        xpAwarded = xp,
                        alreadyCompleted = !first,
                        feedback = "All Tests Passed! ($passedCount / ${cases.size})",
                        coachNudge = "Nice work — review the complexity note and try the follow-up question.",
                        complexity = drill.complexityNote,
                        improvementTip = tip,
                        followUpQuestion = drill.followUpQuestion,
                        nextDrillId = nextDrillId,
                        tests = results
                    )
                } else {
                    CoachRunResult(
                        status = CoachRunStatus.FAILED,
                        passedCount = passedCount,
                        totalCount = cases.size,
                        feedback = "$passedCount / ${cases.size} Tests Passed — Almost There",
                        coachNudge = "Trace an empty input, an unmatched closing bracket, or interleaved nesting to catch the failing case.",
                        nextDrillId = nextDrillId,
                        tests = results
                    )
                }
            },
            onFailure = { err ->
                CoachRunResult(
                    status = CoachRunStatus.ERROR,
                    passedCount = 0,
                    totalCount = cases.size,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the Python sandbox. Try again.",
                    nextDrillId = nextDrillId
                )
            }
        )
    }

    // =========================================================
    // Stage 2 — Dev Paths (Hub + Real Piston Runner + XP)
    // =========================================================

    private fun seedDevPathTracks(): List<DevPathTrack> = listOf(
        DevPathTrack(
            key = "python",
            title = "Python Track",
            description = "From variables and loops to coordinate tracking.",
            milestones = listOf(
                DevPathMilestone(
                    trackId = "python",
                    milestoneId = "py_1",
                    order = 1,
                    isBoss = false,
                    title = "Intro & Variables",
                    description = "Create a variable named y with value 100 and print(y).",
                    rules = "Assign y = 100 and print its value to standard output.",
                    sampleInput = "(none)",
                    expectedOutput = "100",
                    filename = "lesson_01.py",
                    language = "python",
                    executionMode = "python_stdout",
                    starterCode = "# Define variable y = 100 and print it\n",
                    hint = "Write y = 100 on the first line, then print(y) on the next line.",
                    xpReward = 50,
                    coinReward = 20
                ),
                DevPathMilestone(
                    trackId = "python",
                    milestoneId = "py_2",
                    order = 2,
                    isBoss = false,
                    title = "Loops (For)",
                    description = "Use a for loop with range(3) to print 0, 1, and 2 on separate lines.",
                    rules = "Must use a `for` loop with `range(3)` rather than 3 separate print calls.",
                    sampleInput = "(none)",
                    expectedOutput = "0\n1\n2",
                    filename = "lesson_02.py",
                    language = "python",
                    executionMode = "python_loop_stdout",
                    starterCode = "# Use a for loop with range(3) to print 0, 1, 2\n",
                    hint = "Write: for i in range(3): and indent print(i) underneath.",
                    xpReward = 60,
                    coinReward = 25
                ),
                DevPathMilestone(
                    trackId = "python",
                    milestoneId = "py_boss",
                    order = 3,
                    isBoss = true,
                    title = "Snake Charmer Game",
                    description = "Implement snake_charmer(moves) to compute the final (x, y) coordinates from directional commands.",
                    rules = "Start at (x, y) = (0, 0).\n'U' → y + 1, 'D' → y - 1, 'R' → x + 1, 'L' → x - 1.\nReturn tuple (x, y).",
                    sampleInput = "moves = 'UUURR'",
                    expectedOutput = "(2, 3)",
                    filename = "snake_charmer.py",
                    language = "python",
                    executionMode = "python_fn",
                    starterCode = "def snake_charmer(moves):\n    x, y = 0, 0\n    # Update (x, y) for each U/D/L/R move\n    return (x, y)\n",
                    hint = "Loop through each character m in moves, adjust x or y for U/D/L/R, and return (x, y).",
                    xpReward = 200,
                    coinReward = 80
                )
            )
        ),
        DevPathTrack(
            key = "c",
            title = "C Track",
            description = "Compiled C syntax, stdio output, and heap memory hygiene.",
            milestones = listOf(
                DevPathMilestone(
                    trackId = "c",
                    milestoneId = "c_1",
                    order = 1,
                    isBoss = false,
                    title = "Introduction & Hello",
                    description = "Write a C program that prints Hello C to standard output.",
                    rules = "Include <stdio.h> and print exactly: Hello C",
                    sampleInput = "(none)",
                    expectedOutput = "Hello C",
                    filename = "lesson_01.c",
                    language = "c",
                    executionMode = "c_stdout",
                    starterCode = "#include <stdio.h>\n\nint main(void) {\n    // Print Hello C\n    return 0;\n}\n",
                    hint = "Use printf(\"Hello C\\n\"); inside main().",
                    xpReward = 60,
                    coinReward = 25
                ),
                DevPathMilestone(
                    trackId = "c",
                    milestoneId = "c_boss",
                    order = 2,
                    isBoss = true,
                    title = "Memory Leak Monster",
                    description = "Allocate an integer on the heap with malloc, store and print 42, then call free(ptr).",
                    rules = "Must call both `malloc` and `free` and print 42.",
                    sampleInput = "(none)",
                    expectedOutput = "42",
                    filename = "memory_boss.c",
                    language = "c",
                    executionMode = "c_stdout",
                    starterCode = "#include <stdio.h>\n#include <stdlib.h>\n\nint main(void) {\n    // Allocate int with malloc, set 42, print it, then free\n    return 0;\n}\n",
                    hint = "Use int* ptr = malloc(sizeof(int)); *ptr = 42; printf(\"%d\\n\", *ptr); free(ptr);",
                    xpReward = 220,
                    coinReward = 90
                )
            )
        ),
        DevPathTrack(
            key = "cpp",
            title = "C++ Track",
            description = "Classes, streams, and polymorphic inheritance in modern C++.",
            milestones = listOf(
                DevPathMilestone(
                    trackId = "cpp",
                    milestoneId = "cpp_1",
                    order = 1,
                    isBoss = false,
                    title = "Intro & Classes",
                    description = "Create a Greeter class with a greet() method that prints Hello C++.",
                    rules = "Define class Greeter, invoke g.greet(), and output: Hello C++",
                    sampleInput = "(none)",
                    expectedOutput = "Hello C++",
                    filename = "lesson_01.cpp",
                    language = "cpp",
                    executionMode = "cpp_stdout",
                    starterCode = "#include <iostream>\n\nclass Greeter {\npublic:\n    void greet() {\n        // Print Hello C++\n    }\n};\n\nint main() {\n    Greeter g;\n    g.greet();\n    return 0;\n}\n",
                    hint = "Inside greet(), write std::cout << \"Hello C++\" << std::endl;",
                    xpReward = 70,
                    coinReward = 30
                ),
                DevPathMilestone(
                    trackId = "cpp",
                    milestoneId = "cpp_boss",
                    order = 2,
                    isBoss = true,
                    title = "Class Inheritance Dragon",
                    description = "Derive Dog from Animal and override speak() so it prints Woof!.",
                    rules = "Use public inheritance and `override`, outputting: Woof!",
                    sampleInput = "(none)",
                    expectedOutput = "Woof!",
                    filename = "inheritance_boss.cpp",
                    language = "cpp",
                    executionMode = "cpp_stdout",
                    starterCode = "#include <iostream>\n\nclass Animal {\npublic:\n    virtual void speak() { std::cout << \"Generic\\n\"; }\n};\n\n// Create Dog inheriting from Animal and override speak()\n\nint main() {\n    // Instantiate Dog and call speak()\n    return 0;\n}\n",
                    hint = "Use class Dog : public Animal { public: void speak() override { std::cout << \"Woof!\\n\"; } };",
                    xpReward = 220,
                    coinReward = 90
                )
            )
        ),
        DevPathTrack(
            key = "web",
            title = "Web Track",
            description = "HTML markup fundamentals and JavaScript output.",
            milestones = listOf(
                DevPathMilestone(
                    trackId = "web",
                    milestoneId = "web_1",
                    order = 1,
                    isBoss = false,
                    title = "HTML Headings",
                    description = "Output an <h1> heading containing Hello Web.",
                    rules = "Write either `console.log('<h1>Hello Web</h1>')` (JS runner) or raw `<h1>Hello Web</h1>` markup (HTML structural check).",
                    sampleInput = "(none)",
                    expectedOutput = "<h1>Hello Web</h1>",
                    filename = "index.html",
                    language = "javascript",
                    executionMode = "js_or_html",
                    starterCode = "// Log <h1>Hello Web</h1> or write the HTML tag\n",
                    hint = "Use console.log('<h1>Hello Web</h1>'); or write <h1>Hello Web</h1> directly.",
                    xpReward = 50,
                    coinReward = 20
                )
            )
        )
    )

    var selectedDevPathKey: String = "python"
    private val devPathCompletedKeys = LinkedHashSet<String>() // "trackId:milestoneId"
    private val devPathAwardedKeys = LinkedHashSet<String>()
    private val devPathDrafts = LinkedHashMap<String, String>()
    private val _devPathTracks = MutableStateFlow(seedDevPathTracks())
    val devPathTracks: StateFlow<List<DevPathTrack>> = _devPathTracks.asStateFlow()

    fun getDevPathDraft(trackId: String, milestoneId: String): String? =
        devPathDrafts["$trackId:$milestoneId"]

    fun saveDevPathDraft(trackId: String, milestoneId: String, code: String, persistNow: Boolean = false) {
        if (trackId.isBlank() || milestoneId.isBlank()) return
        devPathDrafts["$trackId:$milestoneId"] = code
        if (persistNow) persist()
    }

    fun clearDevPathDraft(trackId: String, milestoneId: String) {
        devPathDrafts.remove("$trackId:$milestoneId")
        persist()
    }

    private fun rebuildDevPathTracks(base: List<DevPathTrack> = _devPathTracks.value) {
        val src = if (base.isEmpty()) seedDevPathTracks() else base
        _devPathTracks.value = src.map { t ->
            t.copy(
                milestones = t.milestones.map { m ->
                    val key = "${t.key}:${m.milestoneId}"
                    val done = m.isCompleted || (key in devPathCompletedKeys)
                    if (done) devPathCompletedKeys += key
                    m.copy(isCompleted = done)
                }
            )
        }
    }

    suspend fun syncDevPaths(): Result<List<DevPathTrack>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchDevPathsRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { t ->
                    t.milestones.forEach { m ->
                        if (m.isCompleted) {
                            val key = "${t.key}:${m.milestoneId}"
                            devPathCompletedKeys += key
                            devPathAwardedKeys += key
                        }
                    }
                }
                rebuildDevPathTracks(list)
                persist()
                return Result.success(_devPathTracks.value)
            }
        }
        rebuildDevPathTracks(seedDevPathTracks())
        return Result.success(_devPathTracks.value)
    }

    suspend fun runDevPathMilestone(
        trackId: String,
        milestoneId: String,
        sourceCode: String
    ): DevPathRunResult {
        val track = _devPathTracks.value.find { it.key == trackId }
            ?: seedDevPathTracks().first()
        val idx = track.milestones.indexOfFirst { it.milestoneId == milestoneId }.takeIf { it >= 0 } ?: 0
        val ms = track.milestones[idx]
        val nextId = track.milestones.getOrNull(idx + 1)?.milestoneId
        val key = "$trackId:$milestoneId"
        saveDevPathDraft(trackId, milestoneId, sourceCode, persistNow = true)

        if (sourceCode.trim().isEmpty()) {
            return DevPathRunResult(
                status = DevPathRunStatus.FAILED,
                actualOutput = "",
                expectedOutput = ms.expectedOutput,
                feedback = "Write your solution before running.",
                nextMilestoneId = nextId
            )
        }

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.runDevPathMilestoneRemote(trackId, milestoneId, sourceCode)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (res.status == DevPathRunStatus.PASSED) {
                    devPathCompletedKeys += key
                    devPathAwardedKeys += key
                    rebuildDevPathTracks()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return DevPathRunResult(
                    status = DevPathRunStatus.ERROR,
                    actualOutput = "",
                    expectedOutput = ms.expectedOutput,
                    errorType = "ConnectionError",
                    feedback = "Couldn't reach the execution server. Your draft is safe — try again.",
                    nextMilestoneId = nextId
                )
            }
        }

        // Fallback: HTML structural check for raw markup on Web milestone
        if (ms.executionMode == "js_or_html" && sourceCode.trim().startsWith("<")) {
            val trimmed = sourceCode.trim()
            val ok = trimmed.replace(" ", "").lowercase().contains("<h1>helloweb</h1>")
            return if (ok) {
                val first = key !in devPathAwardedKeys
                devPathCompletedKeys += key
                devPathAwardedKeys += key
                rebuildDevPathTracks()
                persist()
                val xp = if (first) {
                    SessionRepository.awardXpAndCoins(ms.xpReward, ms.coinReward)
                    ms.xpReward
                } else 0
                DevPathRunResult(
                    status = DevPathRunStatus.PASSED,
                    actualOutput = trimmed,
                    expectedOutput = ms.expectedOutput,
                    xpAwarded = xp,
                    alreadyCompleted = !first,
                    feedback = "Milestone Cleared! (HTML structural check passed)",
                    nextMilestoneId = nextId
                )
            } else {
                DevPathRunResult(
                    status = DevPathRunStatus.FAILED,
                    actualOutput = trimmed,
                    expectedOutput = ms.expectedOutput,
                    feedback = "HTML tag check failed — expected <h1>Hello Web</h1>.",
                    nextMilestoneId = nextId
                )
            }
        }

        if (ms.language == "python") {
            detectUnsafePython(sourceCode)?.let { warning ->
                return DevPathRunResult(
                    status = DevPathRunStatus.ERROR,
                    actualOutput = "",
                    expectedOutput = ms.expectedOutput,
                    errorType = "RestrictedImport",
                    feedback = warning,
                    nextMilestoneId = nextId
                )
            }
        } else if (ms.language == "javascript") {
            detectUnsafeJs(sourceCode)?.let { warning ->
                return DevPathRunResult(
                    status = DevPathRunStatus.ERROR,
                    actualOutput = "",
                    expectedOutput = ms.expectedOutput,
                    errorType = "RestrictedImport",
                    feedback = warning,
                    nextMilestoneId = nextId
                )
            }
        }

        if (!EduSyncApiClient.hasToken()) {
            return DevPathRunResult(
                status = DevPathRunStatus.ERROR,
                actualOutput = "",
                expectedOutput = ms.expectedOutput,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your code in the live sandbox.",
                nextMilestoneId = nextId
            )
        }

        val runCode = if (ms.executionMode == "python_fn") {
            buildString {
                append("import json\n")
                append(sourceCode)
                appendLine()
                appendLine("_cases = [('UUURR', [2, 3]), ('DDLL', [-2, -2]), ('UDLR', [0, 0]), ('', [0, 0])]")
                appendLine("_res = []")
                appendLine("for _mv, _exp in _cases:")
                appendLine("    try:")
                appendLine("        _act = snake_charmer(_mv)")
                appendLine("        _ok = isinstance(_act, tuple) and list(_act) == _exp")
                appendLine("        _res.append({'passed': _ok, 'actual': repr(_act)})")
                appendLine("    except Exception as _e:")
                appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
                appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
            }
        } else sourceCode

        val exec = Stage2RemoteApi.executeCode(ms.language, runCode, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val (errType, lineNo, msg) = if (ms.language == "python") {
                        val p = parsePythonError(stderr)
                        val offset = if (ms.executionMode == "python_fn") 1 else 0
                        Triple(p.first, p.second?.let { (it - offset).coerceAtLeast(1) }, p.third)
                    } else {
                        Triple("Compile/RuntimeError", null, stderr.lineSequence().take(3).joinToString(" ").ifBlank { "Execution failed." })
                    }
                    return@fold DevPathRunResult(
                        status = DevPathRunStatus.ERROR,
                        actualOutput = "",
                        expectedOutput = ms.expectedOutput,
                        errorType = errType,
                        lineNumber = lineNo,
                        feedback = msg,
                        nextMilestoneId = nextId
                    )
                }

                if (ms.executionMode == "python_fn") {
                    val cases = listOf(
                        Triple("'UUURR'", "(2, 3)", false),
                        Triple("'DDLL'", "(-2, -2)", true),
                        Triple("'UDLR'", "(0, 0)", true),
                        Triple("''", "(0, 0)", true)
                    )
                    val jsonLine = stdout.lineSequence()
                        .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                        ?.removePrefix("__EDUSYNC_JSON__")
                        .orEmpty()
                    val parsedRows = parseBattleJsonRows(jsonLine)
                    val tests = cases.mapIndexed { i, (inp, exp, hidden) ->
                        val row = parsedRows.getOrNull(i)
                        DevPathTestResult(
                            index = i + 1,
                            label = if (hidden) "Hidden Case #$i" else "Sample Case",
                            isHidden = hidden,
                            passed = row?.first == true,
                            input = if (hidden) "" else inp,
                            expected = if (hidden) "" else exp,
                            actual = if (hidden) "" else (row?.second ?: "—")
                        )
                    }
                    val passedCount = tests.count { it.passed }
                    val firstActual = tests.firstOrNull()?.actual.orEmpty()
                    return@fold if (passedCount == cases.size) {
                        val first = key !in devPathAwardedKeys
                        devPathCompletedKeys += key
                        devPathAwardedKeys += key
                        rebuildDevPathTracks()
                        persist()
                        val xp = if (first) {
                            SessionRepository.awardXpAndCoins(ms.xpReward, ms.coinReward)
                            ms.xpReward
                        } else 0
                        DevPathRunResult(
                            status = DevPathRunStatus.PASSED,
                            actualOutput = firstActual,
                            expectedOutput = ms.expectedOutput,
                            xpAwarded = xp,
                            alreadyCompleted = !first,
                            feedback = "Track Boss Defeated!",
                            nextMilestoneId = nextId,
                            tests = tests
                        )
                    } else {
                        DevPathRunResult(
                            status = DevPathRunStatus.FAILED,
                            actualOutput = firstActual,
                            expectedOutput = ms.expectedOutput,
                            feedback = "$passedCount / ${cases.size} test cases passed. Verify U/D/L/R coordinate updates.",
                            nextMilestoneId = nextId,
                            tests = tests
                        )
                    }
                }

                val normOut = stdout.trim().replace("\r\n", "\n")
                val normExp = ms.expectedOutput.trim().replace("\r\n", "\n")
                var ok = normOut == normExp
                var failMsg = "Output Doesn't Match"
                if (ok && ms.executionMode == "python_loop_stdout" && !(sourceCode.contains("for ") && sourceCode.contains("range("))) {
                    ok = false
                    failMsg = "Use a `for` loop with `range(3)` rather than separate print statements."
                }
                if (ok && ms.milestoneId == "c_boss" && !(sourceCode.contains("malloc") && sourceCode.contains("free"))) {
                    ok = false
                    failMsg = "Make sure to allocate memory with `malloc` and release it with `free`."
                }
                if (ok && ms.milestoneId == "cpp_boss" && !(sourceCode.contains("Animal") && sourceCode.contains("override"))) {
                    ok = false
                    failMsg = "Derive Dog from Animal and mark speak() with `override`."
                }

                if (ok) {
                    val first = key !in devPathAwardedKeys
                    devPathCompletedKeys += key
                    devPathAwardedKeys += key
                    rebuildDevPathTracks()
                    persist()
                    val xp = if (first) {
                        SessionRepository.awardXpAndCoins(ms.xpReward, ms.coinReward)
                        ms.xpReward
                    } else 0
                    DevPathRunResult(
                        status = DevPathRunStatus.PASSED,
                        actualOutput = normOut,
                        expectedOutput = normExp,
                        xpAwarded = xp,
                        alreadyCompleted = !first,
                        feedback = if (ms.isBoss) "Track Boss Defeated!" else "Milestone Cleared!",
                        nextMilestoneId = nextId
                    )
                } else {
                    DevPathRunResult(
                        status = DevPathRunStatus.FAILED,
                        actualOutput = normOut,
                        expectedOutput = normExp,
                        feedback = failMsg,
                        nextMilestoneId = nextId
                    )
                }
            },
            onFailure = { err ->
                DevPathRunResult(
                    status = DevPathRunStatus.ERROR,
                    actualOutput = "",
                    expectedOutput = ms.expectedOutput,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the sandbox. Try again.",
                    nextMilestoneId = nextId
                )
            }
        )
    }

    val devPaths = listOf(
        DevPathCourse(
            "python",
            "Python Developer Path",
            "From basic variables to syntax conditionals and the Snake Charmer Game boss battle.",
            listOf(
                DevPathLesson("py_1", "Intro & Variables", "Create variable y = 100 and print(y).", "y = 100\nprint(y)", "python", "Write y = 100 then print(y)."),
                DevPathLesson("py_2", "Loops (For)", "Print numbers 0, 1, 2 using range(3).", "for i in range(3):\n    print(i)", "python", "Use range(3)."),
                DevPathLesson("py_boss", "Boss: Snake Charmer Game", "Compute final (x, y) coordinates for moves 'UUURR'.", "def charm_snake(moves):\n    x, y = 0, 0\n    for m in moves:\n        if m == 'U': y += 1\n        elif m == 'D': y -= 1\n        elif m == 'R': x += 1\n        elif m == 'L': x -= 1\n    return (x, y)\nprint(charm_snake('UUURR'))", "python", "Return (x, y) tuple.", isBoss = true)
            )
        ),
        DevPathCourse(
            "c",
            "C Programming Master",
            "Pointers and memory allocations structure.",
            listOf(
                DevPathLesson("c_1", "Introduction & Hello", "Compile a basic Hello C printer.", "#include <stdio.h>\nint main() {\n    printf(\"Hello C\\n\");\n    return 0;\n}", "cpp", "Use printf."),
                DevPathLesson("c_boss", "Boss: Memory Leak Monster", "Allocate int with malloc, print 42, and call free(ptr).", "#include <stdio.h>\n#include <stdlib.h>\nint main() {\n    int* ptr = (int*)malloc(sizeof(int));\n    *ptr = 42;\n    printf(\"%d\\n\", *ptr);\n    free(ptr);\n    return 0;\n}", "cpp", "Always call free(ptr).", isBoss = true)
            )
        ),
        DevPathCourse(
            "cpp",
            "C++ Programming Path",
            "Object Oriented Programming and Class Inheritance Dragon.",
            listOf(
                DevPathLesson("cpp_1", "Intro & Classes", "Create class Greeter with greet() printing Hello C++.", "#include <iostream>\nusing namespace std;\nclass Greeter {\npublic:\n    void greet() { cout << \"Hello C++\" << endl; }\n};\nint main() { Greeter g; g.greet(); return 0; }", "cpp", "Call g.greet()."),
                DevPathLesson("cpp_boss", "Boss: Class Inheritance Dragon", "Dog inherits from Animal and overrides speak() to print Woof!.", "#include <iostream>\nusing namespace std;\nclass Animal { public: virtual void speak() { cout << \"Generic\" << endl; } };\nclass Dog : public Animal { public: void speak() override { cout << \"Woof!\" << endl; } };\nint main() { Dog d; d.speak(); return 0; }", "cpp", "Use public inheritance.", isBoss = true)
            )
        ),
        DevPathCourse(
            "web",
            "Web Developer Path",
            "HTML layouts and responsive tags.",
            listOf(
                DevPathLesson("web_1", "HTML Tags", "Output '<h1>Hello Web</h1>' to stdout.", "console.log('<h1>Hello Web</h1>');", "javascript", "Use console.log.")
            )
        )
    )

    // =========================================================
    // Stage 2 — Code Puzzle (Escape Chamber Hub + Live Validator)
    // =========================================================

    private fun seedPuzzleDoors(): List<PuzzleDoor> = listOf(
        PuzzleDoor(
            doorId = "fib-lock",
            order = 1,
            title = "Fibonacci Password",
            teaser = "Compute the 0-based Fibonacci sequence to unlock the vault.",
            story = "The ancient vault door requires a Fibonacci sequence function to release its magnetic lock.",
            clues = listOf(
                "0-based indexing: F(0) = 0, F(1) = 1.",
                "Rule: F(n) = F(n - 1) + F(n - 2) for n >= 2.",
                "Implement fib(n) returning the nth value, then print(fib(10))."
            ),
            sampleBlock = "F(5) -> 5\nF(6) -> 8",
            filename = "vault_door_1.py",
            functionName = "fib",
            starterCode = "def fib(n):\n    # Compute and return the nth Fibonacci number (F(0) = 0, F(1) = 1)\n    pass\n\n# Call fib(10) and print the unlocking key\n",
            hints = listOf(
                "Handle base cases first: if n <= 0 return 0, and if n == 1 return 1.",
                "Track two variables (a, b = 0, 1) in a loop for _ in range(2, n + 1): a, b = b, a + b, then return b."
            ),
            expectedKey = "55",
            xpReward = 80,
            coinReward = 35
        ),
        PuzzleDoor(
            doorId = "cipher-lock",
            order = 2,
            title = "Caesar Shift Password",
            teaser = "Decode uppercase ciphertext shifted backwards by a key.",
            story = "Decipher the encrypted gate password 'KHOOR' shifted backwards by 3 letters.",
            clues = listOf(
                "Shift every uppercase A-Z letter backwards by `shift` positions.",
                "Wrap around the alphabet (e.g., shifting 'A' back by 1 gives 'Z').",
                "Implement caesar_decode(text, shift) and print(caesar_decode('KHOOR', 3))."
            ),
            sampleBlock = "caesar_decode('DEF', 3) -> 'ABC'\ncaesar_decode('ABC', 3) -> 'XYZ'",
            filename = "vault_door_2.py",
            functionName = "caesar_decode",
            starterCode = "def caesar_decode(text, shift):\n    # Shift each uppercase A-Z letter backwards by `shift` with wrap-around\n    pass\n\n# Call caesar_decode('KHOOR', 3) and print the password\n",
            hints = listOf(
                "Convert letter c to 0..25 with ord(c) - ord('A'), subtract shift modulo 26, then add ord('A').",
                "Use chr((ord(c) - ord('A') - shift) % 26 + ord('A')) for each letter in text."
            ),
            expectedKey = "HELLO",
            xpReward = 100,
            coinReward = 45
        )
    )

    private val puzzleUnlockedIds = LinkedHashSet<String>()
    private val puzzleAwardedIds = LinkedHashSet<String>()
    private val puzzleDrafts = LinkedHashMap<String, String>()
    private val _puzzleDoors = MutableStateFlow(seedPuzzleDoors())
    val puzzleDoors: StateFlow<List<PuzzleDoor>> = _puzzleDoors.asStateFlow()

    fun getPuzzleDraft(doorId: String): String? = puzzleDrafts[doorId]

    fun savePuzzleDraft(doorId: String, code: String, persistNow: Boolean = false) {
        if (doorId.isBlank()) return
        puzzleDrafts[doorId] = code
        if (persistNow) persist()
    }

    fun clearPuzzleDraft(doorId: String) {
        puzzleDrafts.remove(doorId)
        persist()
    }

    private fun rebuildPuzzleDoors(base: List<PuzzleDoor> = _puzzleDoors.value) {
        val src = if (base.isEmpty()) seedPuzzleDoors() else base
        _puzzleDoors.value = src.map { d ->
            val unlocked = d.isUnlocked || (d.doorId in puzzleUnlockedIds)
            if (unlocked) puzzleUnlockedIds += d.doorId
            d.copy(isUnlocked = unlocked)
        }
    }

    suspend fun syncPuzzleDoors(): Result<List<PuzzleDoor>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.fetchPuzzleDoorsRemote()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { d ->
                    if (d.isUnlocked) {
                        puzzleUnlockedIds += d.doorId
                        puzzleAwardedIds += d.doorId
                    }
                }
                rebuildPuzzleDoors(list)
                persist()
                return Result.success(_puzzleDoors.value)
            }
        }
        rebuildPuzzleDoors(seedPuzzleDoors())
        return Result.success(_puzzleDoors.value)
    }

    suspend fun runPuzzleDoor(
        doorId: String,
        sourceCode: String,
        attemptUnlock: Boolean
    ): PuzzleRunResult {
        val catalog = _puzzleDoors.value.ifEmpty { seedPuzzleDoors() }
        val idx = catalog.indexOfFirst { it.doorId == doorId }.takeIf { it >= 0 } ?: 0
        val door = catalog[idx]
        val nextDoorId = catalog.getOrNull(idx + 1)?.doorId
        savePuzzleDraft(doorId, sourceCode, persistNow = true)

        if (sourceCode.trim().isEmpty()) {
            return PuzzleRunResult(
                status = PuzzleRunStatus.WRONG_KEY,
                feedback = "Write your ${door.functionName}(...) function before running.",
                nextDoorId = nextDoorId
            )
        }

        if (EduSyncApiClient.hasToken()) {
            val remote = Stage2RemoteApi.runPuzzleDoorRemote(doorId, sourceCode, attemptUnlock)
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                if (res.status == PuzzleRunStatus.UNLOCKED) {
                    puzzleUnlockedIds += door.doorId
                    puzzleAwardedIds += door.doorId
                    rebuildPuzzleDoors()
                    persist()
                    if (res.xpAwarded > 0) SessionRepository.restoreRemoteSessionIfPresent()
                }
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return PuzzleRunResult(
                    status = PuzzleRunStatus.ERROR,
                    errorType = "ConnectionError",
                    feedback = "Couldn't reach the execution server. Your draft is safe — try again.",
                    nextDoorId = nextDoorId
                )
            }
        }

        detectUnsafePython(sourceCode)?.let { warning ->
            return PuzzleRunResult(
                status = PuzzleRunStatus.ERROR,
                errorType = "RestrictedImport",
                feedback = warning,
                nextDoorId = nextDoorId
            )
        }

        if (!EduSyncApiClient.hasToken()) {
            return PuzzleRunResult(
                status = PuzzleRunStatus.ERROR,
                errorType = "AuthRequired",
                feedback = "Sign in to execute your code in the live Python sandbox.",
                nextDoorId = nextDoorId
            )
        }

        val harness = if (door.doorId == "fib-lock") {
            buildString {
                append("import json\n")
                append(sourceCode)
                appendLine()
                appendLine("_res = []")
                appendLine("for _n, _exp in [(0, 0), (1, 1), (2, 1), (5, 5), (10, 55)]:")
                appendLine("    try:")
                appendLine("        _act = fib(_n)")
                appendLine("        _res.append({'passed': (_act == _exp), 'actual': repr(_act)})")
                appendLine("    except Exception as _e:")
                appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
                appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
            }
        } else {
            buildString {
                append("import json\n")
                append(sourceCode)
                appendLine()
                appendLine("_res = []")
                appendLine("for _txt, _sh, _exp in [('DEF', 3, 'ABC'), ('ABC', 3, 'XYZ'), ('KHOOR', 3, 'HELLO'), ('ZRUOG', 3, 'WORLD')]:")
                appendLine("    try:")
                appendLine("        _act = caesar_decode(_txt, _sh)")
                appendLine("        _res.append({'passed': (_act == _exp), 'actual': repr(_act)})")
                appendLine("    except Exception as _e:")
                appendLine("        _res.append({'passed': False, 'actual': type(_e).__name__ + ': ' + str(_e)})")
                appendLine("print('__EDUSYNC_JSON__' + json.dumps(_res))")
            }
        }

        val exec = Stage2RemoteApi.executeCode("python", harness, "", null)
        return exec.fold(
            onSuccess = { run ->
                val stdout = run.stdout.take(4096)
                val stderr = run.stderr.take(4096)
                if (run.exitCode != 0 || stderr.isNotBlank()) {
                    val (errType, lineNo, msg) = parsePythonError(stderr)
                    return@fold PuzzleRunResult(
                        status = PuzzleRunStatus.ERROR,
                        errorType = errType,
                        lineNumber = lineNo?.let { (it - 1).coerceAtLeast(1) },
                        feedback = msg,
                        nextDoorId = nextDoorId
                    )
                }

                val userStdout = stdout.lineSequence()
                    .filter { !it.startsWith("__EDUSYNC_JSON__") }
                    .joinToString("\n")
                    .trim()
                val jsonLine = stdout.lineSequence()
                    .firstOrNull { it.startsWith("__EDUSYNC_JSON__") }
                    ?.removePrefix("__EDUSYNC_JSON__")
                    .orEmpty()
                val parsedRows = parseBattleJsonRows(jsonLine)

                val meta = if (door.doorId == "fib-lock") {
                    listOf(
                        Triple("F(0)", "0", false),
                        Triple("F(1)", "1", false),
                        Triple("F(2)", "1", false),
                        Triple("F(5)", "5", false),
                        Triple("F(10)", "55", false)
                    )
                } else {
                    listOf(
                        Triple("decode('DEF', 3)", "'ABC'", false),
                        Triple("decode('ABC', 3)", "'XYZ'", false),
                        Triple("Check #3", "'HELLO'", true),
                        Triple("Check #4", "'WORLD'", true)
                    )
                }
                val tests = meta.mapIndexed { i, (label, exp, hidden) ->
                    val row = parsedRows.getOrNull(i)
                    PuzzleTestResult(
                        index = i + 1,
                        label = label,
                        isHidden = hidden,
                        passed = row?.first == true,
                        actual = if (hidden) "" else (row?.second ?: "—"),
                        expected = if (hidden) "" else exp
                    )
                }
                val allOk = tests.isNotEmpty() && tests.all { it.passed }

                if (!attemptUnlock) {
                    return@fold PuzzleRunResult(
                        status = if (allOk) PuzzleRunStatus.TEST_OK else PuzzleRunStatus.WRONG_KEY,
                        stdout = userStdout,
                        feedback = if (allOk) {
                            "Function checks passed! Tap Unlock Door to release the lock."
                        } else {
                            "Some checks failed — inspect the results below before unlocking."
                        },
                        nextDoorId = nextDoorId,
                        tests = tests
                    )
                }

                if (allOk) {
                    val first = door.doorId !in puzzleAwardedIds
                    puzzleUnlockedIds += door.doorId
                    puzzleAwardedIds += door.doorId
                    rebuildPuzzleDoors()
                    persist()
                    val xp = if (first) {
                        SessionRepository.awardXpAndCoins(door.xpReward, door.coinReward)
                        door.xpReward
                    } else 0
                    PuzzleRunResult(
                        status = PuzzleRunStatus.UNLOCKED,
                        stdout = userStdout,
                        keyAccepted = door.expectedKey,
                        xpAwarded = xp,
                        alreadyUnlocked = !first,
                        feedback = if (first) {
                            "Vault Unlocked! Key Accepted: ${door.expectedKey} (+${door.xpReward} XP)"
                        } else {
                            "Vault Unlocked! Key Accepted: ${door.expectedKey} (Already unlocked • Replay)"
                        },
                        nextDoorId = nextDoorId,
                        tests = tests
                    )
                } else {
                    val hint = if (door.doorId == "fib-lock") {
                        "Vault Remains Locked — Wrong Key. Ensure fib(n) handles F(0)=0, F(1)=1, and returns the nth value (hardcoding print(55) won't unlock)."
                    } else {
                        "Vault Remains Locked — Wrong Key. Check modulo-26 wrap-around when shifting uppercase letters backwards."
                    }
                    PuzzleRunResult(
                        status = PuzzleRunStatus.WRONG_KEY,
                        stdout = userStdout,
                        feedback = hint,
                        nextDoorId = nextDoorId,
                        tests = tests
                    )
                }
            },
            onFailure = { err ->
                PuzzleRunResult(
                    status = PuzzleRunStatus.ERROR,
                    errorType = "NetworkError",
                    feedback = err.message?.take(120) ?: "Couldn't reach the Python sandbox. Try again.",
                    nextDoorId = nextDoorId
                )
            }
        )
    }

    private const val DAILY_CHEST_COOLDOWN_MS = 86_400_000L // 24h
    private const val DAILY_CHEST_REWARD_COINS = 25
    private const val DAILY_CHEST_REWARD_XP = 50

    private fun seedShopItems(): List<CodingShopItem> = listOf(
        CodingShopItem(
            id = "item_shield",
            name = "Streak Shield Guard",
            description = "Protects your coding streak if you skip a day.",
            cost = 100,
            icon = "",
            category = "POWERUP",
            iconKey = "shield",
            isStackable = true
        ),
        CodingShopItem(
            id = "item_duck",
            name = "AI Debugging Duck",
            description = "Dynamic hints for tricky coding errors inside the editor.",
            cost = 150,
            icon = "",
            category = "COMPANION",
            iconKey = "bug",
            isStackable = false
        ),
        CodingShopItem(
            id = "theme_dracula",
            name = "Dracula Midnight Theme",
            description = "Deep midnight violet border accents across your workspace.",
            cost = 300,
            icon = "",
            category = "THEME",
            iconKey = "style",
            isStackable = false
        ),
        CodingShopItem(
            id = "theme_cyberpunk",
            name = "Cyberpunk Synth Theme",
            description = "Vibrant cyan-violet glow border accents for your editor.",
            cost = 400,
            icon = "",
            category = "THEME",
            iconKey = "palette",
            isStackable = false
        )
    )

    private val _shopItems = MutableStateFlow(seedShopItems())
    val shopItems: StateFlow<List<CodingShopItem>> = _shopItems.asStateFlow()

    private var lastDailyChestClaimMs: Long = 0L
    private val equippedShopIds = LinkedHashSet<String>()
    private val shopItemCounts = LinkedHashMap<String, Int>()
    private val _dailyChestStatus = MutableStateFlow(DailyChestStatus())
    val dailyChestStatus: StateFlow<DailyChestStatus> = _dailyChestStatus.asStateFlow()

    private val _chestClaimed = MutableStateFlow(false)
    val chestClaimed: StateFlow<Boolean> = _chestClaimed.asStateFlow()

    private fun computeDailyChestStatus(nextOverrideMs: Long = 0L): DailyChestStatus {
        val now = System.currentTimeMillis()
        val nextAt = if (nextOverrideMs > 0L) nextOverrideMs else if (lastDailyChestClaimMs > 0L) {
            lastDailyChestClaimMs + DAILY_CHEST_COOLDOWN_MS
        } else 0L
        val canClaim = nextAt <= now
        return DailyChestStatus(
            canClaim = canClaim,
            nextClaimAtMs = if (canClaim) 0L else nextAt,
            cooldownSeconds = DAILY_CHEST_COOLDOWN_MS / 1000L,
            rewardCoins = DAILY_CHEST_REWARD_COINS,
            rewardXp = DAILY_CHEST_REWARD_XP
        )
    }

    suspend fun syncShopState(): Result<List<CodingShopItem>> {
        if (EduSyncApiClient.hasToken()) {
            val remote = ShopAndCertRemoteApi.fetchShopState()
            if (remote.isSuccess) {
                val st = remote.getOrThrow()
                _dailyChestStatus.value = st.dailyChest
                if (!st.dailyChest.canClaim && st.dailyChest.nextClaimAtMs > 0L) {
                    lastDailyChestClaimMs = st.dailyChest.nextClaimAtMs - DAILY_CHEST_COOLDOWN_MS
                }
                equippedShopIds.clear()
                shopItemCounts.clear()
                st.items.forEach { it ->
                    if (it.ownedCount > 0 || it.owned) {
                        shopItemCounts[it.id] = maxOf(1, it.ownedCount)
                    }
                    if (it.isEquipped) equippedShopIds += it.id
                }
                _shopItems.value = st.items
                persist()
                SessionRepository.restoreRemoteSessionIfPresent()
                return Result.success(_shopItems.value)
            }
        }
        _dailyChestStatus.value = computeDailyChestStatus()
        _shopItems.value = seedShopItems().map { base ->
            val cnt = shopItemCounts[base.id] ?: if (base.owned) 1 else 0
            base.copy(
                owned = cnt > 0,
                ownedCount = cnt,
                isEquipped = base.id in equippedShopIds
            )
        }
        return Result.success(_shopItems.value)
    }

    suspend fun purchaseShopItemAsync(itemId: String): Pair<Boolean, String> {
        val item = _shopItems.value.find { it.id == itemId } ?: return false to "Item not found"
        if (item.owned && !item.isStackable) return true to "${item.name} is already owned"
        val curCoins = SessionRepository.session.value?.coins ?: 0
        if (curCoins < item.cost) {
            return false to "You need ${item.cost - curCoins} more Coins to unlock ${item.name}"
        }

        if (EduSyncApiClient.hasToken()) {
            val remote = ShopAndCertRemoteApi.purchaseShopItem(itemId)
            if (remote.isSuccess) {
                val cnt = (shopItemCounts[itemId] ?: 0) + 1
                shopItemCounts[itemId] = if (item.isStackable) cnt else 1
                _shopItems.value = _shopItems.value.map {
                    if (it.id == itemId) it.copy(owned = true, ownedCount = shopItemCounts[itemId] ?: 1) else it
                }
                persist()
                SessionRepository.restoreRemoteSessionIfPresent()
                return true to "Redeemed ${item.name}!"
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return false to (msg.takeIf { it.isNotBlank() }?.take(100) ?: "Purchase failed. Try again.")
            }
        }

        if (!SessionRepository.spendCoins(item.cost)) {
            return false to "You need ${item.cost - curCoins} more Coins to unlock ${item.name}"
        }
        val newCnt = if (item.isStackable) (shopItemCounts[itemId] ?: 0) + 1 else 1
        shopItemCounts[itemId] = newCnt
        _shopItems.value = _shopItems.value.map {
            if (it.id == itemId) it.copy(owned = true, ownedCount = newCnt) else it
        }
        persist()
        return true to "Redeemed ${item.name}!"
    }

    suspend fun equipShopItem(itemId: String, equipped: Boolean): Result<Unit> {
        val target = _shopItems.value.find { it.id == itemId } ?: return Result.failure(IllegalArgumentException("Item not found"))
        if (!target.owned) return Result.failure(IllegalStateException("Item not owned"))

        if (equipped) {
            val sameCat = _shopItems.value.filter { it.category == target.category }.map { it.id }.toSet()
            equippedShopIds.removeAll(sameCat)
            equippedShopIds += itemId
        } else {
            equippedShopIds.remove(itemId)
        }
        _shopItems.value = _shopItems.value.map { it ->
            when {
                it.id == itemId -> it.copy(isEquipped = equipped)
                equipped && it.category == target.category -> it.copy(isEquipped = false)
                else -> it
            }
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            ShopAndCertRemoteApi.equipShopItem(itemId, equipped)
        }
        return Result.success(Unit)
    }

    suspend fun claimDailyChestAsync(): ChestClaimResult {
        val current = _dailyChestStatus.value
        val now = System.currentTimeMillis()
        if (!current.canClaim && current.nextClaimAtMs > now) {
            return ChestClaimResult(
                success = false,
                nextClaimAtMs = current.nextClaimAtMs,
                message = "Already claimed. Come back after cooldown."
            )
        }

        if (EduSyncApiClient.hasToken()) {
            val remote = ShopAndCertRemoteApi.claimDailyChest()
            if (remote.isSuccess) {
                val res = remote.getOrThrow()
                lastDailyChestClaimMs = now
                _dailyChestStatus.value = computeDailyChestStatus(res.nextClaimAtMs)
                persist()
                SessionRepository.restoreRemoteSessionIfPresent()
                return res
            }
            val msg = remote.exceptionOrNull()?.message.orEmpty()
            if (!msg.contains("404")) {
                return ChestClaimResult(
                    success = false,
                    nextClaimAtMs = current.nextClaimAtMs,
                    message = msg.take(100).ifBlank { "Couldn't open chest right now." }
                )
            }
        }

        lastDailyChestClaimMs = now
        val nextAt = now + DAILY_CHEST_COOLDOWN_MS
        _dailyChestStatus.value = computeDailyChestStatus(nextAt)
        SessionRepository.awardXpAndCoins(DAILY_CHEST_REWARD_XP, DAILY_CHEST_REWARD_COINS)
        persist()
        return ChestClaimResult(
            success = true,
            coinsAwarded = DAILY_CHEST_REWARD_COINS,
            xpAwarded = DAILY_CHEST_REWARD_XP,
            newBalance = SessionRepository.session.value?.coins ?: 0,
            nextClaimAtMs = nextAt
        )
    }

    private val _remoteChallenges = MutableStateFlow<List<RemoteCodingChallenge>>(emptyList())
    val remoteChallenges: StateFlow<List<RemoteCodingChallenge>> = _remoteChallenges.asStateFlow()

    private val _runHistory = MutableStateFlow<List<RemoteCodeRunHistoryItem>>(emptyList())
    val runHistory: StateFlow<List<RemoteCodeRunHistoryItem>> = _runHistory.asStateFlow()

    suspend fun syncFromBackend() {
        if (!EduSyncApiClient.hasToken()) return
        Stage2RemoteApi.fetchChallenges().onSuccess { _remoteChallenges.value = it }
        Stage2RemoteApi.fetchRunHistory().onSuccess { _runHistory.value = it }
    }

    suspend fun runCodeLive(
        language: String,
        sourceCode: String,
        stdin: String? = null,
        challengeId: String? = null
    ): Result<RemoteStage2CodeRunResult> {
        val result = Stage2RemoteApi.executeCode(language, sourceCode, stdin, challengeId)
        result.onSuccess { res ->
            Stage2RemoteApi.fetchRunHistory().onSuccess { _runHistory.value = it }
            if (res.xpAwarded > 0) {
                SessionRepository.restoreRemoteSessionIfPresent()
            }
        }
        return result
    }

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    fun purchaseShopItem(itemId: String): String {
        val item = _shopItems.value.find { it.id == itemId } ?: return "Item not found"
        if (item.owned && !item.isStackable) return "Already owned"
        val cur = SessionRepository.session.value?.coins ?: 0
        if (!SessionRepository.spendCoins(item.cost)) {
            return "You need ${item.cost - cur} more Coins to unlock ${item.name}"
        }
        val newCnt = if (item.isStackable) (shopItemCounts[itemId] ?: 0) + 1 else 1
        shopItemCounts[itemId] = newCnt
        _shopItems.value = _shopItems.value.map {
            if (it.id == itemId) it.copy(owned = true, ownedCount = newCnt) else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                ShopAndCertRemoteApi.purchaseShopItem(itemId)
                    .onSuccess { SessionRepository.restoreRemoteSessionIfPresent() }
            }
        }
        return "Redeemed ${item.name}!"
    }

    fun claimWeeklyChest(): String {
        if (_chestClaimed.value) return "Weekly chest already claimed"
        val streak = SessionRepository.session.value?.currentStreak ?: 0
        if (streak < 7) return "Reach a 7-day streak to unlock (Current: ${streak}d)"
        _chestClaimed.value = true
        SessionRepository.awardXpAndCoins(100, 50)
        persist()
        return "Weekly Streak Chest Claimed! +100 XP & +50 Coins!"
    }

    fun toggleCourseModuleComplete(courseId: String, moduleId: String) {
        val key = "$courseId:$moduleId"
        val firstAward = key !in awardedCourseModules
        val course = _courses.value.find { it.id == courseId } ?: return
        val mod = course.modules.find { it.id == moduleId } ?: return
        completedCourseModules += key
        if (firstAward) {
            awardedCourseModules += key
            SessionRepository.awardXpAndCoins(mod.credits, mod.coinReward)
        }
        rebuildCourses()
        persist()
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        appendLine(PersistenceCodec.joinFields("CH", _chestClaimed.value))
        _shopItems.value.filter { it.owned }.forEach { item ->
            appendLine(PersistenceCodec.joinFields("SO", item.id))
        }
        appendLine(PersistenceCodec.joinFields("DC", lastDailyChestClaimMs))
        equippedShopIds.forEach { id -> appendLine(PersistenceCodec.joinFields("SE", id)) }
        shopItemCounts.forEach { (id, cnt) -> appendLine(PersistenceCodec.joinFields("SQ", id, cnt)) }
        _courses.value.forEach { c ->
            c.modules.filter { it.completed }.forEach { mod ->
                appendLine(PersistenceCodec.joinFields("CM", c.id, mod.id))
            }
        }
        awardedCourseModules.forEach { key ->
            appendLine(PersistenceCodec.joinFields("CX", key))
        }
        appendLine(PersistenceCodec.joinFields("QL", questUnlockedLevel))
        questCompletedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("QC", id)) }
        questXpAwardedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("QX", id)) }
        questBestCode.forEach { (id, code) -> appendLine(PersistenceCodec.joinFields("QB", id, code)) }
        questDrafts.forEach { (id, code) -> appendLine(PersistenceCodec.joinFields("QD", id, code)) }
        appendLine(PersistenceCodec.joinFields("BS", battleWins, battleLosses, battleDraws))
        solvedBugIds.forEach { id -> appendLine(PersistenceCodec.joinFields("BH", id)) }
        awardedBugIds.forEach { id -> appendLine(PersistenceCodec.joinFields("BX", id)) }
        bossBestPassed.forEach { (id, best) -> appendLine(PersistenceCodec.joinFields("BP", id, best)) }
        bossDefeatedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("BD", id)) }
        bossAwardedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("BXB", id)) }
        bossDrafts.forEach { (id, code) -> appendLine(PersistenceCodec.joinFields("BR", id, code)) }
        arenaSolvedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("AS", id)) }
        arenaAwardedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("AXA", id)) }
        arenaDrafts.forEach { (k, code) -> appendLine(PersistenceCodec.joinFields("AD", k, code)) }
        coachCompletedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("CC", id)) }
        coachAwardedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("CCX", id)) }
        coachUnlockedHints.forEach { (id, step) -> appendLine(PersistenceCodec.joinFields("CCH", id, step)) }
        coachDrafts.forEach { (id, code) -> appendLine(PersistenceCodec.joinFields("CCD", id, code)) }
        devPathCompletedKeys.forEach { k -> appendLine(PersistenceCodec.joinFields("DP", k)) }
        devPathAwardedKeys.forEach { k -> appendLine(PersistenceCodec.joinFields("DPX", k)) }
        devPathDrafts.forEach { (k, code) -> appendLine(PersistenceCodec.joinFields("DPD", k, code)) }
        puzzleUnlockedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("PZ", id)) }
        puzzleAwardedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("PZX", id)) }
        puzzleDrafts.forEach { (id, code) -> appendLine(PersistenceCodec.joinFields("PZD", id, code)) }
        appendLine(PersistenceCodec.joinFields("OP", predictorCurrentStreak, predictorBestStreak, predictorLastSnippetId.orEmpty()))
        predictorSolvedIds.forEach { id -> appendLine(PersistenceCodec.joinFields("OPX", id)) }
        predictorSeenIds.forEach { id -> appendLine(PersistenceCodec.joinFields("OPS", id)) }
        appendLine(PersistenceCodec.joinFields("PG", playgroundRunsCount))
        playgroundDrafts.forEach { (lang, code) -> appendLine(PersistenceCodec.joinFields("PGD", lang, code)) }
    }

    internal fun restoreState(raw: String) {
        var claimed = false
        val ownedIds = mutableSetOf<String>()
        var dcMs = 0L
        val eqIds = LinkedHashSet<String>()
        val sqCounts = LinkedHashMap<String, Int>()
        val completedModules = mutableSetOf<Pair<String, String>>()
        val cxAwarded = LinkedHashSet<String>()
        var unlockedLvl = 1
        val qDone = LinkedHashSet<String>()
        val qXp = LinkedHashSet<String>()
        val qBest = LinkedHashMap<String, String>()
        val qDraft = LinkedHashMap<String, String>()
        var bW = 0; var bL = 0; var bD = 0
        val bhDone = LinkedHashSet<String>()
        val bhXp = LinkedHashSet<String>()
        val bBest = LinkedHashMap<String, Int>()
        val bDef = LinkedHashSet<String>()
        val bXp = LinkedHashSet<String>()
        val bDraft = LinkedHashMap<String, String>()
        val aDone = LinkedHashSet<String>()
        val aXp = LinkedHashSet<String>()
        val aDraft = LinkedHashMap<String, String>()
        val ccDone = LinkedHashSet<String>()
        val ccXp = LinkedHashSet<String>()
        val ccHints = LinkedHashMap<String, Int>()
        val ccDraft = LinkedHashMap<String, String>()
        val dpDone = LinkedHashSet<String>()
        val dpXp = LinkedHashSet<String>()
        val dpDraft = LinkedHashMap<String, String>()
        val pzDone = LinkedHashSet<String>()
        val pzXp = LinkedHashSet<String>()
        val pzDraft = LinkedHashMap<String, String>()
        var opStreak = 0; var opBest = 0; var opLast: String? = null
        val opSolved = LinkedHashSet<String>()
        val opSeen = LinkedHashSet<String>()
        var pgRuns = 0
        val pgDrafts = LinkedHashMap<String, String>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "CH" -> if (p.size >= 2) claimed = p[1].toBoolean()
                    "SO" -> if (p.size >= 2) ownedIds += p[1]
                    "DC" -> if (p.size >= 2) dcMs = p[1].toLongOrNull() ?: 0L
                    "SE" -> if (p.size >= 2) eqIds += p[1]
                    "SQ" -> if (p.size >= 3) sqCounts[p[1]] = p[2].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    "CM" -> if (p.size >= 3) completedModules += (p[1] to p[2])
                    "CX" -> if (p.size >= 2) cxAwarded += p[1]
                    "QL" -> if (p.size >= 2) unlockedLvl = p[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    "QC" -> if (p.size >= 2) qDone += p[1]
                    "QX" -> if (p.size >= 2) qXp += p[1]
                    "QB" -> if (p.size >= 3) qBest[p[1]] = p[2]
                    "QD" -> if (p.size >= 3) qDraft[p[1]] = p[2]
                    "BS" -> if (p.size >= 4) {
                        bW = p[1].toIntOrNull() ?: 0
                        bL = p[2].toIntOrNull() ?: 0
                        bD = p[3].toIntOrNull() ?: 0
                    }
                    "BH" -> if (p.size >= 2) bhDone += p[1]
                    "BX" -> if (p.size >= 2) bhXp += p[1]
                    "BP" -> if (p.size >= 3) bBest[p[1]] = p[2].toIntOrNull()?.coerceAtLeast(0) ?: 0
                    "BD" -> if (p.size >= 2) bDef += p[1]
                    "BXB" -> if (p.size >= 2) bXp += p[1]
                    "BR" -> if (p.size >= 3) bDraft[p[1]] = p[2]
                    "AS" -> if (p.size >= 2) aDone += p[1]
                    "AXA" -> if (p.size >= 2) aXp += p[1]
                    "AD" -> if (p.size >= 3) aDraft[p[1]] = p[2]
                    "CC" -> if (p.size >= 2) ccDone += p[1]
                    "CCX" -> if (p.size >= 2) ccXp += p[1]
                    "CCH" -> if (p.size >= 3) ccHints[p[1]] = p[2].toIntOrNull()?.coerceIn(0, 3) ?: 0
                    "CCD" -> if (p.size >= 3) ccDraft[p[1]] = p[2]
                    "DP" -> if (p.size >= 2) dpDone += p[1]
                    "DPX" -> if (p.size >= 2) dpXp += p[1]
                    "DPD" -> if (p.size >= 3) dpDraft[p[1]] = p[2]
                    "PZ" -> if (p.size >= 2) pzDone += p[1]
                    "PZX" -> if (p.size >= 2) pzXp += p[1]
                    "PZD" -> if (p.size >= 3) pzDraft[p[1]] = p[2]
                    "OP" -> if (p.size >= 3) {
                        opStreak = p[1].toIntOrNull()?.coerceAtLeast(0) ?: 0
                        opBest = p[2].toIntOrNull()?.coerceAtLeast(0) ?: 0
                        opLast = p.getOrNull(3)?.takeIf { it.isNotBlank() }
                    }
                    "OPX" -> if (p.size >= 2) opSolved += p[1]
                    "OPS" -> if (p.size >= 2) opSeen += p[1]
                    "PG" -> if (p.size >= 2) pgRuns = p[1].toIntOrNull()?.coerceAtLeast(0) ?: 0
                    "PGD" -> if (p.size >= 3) pgDrafts[p[1]] = p[2]
                }
            }
        }
        _chestClaimed.value = claimed
        lastDailyChestClaimMs = dcMs
        _dailyChestStatus.value = computeDailyChestStatus()
        equippedShopIds.clear(); equippedShopIds.addAll(eqIds)
        shopItemCounts.clear()
        ownedIds.forEach { id -> shopItemCounts[id] = 1 }
        shopItemCounts.putAll(sqCounts)
        _shopItems.value = seedShopItems().map { base ->
            val cnt = shopItemCounts[base.id] ?: 0
            base.copy(
                owned = cnt > 0,
                ownedCount = cnt,
                isEquipped = base.id in equippedShopIds
            )
        }
        completedCourseModules.clear()
        completedModules.forEach { (cid, mid) -> completedCourseModules += "$cid:$mid" }
        awardedCourseModules.clear()
        awardedCourseModules.addAll(cxAwarded)
        // Treat previously completed local modules as already awarded so upgrades never re-award XP
        awardedCourseModules.addAll(completedCourseModules)
        rebuildCourses(seedCourses())
        questUnlockedLevel = unlockedLvl
        questCompletedIds.clear(); questCompletedIds.addAll(qDone)
        questXpAwardedIds.clear(); questXpAwardedIds.addAll(qXp)
        questBestCode.clear(); questBestCode.putAll(qBest)
        questDrafts.clear(); questDrafts.putAll(qDraft)
        rebuildQuestCatalog(seedQuestMissions())
        battleWins = bW; battleLosses = bL; battleDraws = bD
        _battleConfig.value = _battleConfig.value.copy(stats = CodeBattleStats(bW, bL, bD))
        solvedBugIds.clear(); solvedBugIds.addAll(bhDone)
        awardedBugIds.clear(); awardedBugIds.addAll(bhXp)
        rebuildBugTickets(seedBugTickets())
        bossBestPassed.clear(); bossBestPassed.putAll(bBest)
        bossDefeatedIds.clear(); bossDefeatedIds.addAll(bDef)
        bossAwardedIds.clear(); bossAwardedIds.addAll(bXp)
        bossDrafts.clear(); bossDrafts.putAll(bDraft)
        rebuildBossRaids(seedBossRaids())
        arenaSolvedIds.clear(); arenaSolvedIds.addAll(aDone)
        arenaAwardedIds.clear(); arenaAwardedIds.addAll(aXp)
        arenaDrafts.clear(); arenaDrafts.putAll(aDraft)
        rebuildArenaProblems(seedArenaProblems())
        coachCompletedIds.clear(); coachCompletedIds.addAll(ccDone)
        coachAwardedIds.clear(); coachAwardedIds.addAll(ccXp)
        coachUnlockedHints.clear(); coachUnlockedHints.putAll(ccHints)
        coachDrafts.clear(); coachDrafts.putAll(ccDraft)
        rebuildCoachDrills(seedCoachDrills())
        devPathCompletedKeys.clear(); devPathCompletedKeys.addAll(dpDone)
        devPathAwardedKeys.clear(); devPathAwardedKeys.addAll(dpXp)
        devPathDrafts.clear(); devPathDrafts.putAll(dpDraft)
        rebuildDevPathTracks(seedDevPathTracks())
        puzzleUnlockedIds.clear(); puzzleUnlockedIds.addAll(pzDone)
        puzzleAwardedIds.clear(); puzzleAwardedIds.addAll(pzXp)
        puzzleDrafts.clear(); puzzleDrafts.putAll(pzDraft)
        rebuildPuzzleDoors(seedPuzzleDoors())
        predictorCurrentStreak = opStreak
        predictorBestStreak = opBest
        predictorLastSnippetId = opLast
        predictorSolvedIds.clear(); predictorSolvedIds.addAll(opSolved)
        predictorSeenIds.clear(); predictorSeenIds.addAll(opSeen)
        playgroundRunsCount = pgRuns
        playgroundDrafts.clear(); playgroundDrafts.putAll(pgDrafts)
        playgroundSession = playgroundSession.copy(
            runsCount = maxOf(playgroundSession.runsCount, pgRuns),
            drafts = LinkedHashMap(pgDrafts)
        )
    }
}
