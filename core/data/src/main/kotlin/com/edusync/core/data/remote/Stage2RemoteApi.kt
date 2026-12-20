package com.edusync.core.data.remote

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
        EduSyncApiClient.executeAuthed("POST", "/api/compiler/execute", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing compiler response")
            RemoteStage2CodeRunResult(
                stdout = d.str("stdout"),
                stderr = d.str("stderr"),
                exitCode = d.intVal("exit_code"),
                passedAll = d.bool("passed_all"),
                xpAwarded = d.intVal("xp_awarded")
            )
        }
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
}
