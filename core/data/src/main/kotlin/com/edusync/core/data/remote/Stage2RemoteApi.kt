package com.edusync.core.data.remote

import com.edusync.core.model.ArenaExample
import com.edusync.core.model.ArenaJudgeResult
import com.edusync.core.model.ArenaProblem
import com.edusync.core.model.ArenaRunStatus
import com.edusync.core.model.ArenaTestResult
import com.edusync.core.model.BossBattleRaid
import com.edusync.core.model.CoachDrill
import com.edusync.core.model.CoachExample
import com.edusync.core.model.CoachHintResult
import com.edusync.core.model.CoachRunResult
import com.edusync.core.model.CoachRunStatus
import com.edusync.core.model.CoachTestResult
import com.edusync.core.model.CourseModuleCompleteResult
import com.edusync.core.model.CourseModuleTopic
import com.edusync.core.model.DevPathMilestone
import com.edusync.core.model.DevPathRunResult
import com.edusync.core.model.DevPathRunStatus
import com.edusync.core.model.DevPathTestResult
import com.edusync.core.model.DevPathTrack
import com.edusync.core.model.LanguageCourse
import com.edusync.core.model.PlaygroundOutputStatus
import com.edusync.core.model.PlaygroundRunResult
import com.edusync.core.model.PredictorNextResult
import com.edusync.core.model.PredictorSnippet
import com.edusync.core.model.PredictorSubmitResult
import com.edusync.core.model.PuzzleDoor
import com.edusync.core.model.PuzzleRunResult
import com.edusync.core.model.PuzzleRunStatus
import com.edusync.core.model.PuzzleTestResult
import com.edusync.core.model.BossBattleResult
import com.edusync.core.model.BossBattleStatus
import com.edusync.core.model.BossStrikeResult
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
import com.edusync.core.model.CodeQuestCatalog
import com.edusync.core.model.CodeQuestMission
import com.edusync.core.model.CodeQuestRunResult
import com.edusync.core.model.CodeQuestRunStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteCodingChallenge(
    val id: String,
    val title: String,
    val description: String,
    val difficulty: String,
    val languages: List<String>,
    val xpReward: Int,
    val coinReward: Int
)

data class RemoteStage2CodeRunResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val passedAll: Boolean,
    val xpAwarded: Int
)

data class RemoteCodeRunHistoryItem(
    val id: String,
    val language: String,
    val challengeId: String?,
    val exitCode: Int,
    val createdAt: String
)

/**
 * Modular REST client for Stage 2 Coding & Piston Compiler endpoints (`/api/stage2/...`, `/api/compiler/...`).
 */
object Stage2RemoteApi {

    suspend fun fetchChallenges(): Result<List<RemoteCodingChallenge>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/stage2/challenges", null).mapCatching { root ->
            root.arr("data").map { c ->
                val langs = (c["languages"] as? List<*>)?.map { it.toString() }.orEmpty()
                RemoteCodingChallenge(
                    id = c.str("_id").ifBlank { c.str("id") },
                    title = c.str("title"),
                    description = c.str("description"),
                    difficulty = c.str("difficulty"),
                    languages = langs,
                    xpReward = c.intVal("xp_reward"),
                    coinReward = c.intVal("coin_reward")
                )
            }
        }
    }

    suspend fun executeCode(
        language: String,
        sourceCode: String,
        stdin: String? = null,
        challengeId: String? = null
    ): Result<RemoteStage2CodeRunResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "language" to language.trim().lowercase(),
            "source_code" to sourceCode,
            "stdin" to (stdin ?: ""),
            "challenge_id" to challengeId
        )
        val remote = EduSyncApiClient.executeAuthed("POST", "/api/compiler/execute", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing compiler response")
            RemoteStage2CodeRunResult(
                stdout = d.str("stdout"),
                stderr = d.str("stderr"),
                exitCode = d.intVal("exit_code"),
                passedAll = d.bool("passed_all"),
                xpAwarded = d.intVal("xp_awarded")
            )
        }
        if (remote.isSuccess) return@withContext remote
        // Automatic zero-key fallback: Wandbox (primary) -> Codapi (backup)
        val direct = executeCodeDirectWandbox(language, sourceCode, stdin ?: "")
        if (direct.isSuccess) direct else remote
    }

    suspend fun fetchRunHistory(): Result<List<RemoteCodeRunHistoryItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/compiler/history", null).mapCatching { root ->
                root.arr("data").map { h ->
                    val cid = h.str("challenge_id").ifBlank { null }
                    RemoteCodeRunHistoryItem(
                        id = h.str("_id").ifBlank { h.str("id") },
                        language = h.str("language"),
                        challengeId = cid,
                        exitCode = h.intVal("exit_code"),
                        createdAt = h.str("created_at").take(16).replace("T", " ")
                    )
                }
            }
        }

    suspend fun fetchCodeQuestMissions(): Result<CodeQuestCatalog> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/code-quest/missions", null).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing quest catalog")
            val unlocked = d.intVal("unlocked_level").coerceAtLeast(1)
            val missions = d.arr("missions").map { m ->
                val hints = (m["hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                val checks = (m["required_checks"] as? List<*>)?.map { it.toString() }.orEmpty()
                CodeQuestMission(
                    missionId = m.str("mission_id"),
                    levelNumber = m.intVal("level_number").coerceAtLeast(1),
                    worldName = m.str("world_name"),
                    title = m.str("title"),
                    story = m.str("story"),
                    task = m.str("task"),
                    starterCode = m.str("starter_code"),
                    expectedOutput = m.str("expected_output"),
                    hints = hints,
                    xpReward = m.intVal("xp_reward"),
                    coinReward = m.intVal("coin_reward"),
                    requiredChecks = checks,
                    unlocked = m.bool("unlocked"),
                    completed = m.bool("completed"),
                    bestCode = m.str("best_code").ifBlank { null },
                    lastDraft = m.str("last_draft").ifBlank { null }
                )
            }
            CodeQuestCatalog(unlockedLevel = unlocked, missions = missions)
        }
    }

    suspend fun runCodeQuestRemote(
        missionId: String,
        sourceCode: String
    ): Result<CodeQuestRunResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "mission_id" to missionId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", "/api/code-quest/run", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing quest run result")
            val status = when (d.str("status").uppercase()) {
                "PASSED" -> CodeQuestRunStatus.PASSED
                "FAILED" -> CodeQuestRunStatus.FAILED
                else -> CodeQuestRunStatus.ERROR
            }
            val rawLine = d.intVal("line_number")
            CodeQuestRunResult(
                status = status,
                stdout = d.str("stdout"),
                stderr = d.str("stderr"),
                expectedOutput = d.str("expected_output"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                xpAwarded = d.intVal("xp_awarded"),
                alreadyCompleted = d.bool("already_completed"),
                nextMissionId = d.str("next_mission_id").ifBlank { null },
                unlockedLevel = d.intVal("unlocked_level").coerceAtLeast(1)
            )
        }
    }

    suspend fun saveCodeQuestDraftRemote(
        missionId: String,
        sourceCode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "mission_id" to missionId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("PUT", "/api/code-quest/draft", body).map { }
    }

    suspend fun fetchCodeBattleConfig(): Result<CodeBattleConfig> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/code-battle/config", null).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing battle config")
            val diffs = d.arr("difficulties").map { item ->
                CodeBattleDifficultyConfig(
                    key = item.str("key"),
                    label = item.str("label"),
                    durationSeconds = item.intVal("duration_seconds").coerceAtLeast(60),
                    xpWin = item.intVal("xp_win"),
                    xpDraw = item.intVal("xp_draw"),
                    xpParticipation = item.intVal("xp_participation"),
                    coinWin = item.intVal("coin_win")
                )
            }
            val s = d.obj("stats")
            val stats = CodeBattleStats(
                wins = s?.intVal("wins") ?: 0,
                losses = s?.intVal("losses") ?: 0,
                draws = s?.intVal("draws") ?: 0
            )
            CodeBattleConfig(
                language = d.str("language").ifBlank { "Python" },
                difficulties = diffs,
                stats = stats
            )
        }
    }

    suspend fun startCodeBattleRemote(difficultyKey: String): Result<CodeBattleMatch> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("difficulty" to difficultyKey)
            EduSyncApiClient.executeAuthed("POST", "/api/code-battle/start", body).mapCatching { root ->
                val d = root.obj("data") ?: error("Missing match data")
                val p = d.obj("problem") ?: error("Missing battle problem")
                val examples = p.arr("examples").map { ex ->
                    CodeBattleExample(
                        input = ex.str("input"),
                        output = ex.str("output"),
                        explanation = ex.str("explanation").ifBlank { null }
                    )
                }
                val constraints = (p["constraints"] as? List<*>)?.map { it.toString() }.orEmpty()
                val samples = p.arr("sample_tests").map { tc ->
                    CodeBattleTestCase(tc.str("input_json"), tc.str("expected_json"))
                }
                val serverNow = d.longVal("server_now_ms")
                val offset = if (serverNow > 0L) serverNow - System.currentTimeMillis() else 0L
                val problem = CodeBattleProblem(
                    problemId = p.str("problem_id"),
                    title = p.str("title"),
                    difficulty = p.str("difficulty"),
                    description = p.str("description"),
                    examples = examples,
                    constraints = constraints,
                    functionName = p.str("function_name"),
                    helperDefinitions = p.str("helper_definitions"),
                    starterCode = p.str("starter_code"),
                    inputMode = p.str("input_mode"),
                    sampleTests = samples,
                    sampleCount = p.intVal("sample_count").coerceAtLeast(samples.size),
                    hiddenCount = p.intVal("hidden_count")
                )
                CodeBattleMatch(
                    matchId = d.str("match_id"),
                    opponentName = d.str("opponent_name").ifBlank { "AlgoNinja" },
                    isBot = d.bool("is_bot"),
                    difficulty = d.str("difficulty"),
                    durationSeconds = d.intVal("duration_seconds").coerceAtLeast(60),
                    xpWin = d.intVal("xp_win"),
                    xpDraw = d.intVal("xp_draw"),
                    startedAtMs = d.longVal("started_at_ms"),
                    expiresAtMs = d.longVal("expires_at_ms"),
                    serverOffsetMs = offset,
                    botSolveTimeSecs = d.intVal("bot_solve_time_secs"),
                    botTestsPassed = d.intVal("bot_tests_passed"),
                    problem = problem
                )
            }
        }

    suspend fun evalCodeBattleRemote(
        matchId: String,
        sourceCode: String,
        isFinal: Boolean
    ): Result<CodeBattleEvalResult> = withContext(Dispatchers.IO) {
        val path = if (isFinal) "/api/code-battle/submit" else "/api/code-battle/run"
        val body = MiniJson.obj(
            "match_id" to matchId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", path, body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing battle evaluation")
            val outcome = runCatching {
                d.str("outcome").takeIf { it.isNotBlank() }?.let { CodeBattleOutcome.valueOf(it.uppercase()) }
            }.getOrNull()
            val tests = d.arr("tests").map { t ->
                CodeBattleTestResult(
                    index = t.intVal("index"),
                    isHidden = t.bool("is_hidden"),
                    passed = t.bool("passed"),
                    input = t.str("input"),
                    expected = t.str("expected"),
                    actual = t.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            CodeBattleEvalResult(
                matchId = d.str("match_id"),
                isFinal = d.bool("is_final"),
                outcome = outcome,
                statusLabel = d.str("status_label"),
                passedCount = d.intVal("passed_count"),
                totalCount = d.intVal("total_count"),
                solveTimeSecs = d.intVal("solve_time_secs").takeIf { it > 0 },
                botTestsPassed = d.intVal("bot_tests_passed"),
                botSolveTimeSecs = d.intVal("bot_solve_time_secs"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                xpAwarded = d.intVal("xp_awarded"),
                tests = tests
            )
        }
    }

    suspend fun forfeitCodeBattleRemote(matchId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("match_id" to matchId)
        EduSyncApiClient.executeAuthed("POST", "/api/code-battle/forfeit", body).map { }
    }

    suspend fun fetchBugTicketsRemote(): Result<List<BugHunterTicket>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/bug-hunter/tickets", null).mapCatching { root ->
            root.arr("data").map { t ->
                val hints = (t["hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                BugHunterTicket(
                    bugId = t.str("bug_id"),
                    title = t.str("title").replace(Regex("\\s*\\((Easy|Medium|Hard|Normal)\\)\\s*$", RegexOption.IGNORE_CASE), "").trim(),
                    difficulty = t.str("difficulty"),
                    description = t.str("description"),
                    buggyCode = t.str("buggy_code"),
                    functionName = t.str("function_name"),
                    sampleInput = t.str("sample_input"),
                    expectedOutput = t.str("expected_output"),
                    bugLine = t.intVal("bug_line"),
                    hints = hints,
                    xpReward = t.intVal("xp_reward"),
                    coinReward = t.intVal("coin_reward"),
                    isSolved = t.bool("is_solved")
                )
            }
        }
    }

    suspend fun verifyBugFixRemote(
        bugId: String,
        sourceCode: String
    ): Result<BugHunterVerifyResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "bug_id" to bugId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", "/api/bug-hunter/verify", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing bug verification result")
            val status = when (d.str("status").uppercase()) {
                "PASSED" -> BugHunterVerifyStatus.PASSED
                "FAILED" -> BugHunterVerifyStatus.FAILED
                else -> BugHunterVerifyStatus.ERROR
            }
            val tests = d.arr("tests").map { tc ->
                BugHunterTestResult(
                    index = tc.intVal("index"),
                    label = tc.str("label"),
                    isHidden = tc.bool("is_hidden"),
                    passed = tc.bool("passed"),
                    input = tc.str("input"),
                    expected = tc.str("expected"),
                    actual = tc.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            BugHunterVerifyResult(
                status = status,
                passedCount = d.intVal("passed_count"),
                totalCount = d.intVal("total_count"),
                xpAwarded = d.intVal("xp_awarded"),
                alreadySolved = d.bool("already_solved"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                tests = tests
            )
        }
    }

    suspend fun fetchBossesRemote(): Result<List<BossBattleRaid>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/boss-battle/bosses", null).mapCatching { root ->
            root.arr("data").map { b ->
                val hints = (b["hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                BossBattleRaid(
                    bossId = b.str("boss_id"),
                    tag = b.str("tag").ifBlank { "RAID BOSS" },
                    title = b.str("title"),
                    challengeTitle = b.str("challenge_title"),
                    difficulty = b.str("difficulty"),
                    description = b.str("description"),
                    edgeCaseNotes = b.str("edge_case_notes"),
                    sampleInput = b.str("sample_input"),
                    sampleExpected = b.str("sample_expected"),
                    starterCode = b.str("starter_code"),
                    functionName = b.str("function_name"),
                    hints = hints,
                    maxHp = b.intVal("max_hp").coerceAtLeast(1),
                    currentHp = b.intVal("current_hp").coerceAtLeast(0),
                    damagePerTest = b.intVal("damage_per_test").coerceAtLeast(1),
                    totalTests = b.intVal("total_tests").coerceAtLeast(1),
                    passedCount = b.intVal("passed_count").coerceAtLeast(0),
                    bestPassedCount = b.intVal("best_passed_count").coerceAtLeast(0),
                    xpReward = b.intVal("xp_reward"),
                    coinReward = b.intVal("coin_reward"),
                    isDefeated = b.bool("is_defeated"),
                    unlocked = b.bool("unlocked"),
                    lastDraft = b.str("last_draft").ifBlank { null },
                    bestCode = b.str("best_code").ifBlank { null }
                )
            }
        }
    }

    suspend fun saveBossDraftRemote(bossId: String, sourceCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("boss_id" to bossId, "source_code" to sourceCode)
            EduSyncApiClient.executeAuthed("PUT", "/api/boss-battle/draft", body).map { }
        }

    suspend fun executeBossActionRemote(
        bossId: String,
        sourceCode: String,
        sampleOnly: Boolean
    ): Result<BossBattleResult> = withContext(Dispatchers.IO) {
        val path = if (sampleOnly) "/api/boss-battle/run-sample" else "/api/boss-battle/attack"
        val body = MiniJson.obj("boss_id" to bossId, "source_code" to sourceCode)
        EduSyncApiClient.executeAuthed("POST", path, body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing boss battle response")
            val status = when (d.str("status").uppercase()) {
                "VICTORY" -> BossBattleStatus.VICTORY
                "PARTIAL_DAMAGE" -> BossBattleStatus.PARTIAL_DAMAGE
                "FAILED" -> BossBattleStatus.FAILED
                "SAMPLE_PASSED" -> BossBattleStatus.SAMPLE_PASSED
                "SAMPLE_FAILED" -> BossBattleStatus.SAMPLE_FAILED
                else -> BossBattleStatus.ERROR
            }
            val strikes = d.arr("tests").map { t ->
                BossStrikeResult(
                    index = t.intVal("index"),
                    label = t.str("label"),
                    isHidden = t.bool("is_hidden"),
                    passed = t.bool("passed"),
                    damageDealt = t.intVal("damage_dealt"),
                    input = t.str("input"),
                    expected = t.str("expected"),
                    actual = t.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            BossBattleResult(
                status = status,
                previousHp = d.intVal("previous_hp"),
                newHp = d.intVal("new_hp"),
                maxHp = d.intVal("max_hp").coerceAtLeast(1),
                damageDealt = d.intVal("damage_dealt"),
                passedCount = d.intVal("passed_count"),
                totalCount = d.intVal("total_count"),
                isDefeated = d.bool("is_defeated"),
                alreadyDefeated = d.bool("already_defeated"),
                xpAwarded = d.intVal("xp_awarded"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                nextBossId = d.str("next_boss_id").ifBlank { null },
                tests = strikes
            )
        }
    }

    suspend fun fetchArenaProblemsRemote(): Result<List<ArenaProblem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/arena/problems", null).mapCatching { root ->
            root.arr("data").map { p ->
                val examples = p.arr("examples").map { ex ->
                    ArenaExample(
                        input = ex.str("input"),
                        output = ex.str("output"),
                        explanation = ex.str("explanation").ifBlank { null }
                    )
                }
                val constraints = (p["constraints"] as? List<*>)?.map { it.toString() }.orEmpty()
                val langs = (p["supported_languages"] as? List<*>)?.map { it.toString() }.orEmpty()
                val hints = (p["hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                val starterObj = p.obj("starter_code_by_lang")
                val starterMap = starterObj?.mapValues { it.value?.toString().orEmpty() }.orEmpty()
                ArenaProblem(
                    problemId = p.str("problem_id"),
                    title = p.str("title").replace(Regex("\\s*\\((Easy|Medium|Hard|Normal)\\)\\s*$", RegexOption.IGNORE_CASE), "").trim(),
                    difficulty = p.str("difficulty"),
                    xpReward = p.intVal("xp_reward"),
                    coinReward = p.intVal("coin_reward"),
                    description = p.str("description"),
                    constraints = constraints,
                    examples = examples,
                    supportedLanguages = langs.ifEmpty { listOf("python") },
                    starterCodeByLang = starterMap,
                    functionName = p.str("function_name"),
                    hints = hints,
                    sampleCount = p.intVal("sample_count"),
                    hiddenCount = p.intVal("hidden_count"),
                    isSolved = p.bool("is_solved")
                )
            }
        }
    }

    suspend fun judgeArenaRemote(
        problemId: String,
        language: String,
        sourceCode: String,
        sampleOnly: Boolean
    ): Result<ArenaJudgeResult> = withContext(Dispatchers.IO) {
        val path = if (sampleOnly) "/api/arena/run-sample" else "/api/arena/submit"
        val body = MiniJson.obj(
            "problem_id" to problemId,
            "language" to language,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", path, body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing arena response")
            val status = when (d.str("status").uppercase()) {
                "PASSED" -> ArenaRunStatus.PASSED
                "SAMPLE_PASSED" -> ArenaRunStatus.SAMPLE_PASSED
                "FAILED" -> ArenaRunStatus.FAILED
                else -> ArenaRunStatus.ERROR
            }
            val tests = d.arr("tests").map { t ->
                ArenaTestResult(
                    index = t.intVal("index"),
                    label = t.str("label"),
                    isHidden = t.bool("is_hidden"),
                    passed = t.bool("passed"),
                    input = t.str("input"),
                    expected = t.str("expected"),
                    actual = t.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            ArenaJudgeResult(
                status = status,
                passedCount = d.intVal("passed_count"),
                totalCount = d.intVal("total_count"),
                xpAwarded = d.intVal("xp_awarded"),
                alreadySolved = d.bool("already_solved"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                nextProblemId = d.str("next_problem_id").ifBlank { null },
                tests = tests
            )
        }
    }

    suspend fun fetchCoursesRemote(): Result<List<LanguageCourse>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/stage2/courses", null).mapCatching { root ->
            root.arr("data").map { c ->
                val modules = c.arr("modules").map { m ->
                    val topics = (m["topics"] as? List<*>)?.map { it.toString() }.orEmpty()
                    CourseModuleTopic(
                        id = m.str("id"),
                        title = m.str("title"),
                        topics = topics,
                        credits = m.intVal("xp_reward"),
                        completed = m.bool("completed"),
                        summary = m.str("summary"),
                        codeSnippet = m.str("code_snippet"),
                        coinReward = m.intVal("coin_reward").coerceAtLeast(0)
                    )
                }
                LanguageCourse(
                    id = c.str("id"),
                    title = c.str("title"),
                    description = c.str("description"),
                    difficulty = c.str("difficulty"),
                    duration = c.str("duration"),
                    totalCredits = c.intVal("total_xp"),
                    modules = modules
                )
            }
        }
    }

    suspend fun completeCourseModuleRemote(
        courseId: String,
        moduleId: String
    ): Result<CourseModuleCompleteResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("course_id" to courseId, "module_id" to moduleId)
        EduSyncApiClient.executeAuthed("POST", "/api/stage2/courses/complete", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing course completion response")
            CourseModuleCompleteResult(
                courseId = d.str("course_id"),
                moduleId = d.str("module_id"),
                completed = d.bool("completed"),
                alreadyCompleted = d.bool("already_completed"),
                xpAwarded = d.intVal("xp_awarded"),
                coinsAwarded = d.intVal("coins_awarded")
            )
        }
    }

    suspend fun fetchCoachDrillsRemote(): Result<List<CoachDrill>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/code-coach/drills", null).mapCatching { root ->
            root.arr("data").map { d ->
                val examples = d.arr("examples").map { ex ->
                    CoachExample(
                        input = ex.str("input"),
                        output = ex.str("output"),
                        explanation = ex.str("explanation").ifBlank { null }
                    )
                }
                val constraints = (d["constraints"] as? List<*>)?.map { it.toString() }.orEmpty()
                val hints = (d["fallback_hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                CoachDrill(
                    drillId = d.str("drill_id"),
                    title = d.str("title").replace(Regex("\\s*\\((Easy|Medium|Hard|Normal)\\)\\s*$", RegexOption.IGNORE_CASE), "").trim(),
                    topic = d.str("topic"),
                    difficulty = d.str("difficulty"),
                    description = d.str("description"),
                    constraints = constraints,
                    examples = examples,
                    filename = d.str("filename").ifBlank { "solution.py" },
                    functionName = d.str("function_name"),
                    starterCode = d.str("starter_code"),
                    fallbackHints = hints,
                    xpReward = d.intVal("xp_reward"),
                    coinReward = d.intVal("coin_reward"),
                    sampleCount = d.intVal("sample_count"),
                    hiddenCount = d.intVal("hidden_count"),
                    isCompleted = d.bool("is_completed"),
                    unlockedHints = d.intVal("unlocked_hints").coerceIn(0, 3)
                )
            }
        }
    }

    suspend fun requestCoachHintRemote(
        drillId: String,
        code: String,
        hintStep: Int
    ): Result<CoachHintResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "drill_id" to drillId,
            "code" to code,
            "hint_step" to hintStep
        )
        EduSyncApiClient.executeAuthed("POST", "/api/code-coach/hint", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing coach hint response")
            CoachHintResult(
                drillId = d.str("drill_id"),
                hintStep = d.intVal("hint_step").coerceIn(1, 3),
                title = d.str("title"),
                hintText = d.str("hint_text"),
                unlockedHints = d.intVal("unlocked_hints").coerceIn(1, 3)
            )
        }
    }

    suspend fun runCoachDrillRemote(
        drillId: String,
        sourceCode: String
    ): Result<CoachRunResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "drill_id" to drillId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", "/api/code-coach/run", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing coach run response")
            val status = when (d.str("status").uppercase()) {
                "PASSED" -> CoachRunStatus.PASSED
                "FAILED" -> CoachRunStatus.FAILED
                else -> CoachRunStatus.ERROR
            }
            val tests = d.arr("tests").map { t ->
                CoachTestResult(
                    index = t.intVal("index"),
                    label = t.str("label"),
                    isHidden = t.bool("is_hidden"),
                    passed = t.bool("passed"),
                    input = t.str("input"),
                    expected = t.str("expected"),
                    actual = t.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            CoachRunResult(
                status = status,
                passedCount = d.intVal("passed_count"),
                totalCount = d.intVal("total_count"),
                xpAwarded = d.intVal("xp_awarded"),
                alreadyCompleted = d.bool("already_completed"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                coachNudge = d.str("coach_nudge"),
                complexity = d.str("complexity").ifBlank { null },
                improvementTip = d.str("improvement_tip").ifBlank { null },
                followUpQuestion = d.str("follow_up_question").ifBlank { null },
                nextDrillId = d.str("next_drill_id").ifBlank { null },
                tests = tests
            )
        }
    }

    suspend fun fetchDevPathsRemote(): Result<List<DevPathTrack>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/dev-paths", null).mapCatching { root ->
            root.arr("data").map { t ->
                val milestones = t.arr("milestones").map { m ->
                    DevPathMilestone(
                        trackId = m.str("track_id"),
                        milestoneId = m.str("milestone_id"),
                        order = m.intVal("order").coerceAtLeast(1),
                        isBoss = m.bool("is_boss"),
                        title = m.str("title"),
                        description = m.str("description"),
                        rules = m.str("rules"),
                        sampleInput = m.str("sample_input"),
                        expectedOutput = m.str("expected_output"),
                        filename = m.str("filename"),
                        language = m.str("language"),
                        executionMode = m.str("execution_mode"),
                        starterCode = m.str("starter_code"),
                        hint = m.str("hint"),
                        xpReward = m.intVal("xp_reward"),
                        coinReward = m.intVal("coin_reward"),
                        isCompleted = m.bool("is_completed")
                    )
                }
                DevPathTrack(
                    key = t.str("key"),
                    title = t.str("title"),
                    description = t.str("description"),
                    milestones = milestones
                )
            }
        }
    }

    suspend fun runDevPathMilestoneRemote(
        trackId: String,
        milestoneId: String,
        sourceCode: String
    ): Result<DevPathRunResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "track_id" to trackId,
            "milestone_id" to milestoneId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", "/api/dev-paths/run", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing dev path run response")
            val status = when (d.str("status").uppercase()) {
                "PASSED" -> DevPathRunStatus.PASSED
                "FAILED" -> DevPathRunStatus.FAILED
                else -> DevPathRunStatus.ERROR
            }
            val tests = d.arr("tests").map { tc ->
                DevPathTestResult(
                    index = tc.intVal("index"),
                    label = tc.str("label"),
                    isHidden = tc.bool("is_hidden"),
                    passed = tc.bool("passed"),
                    input = tc.str("input"),
                    expected = tc.str("expected"),
                    actual = tc.str("actual")
                )
            }
            val rawLine = d.intVal("line_number")
            DevPathRunResult(
                status = status,
                actualOutput = d.str("actual_output"),
                expectedOutput = d.str("expected_output"),
                xpAwarded = d.intVal("xp_awarded"),
                alreadyCompleted = d.bool("already_completed"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                nextMilestoneId = d.str("next_milestone_id").ifBlank { null },
                tests = tests
            )
        }
    }

    suspend fun fetchPuzzleDoorsRemote(): Result<List<PuzzleDoor>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/code-puzzle/doors", null).mapCatching { root ->
            root.arr("data").map { d ->
                val clues = (d["clues"] as? List<*>)?.map { it.toString() }.orEmpty()
                val hints = (d["hints"] as? List<*>)?.map { it.toString() }.orEmpty()
                PuzzleDoor(
                    doorId = d.str("door_id"),
                    order = d.intVal("order").coerceAtLeast(1),
                    title = d.str("title"),
                    teaser = d.str("teaser"),
                    story = d.str("story"),
                    clues = clues,
                    sampleBlock = d.str("sample_block"),
                    filename = d.str("filename").ifBlank { "vault_door.py" },
                    functionName = d.str("function_name"),
                    starterCode = d.str("starter_code"),
                    hints = hints,
                    expectedKey = d.str("expected_key"),
                    xpReward = d.intVal("xp_reward"),
                    coinReward = d.intVal("coin_reward"),
                    isUnlocked = d.bool("is_unlocked")
                )
            }
        }
    }

    suspend fun runPuzzleDoorRemote(
        doorId: String,
        sourceCode: String,
        attemptUnlock: Boolean
    ): Result<PuzzleRunResult> = withContext(Dispatchers.IO) {
        val path = if (attemptUnlock) "/api/code-puzzle/unlock" else "/api/code-puzzle/test"
        val body = MiniJson.obj(
            "door_id" to doorId,
            "source_code" to sourceCode
        )
        EduSyncApiClient.executeAuthed("POST", path, body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing puzzle run response")
            val status = when (d.str("status").uppercase()) {
                "UNLOCKED" -> PuzzleRunStatus.UNLOCKED
                "WRONG_KEY" -> PuzzleRunStatus.WRONG_KEY
                "TEST_OK" -> PuzzleRunStatus.TEST_OK
                else -> PuzzleRunStatus.ERROR
            }
            val tests = d.arr("tests").map { t ->
                PuzzleTestResult(
                    index = t.intVal("index"),
                    label = t.str("label"),
                    isHidden = t.bool("is_hidden"),
                    passed = t.bool("passed"),
                    actual = t.str("actual"),
                    expected = t.str("expected")
                )
            }
            val rawLine = d.intVal("line_number")
            PuzzleRunResult(
                status = status,
                stdout = d.str("stdout"),
                keyAccepted = d.str("key_accepted").ifBlank { null },
                xpAwarded = d.intVal("xp_awarded"),
                alreadyUnlocked = d.bool("already_unlocked"),
                errorType = d.str("error_type").ifBlank { null },
                lineNumber = rawLine.takeIf { it > 0 },
                feedback = d.str("feedback"),
                nextDoorId = d.str("next_door_id").ifBlank { null },
                tests = tests
            )
        }
    }

    suspend fun fetchNextPredictorSnippetRemote(
        difficulty: String,
        excludeId: String?
    ): Result<PredictorNextResult> = withContext(Dispatchers.IO) {
        val params = buildList {
            if (difficulty.isNotBlank() && !difficulty.equals("All", ignoreCase = true)) {
                add("difficulty=${java.net.URLEncoder.encode(difficulty, "UTF-8")}")
            }
            if (!excludeId.isNullOrBlank()) {
                add("exclude_id=${java.net.URLEncoder.encode(excludeId, "UTF-8")}")
            }
        }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        EduSyncApiClient.executeAuthed("GET", "/api/output-predictor/next$query", null).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing predictor response")
            val sn = d.obj("snippet")?.let { s ->
                val opts = (s["options"] as? List<*>)?.map { it.toString() }.orEmpty()
                PredictorSnippet(
                    snippetId = s.str("snippet_id"),
                    language = s.str("language").ifBlank { "Python" },
                    filename = s.str("filename").ifBlank { "trace_snippet.py" },
                    difficulty = s.str("difficulty").ifBlank { "Easy" },
                    code = s.str("code"),
                    options = opts,
                    xpReward = s.intVal("xp_reward"),
                    coinReward = s.intVal("coin_reward"),
                    isSolved = s.bool("is_solved")
                )
            }
            PredictorNextResult(
                snippet = sn,
                currentStreak = d.intVal("current_streak").coerceAtLeast(0),
                bestStreak = d.intVal("best_streak").coerceAtLeast(0),
                solvedCount = d.intVal("solved_count").coerceAtLeast(0),
                totalCount = d.intVal("total_count").coerceAtLeast(0)
            )
        }
    }

    suspend fun submitPredictorAnswerRemote(
        snippetId: String,
        selectedIndex: Int
    ): Result<PredictorSubmitResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "snippet_id" to snippetId,
            "selected_index" to selectedIndex
        )
        EduSyncApiClient.executeAuthed("POST", "/api/output-predictor/submit", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing predictor submit response")
            PredictorSubmitResult(
                isCorrect = d.bool("is_correct"),
                correctIndex = d.intVal("correct_index"),
                correctOption = d.str("correct_option"),
                explanation = d.str("explanation"),
                streak = d.intVal("streak").coerceAtLeast(0),
                bestStreak = d.intVal("best_streak").coerceAtLeast(0),
                previousStreak = d.intVal("previous_streak").coerceAtLeast(0),
                xpAwarded = d.intVal("xp_awarded").coerceAtLeast(0),
                alreadySolved = d.bool("already_solved"),
                solvedCount = d.intVal("solved_count").coerceAtLeast(0),
                totalCount = d.intVal("total_count").coerceAtLeast(0)
            )
        }
    }

    suspend fun skipPredictorSnippetRemote(snippetId: String): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("snippet_id" to snippetId)
        EduSyncApiClient.executeAuthed("POST", "/api/output-predictor/skip", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing predictor skip response")
            d.intVal("streak").coerceAtLeast(0) to d.intVal("best_streak").coerceAtLeast(0)
        }
    }

    suspend fun runPlaygroundRemote(
        language: String,
        sourceCode: String,
        stdin: String
    ): Result<PlaygroundRunResult> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "language" to language.trim().lowercase(),
            "source_code" to sourceCode,
            "stdin" to stdin
        )
        EduSyncApiClient.executeAuthed("POST", "/api/playground/run", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing playground response")
            val st = when (d.str("status").uppercase()) {
                "SUCCESS" -> PlaygroundOutputStatus.SUCCESS
                "UNAVAILABLE" -> PlaygroundOutputStatus.UNAVAILABLE
                else -> PlaygroundOutputStatus.ERROR
            }
            PlaygroundRunResult(
                status = st,
                language = d.str("language").ifBlank { language },
                stdout = d.str("stdout"),
                stderr = d.str("stderr"),
                exitCode = d.intVal("exit_code"),
                executionTimeMs = d.intVal("execution_time_ms").toLong().coerceAtLeast(0L),
                runsCount = d.intVal("runs_count").coerceAtLeast(0),
                errorType = d.str("error_type").ifBlank { null },
                message = d.str("message").ifBlank { null }
            )
        }
    }

    /**
     * Direct zero-key multi-runner execution:
     *   1. Primary: Wandbox (https://wandbox.org/api/compile.json)
     *   2. Fallback: Codapi (https://api.codapi.org/v1/exec)
     */
    suspend fun executeCodeDirectWandbox(
        language: String,
        sourceCode: String,
        stdin: String = ""
    ): Result<RemoteStage2CodeRunResult> = withContext(Dispatchers.IO) {
        val wandboxRes = executeViaWandbox(language, sourceCode, stdin)
        if (wandboxRes.isSuccess) return@withContext wandboxRes
        executeViaCodapi(language, sourceCode)
    }

    private fun executeViaWandbox(
        language: String,
        sourceCode: String,
        stdin: String
    ): Result<RemoteStage2CodeRunResult> = runCatching {
        val compiler = when (language.trim().lowercase()) {
            "python", "py", "python3" -> "cpython-3.13.18"
            "javascript", "js", "node" -> "nodejs-18.20.4"
            "java" -> "openjdk-jdk-21+35"
            "c" -> "gcc-13.2.0-c"
            "c++", "cpp" -> "gcc-13.2.0"
            else -> error("Unsupported language: $language")
        }
        val payload = MiniJson.obj(
            "compiler" to compiler,
            "code" to sourceCode,
            "stdin" to stdin
        )
        val conn = (java.net.URL("https://wandbox.org/api/compile.json").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "EduSync-Android/1.0")
        }
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) error("Wandbox HTTP $code")
        val root = MiniJson.parseObject(raw) ?: error("Invalid Wandbox JSON")
        val stdout = root.str("program_output")
        val compErr = root.str("compiler_error")
        val progErr = root.str("program_error")
        val stderr = if (compErr.isNotBlank()) compErr else progErr
        val exitCode = root.str("status").trim().toIntOrNull() ?: if (stderr.isBlank()) 0 else 1
        RemoteStage2CodeRunResult(
            stdout = stdout,
            stderr = stderr,
            exitCode = exitCode,
            passedAll = exitCode == 0 && stderr.isBlank(),
            xpAwarded = 0
        )
    }

    private fun executeViaCodapi(
        language: String,
        sourceCode: String
    ): Result<RemoteStage2CodeRunResult> = runCatching {
        val sandbox = when (language.trim().lowercase()) {
            "python", "py", "python3" -> "python"
            "javascript", "js", "node" -> "javascript"
            "java" -> "java"
            "c" -> "c"
            "c++", "cpp" -> "cpp"
            else -> error("Unsupported language: $language")
        }
        val payload = MiniJson.obj(
            "sandbox" to sandbox,
            "version" to "",
            "command" to "run",
            "files" to mapOf("" to sourceCode)
        )
        val conn = (java.net.URL("https://api.codapi.org/v1/exec").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "EduSync-Android/1.0")
        }
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) error("Codapi HTTP $code")
        val root = MiniJson.parseObject(raw) ?: error("Invalid Codapi JSON")
        val ok = root.bool("ok")
        val stdout = root.str("stdout")
        val stderr = root.str("stderr")
        val exitCode = if (ok && stderr.isBlank()) 0 else 1
        RemoteStage2CodeRunResult(
            stdout = stdout,
            stderr = stderr,
            exitCode = exitCode,
            passedAll = exitCode == 0,
            xpAwarded = 0
        )
    }
}
