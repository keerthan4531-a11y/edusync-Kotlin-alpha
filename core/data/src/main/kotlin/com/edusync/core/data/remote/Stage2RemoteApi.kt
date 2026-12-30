package com.edusync.core.data.remote

import com.edusync.core.model.ArenaExample
import com.edusync.core.model.ArenaJudgeResult
import com.edusync.core.model.ArenaProblem
import com.edusync.core.model.ArenaRunStatus
import com.edusync.core.model.ArenaTestResult
import com.edusync.core.model.BossBattleRaid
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
