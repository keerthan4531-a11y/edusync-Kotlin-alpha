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
import com.edusync.core.model.CodingChallenge
import com.edusync.core.model.CodingShopItem
import com.edusync.core.model.CourseModuleTopic
import com.edusync.core.model.DevPathCourse
import com.edusync.core.model.DevPathLesson
import com.edusync.core.model.LanguageCourse
import com.edusync.core.model.OutputPredictQuestion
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
            doorTitle = "Vault Door #1 — Fibonacci Password",
            story = "The ancient vault door requires a Fibonacci password sequence to release its magnetic lock.",
            clues = listOf(
                "Sequence starts with 0, 1",
                "Every subsequent number = sum of the previous two numbers",
                "The 10th Fibonacci number F(10) unlocks the door."
            ),
            initialCode = "def fib(n):\n    if n <= 0: return 0\n    if n == 1: return 1\n    a, b = 0, 1\n    for _ in range(2, n + 1):\n        a, b = b, a + b\n    return b\n\nprint(fib(10))",
            expectedKey = "55"
        ),
        CodePuzzleItem(
            id = "cipher-lock",
            doorTitle = "Secret Gate #2 — Caesar Shift Password",
            story = "Decipher the encrypted password 'KHOOR' shifted backwards by 3 letters.",
            clues = listOf(
                "Caesar cipher shifts each character by -3 positions.",
                "Output the decrypted uppercase word to unlock the gate."
            ),
            initialCode = "cipher = 'KHOOR'\ndecrypted = ''.join(chr(ord(c) - 3) for c in cipher)\nprint(decrypted)",
            expectedKey = "HELLO"
        )
    )

    val outputQuestions = listOf(
        OutputPredictQuestion(
            id = "oq1",
            codeSnippet = "x = [1, 2, 3]\nprint(x[::-1])",
            options = listOf("[1, 2, 3]", "[3, 2, 1]", "3", "SyntaxError"),
            correctIndex = 1,
            explanation = "`x[::-1]` reverses the list to `[3, 2, 1]`."
        ),
        OutputPredictQuestion(
            id = "oq2",
            codeSnippet = "a = '5' + '5'\nprint(int(a) * 2)",
            options = listOf("10", "55", "110", "25"),
            correctIndex = 2,
            explanation = "'5' + '5' = '55', int('55') * 2 = 110."
        ),
        OutputPredictQuestion(
            id = "oq3",
            codeSnippet = "print(type(1 / 2))",
            options = listOf("<class 'int'>", "<class 'float'>", "<class 'double'>", "0.5"),
            correctIndex = 1,
            explanation = "In Python 3, `/` always returns `<class 'float'>`."
        )
    )

    private val _courses = MutableStateFlow(
        listOf(
            LanguageCourse(
                id = "c",
                title = "C Programming Mastery",
                description = "Fundamentals of C programming — the mother of modern languages.",
                difficulty = "Beginner",
                duration = "6 weeks",
                totalCredits = 500,
                modules = listOf(
                    CourseModuleTopic("c_1", "Introduction to C", listOf("History", "Environment", "First Program"), 30),
                    CourseModuleTopic("c_2", "Variables & Data Types", listOf("Types", "Constants", "Type casting"), 40),
                    CourseModuleTopic("c_3", "Operators & Control Flow", listOf("Loops", "Switch", "Bitwise"), 50),
                    CourseModuleTopic("c_4", "Pointers & Memory", listOf("Pointer basics", "malloc/free", "Arrays"), 65)
                )
            ),
            LanguageCourse(
                id = "cpp",
                title = "C++ Object-Oriented Programming",
                description = "Master OOP concepts, Inheritance, Polymorphism, Templates & STL.",
                difficulty = "Intermediate",
                duration = "5 weeks",
                totalCredits = 600,
                modules = listOf(
                    CourseModuleTopic("cpp_1", "C++ Basics & I/O", listOf("Namespaces", "cin/cout", "References"), 35),
                    CourseModuleTopic("cpp_2", "OOP Fundamentals", listOf("Classes", "Constructors", "Encapsulation"), 45),
                    CourseModuleTopic("cpp_3", "Inheritance & Polymorphism", listOf("Virtual functions", "Override"), 60),
                    CourseModuleTopic("cpp_4", "STL Containers & Algorithms", listOf("Vector", "Map", "Sort"), 65)
                )
            ),
            LanguageCourse(
                id = "python",
                title = "Python Programming & Data Science",
                description = "Learn Python for automation, data structures, and ML workflows.",
                difficulty = "Intermediate",
                duration = "8 weeks",
                totalCredits = 800,
                modules = listOf(
                    CourseModuleTopic("py_1", "Python Basics", listOf("Variables", "Types", "Slicing"), 30),
                    CourseModuleTopic("py_2", "Control Structures & Functions", listOf("Loops", "Lambda", "Recursion"), 45),
                    CourseModuleTopic("py_3", "Data Structures", listOf("Lists", "Dicts", "Sets", "Tuples"), 55),
                    CourseModuleTopic("py_4", "Boss: Snake Charmer Engine", listOf("Grid movement", "Coordinates"), 100)
                )
            )
        )
    )
    val courses: StateFlow<List<LanguageCourse>> = _courses.asStateFlow()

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

    private val _shopItems = MutableStateFlow(
        listOf(
            CodingShopItem("theme_cyberpunk", "Cyberpunk Synth Theme", "Vibrant neon-pink and violet glow border overlays.", 400, "🌆"),
            CodingShopItem("theme_dracula", "Dracula Midnight Theme", "Classic premium dark purple border accents.", 300, "🧛"),
            CodingShopItem("item_duck", "AI Debugging Duck", "Get dynamic hints on coding errors inside compiler.", 150, "🦆"),
            CodingShopItem("item_shield", "Streak Shield Guard", "Protects your coding streak if you skip a day.", 100, "🛡️")
        )
    )
    val shopItems: StateFlow<List<CodingShopItem>> = _shopItems.asStateFlow()

    private val _chestClaimed = MutableStateFlow(false)
    val chestClaimed: StateFlow<Boolean> = _chestClaimed.asStateFlow()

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
        if (item.owned) return "Already owned"
        if (!SessionRepository.spendCoins(item.cost)) return "Not enough coins (need ${item.cost})"
        _shopItems.value = _shopItems.value.map { if (it.id == itemId) it.copy(owned = true) else it }
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                ShopAndCertRemoteApi.purchaseShopItem(itemId)
                    .onSuccess { SessionRepository.restoreRemoteSessionIfPresent() }
            }
        }
        return "Purchased ${item.name}!"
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
        _courses.value = _courses.value.map { course ->
            if (course.id == courseId) {
                course.copy(
                    modules = course.modules.map { mod ->
                        if (mod.id == moduleId) {
                            val nowDone = !mod.completed
                            if (nowDone) SessionRepository.awardXpAndCoins(mod.credits, 15)
                            mod.copy(completed = nowDone)
                        } else mod
                    }
                )
            } else course
        }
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
        _courses.value.forEach { c ->
            c.modules.filter { it.completed }.forEach { mod ->
                appendLine(PersistenceCodec.joinFields("CM", c.id, mod.id))
            }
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
    }

    internal fun restoreState(raw: String) {
        var claimed = false
        val ownedIds = mutableSetOf<String>()
        val completedModules = mutableSetOf<Pair<String, String>>()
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
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "CH" -> if (p.size >= 2) claimed = p[1].toBoolean()
                    "SO" -> if (p.size >= 2) ownedIds += p[1]
                    "CM" -> if (p.size >= 3) completedModules += (p[1] to p[2])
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
                }
            }
        }
        _chestClaimed.value = claimed
        _shopItems.value = _shopItems.value.map { it.copy(owned = it.id in ownedIds) }
        _courses.value = _courses.value.map { c ->
            c.copy(modules = c.modules.map { m -> m.copy(completed = (c.id to m.id) in completedModules) })
        }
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
    }
}
