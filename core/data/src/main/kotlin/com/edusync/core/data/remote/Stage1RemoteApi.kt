package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteStage1Challenge(
    val id: String,
    val kind: String,
    val difficulty: String,
    val title: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int?,
    val xpReward: Int,
    val coinReward: Int
)

data class RemoteStage1Submission(
    val id: String,
    val challengeId: String,
    val kind: String,
    val score: Int,
    val xpAwarded: Int
)

data class RemoteVocabSrs(
    val id: String,
    val word: String,
    val masteryLevel: Int
)

/**
 * Modular REST client for Stage 1 Communication endpoints (`/api/stage1/...`).
 */
object Stage1RemoteApi {

    suspend fun fetchChallenges(kind: String? = null): Result<List<RemoteStage1Challenge>> =
        withContext(Dispatchers.IO) {
            val path = if (kind.isNullOrBlank()) {
                "/api/stage1/challenges"
            } else {
                "/api/stage1/challenges?kind=${kind.trim()}"
            }
            EduSyncApiClient.executeAuthed("GET", path, null).mapCatching { root ->
                root.arr("data").map { c ->
                    val opts = (c["options"] as? List<*>)?.map { it.toString() }.orEmpty()
                    RemoteStage1Challenge(
                        id = c.str("_id").ifBlank { c.str("id") },
                        kind = c.str("kind"),
                        difficulty = c.str("difficulty"),
                        title = c.str("title"),
                        prompt = c.str("prompt"),
                        options = opts,
                        correctIndex = if (c["correct_index"] == null) null else c.intVal("correct_index"),
                        xpReward = c.intVal("xp_reward"),
                        coinReward = c.intVal("coin_reward")
                    )
                }
            }
        }

    suspend fun submitChallenge(
        challengeId: String,
        kind: String,
        answer: String,
        selectedIndex: Int? = null
    ): Result<RemoteStage1Submission> = withContext(Dispatchers.IO) {
        val body = if (selectedIndex != null) {
            MiniJson.obj(
                "challenge_id" to challengeId,
                "kind" to kind,
                "answer" to answer,
                "selected_index" to selectedIndex
            )
        } else {
            MiniJson.obj(
                "challenge_id" to challengeId,
                "kind" to kind,
                "answer" to answer
            )
        }
        EduSyncApiClient.executeAuthed("POST", "/api/stage1/submit", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing submission response")
            RemoteStage1Submission(
                id = d.str("_id").ifBlank { d.str("id") },
                challengeId = d.str("challenge_id"),
                kind = d.str("kind"),
                score = d.intVal("score"),
                xpAwarded = d.intVal("xp_awarded")
            )
        }
    }

    suspend fun fetchVocab(): Result<List<RemoteVocabSrs>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/stage1/vocab", null).mapCatching { root ->
            root.arr("data").map { v ->
                RemoteVocabSrs(
                    id = v.str("_id").ifBlank { v.str("id") },
                    word = v.str("word"),
                    masteryLevel = v.intVal("mastery_level")
                )
            }
        }
    }

    suspend fun updateVocab(word: String, known: Boolean): Result<RemoteVocabSrs> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("word" to word.trim(), "known" to known)
            EduSyncApiClient.executeAuthed("POST", "/api/stage1/vocab", body).mapCatching { root ->
                val v = root.obj("data") ?: error("Missing vocab response")
                RemoteVocabSrs(
                    id = v.str("_id").ifBlank { v.str("id") },
                    word = v.str("word"),
                    masteryLevel = v.intVal("mastery_level")
                )
            }
        }
}
