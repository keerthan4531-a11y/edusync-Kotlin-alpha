package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteUploadTicket(
    val fileId: String,
    val safeFilename: String,
    val uploadUrl: String,
    val method: String,
    val expiresInSecs: Long,
    val storageConfigured: Boolean
)

data class RemoteCampusEvent(
    val id: String,
    val title: String,
    val description: String,
    val kind: String,
    val location: String,
    val startsAt: String,
    val registeredCount: Int,
    val rewardXp: Int,
    val rewardCoins: Int
)

data class RemotePollItem(
    val id: String,
    val question: String,
    val options: List<String>,
    val counts: List<Long>
)

data class RemoteLeaderboardSnapshot(
    val id: String,
    val period: String,
    val periodKey: String,
    val topNames: List<String>
)

/**
 * Modular REST client for Files (`/api/files`), Events/Hackathons (`/api/events`),
 * Leaderboard Snapshots (`/api/leaderboard/snapshots`), Polls (`/api/polls`),
 * and Course Surveys (`/api/feedback/surveys`).
 */
object CampusExtrasRemoteApi {

    suspend fun requestUploadUrl(
        filename: String,
        contentType: String,
        sizeBytes: Long,
        purpose: String = "general"
    ): Result<RemoteUploadTicket> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "filename" to filename,
            "content_type" to contentType,
            "size_bytes" to sizeBytes,
            "purpose" to purpose
        )
        EduSyncApiClient.executeAuthed("POST", "/api/files/upload-url", body).mapCatching { root ->
            val data = root.obj("data") ?: error("Missing upload ticket")
            val file = data.obj("file")
            RemoteUploadTicket(
                fileId = file?.str("_id")?.ifBlank { file.str("id") }.orEmpty(),
                safeFilename = file?.str("safe_filename").orEmpty(),
                uploadUrl = data.str("upload_url"),
                method = data.str("method").ifBlank { "PUT" },
                expiresInSecs = data.intVal("expires_in_secs").toLong(),
                storageConfigured = data.bool("storage_configured")
            )
        }
    }

    suspend fun fetchDownloadUrl(fileId: String): Result<String> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/files/${fileId.trim()}/download-url", null)
            .mapCatching { root ->
                root.obj("data")?.str("upload_url") ?: error("Missing download url")
            }
    }

    suspend fun fetchEvents(kind: String? = null): Result<List<RemoteCampusEvent>> =
        withContext(Dispatchers.IO) {
            val path = if (kind.isNullOrBlank()) "/api/events" else "/api/events?kind=${kind.trim()}"
            EduSyncApiClient.executeAuthed("GET", path, null).mapCatching { root ->
                root.arr("data").map { e ->
                    RemoteCampusEvent(
                        id = e.str("_id").ifBlank { e.str("id") },
                        title = e.str("title"),
                        description = e.str("description"),
                        kind = e.str("kind"),
                        location = e.str("location"),
                        startsAt = e.str("starts_at"),
                        registeredCount = e.intVal("registered_count"),
                        rewardXp = e.intVal("reward_xp"),
                        rewardCoins = e.intVal("reward_coins")
                    )
                }
            }
        }

    suspend fun registerEvent(eventId: String, teamName: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("team_name" to (teamName?.trim().orEmpty()))
            EduSyncApiClient.executeAuthed("POST", "/api/events/${eventId.trim()}/register", body)
                .mapCatching { root ->
                    root.obj("data")?.str("status").orEmpty().ifBlank { "REGISTERED" }
                }
        }

    suspend fun fetchLeaderboardSnapshots(
        period: String? = null
    ): Result<List<RemoteLeaderboardSnapshot>> = withContext(Dispatchers.IO) {
        val path = if (period.isNullOrBlank()) {
            "/api/leaderboard/snapshots"
        } else {
            "/api/leaderboard/snapshots?period=${period.trim()}"
        }
        EduSyncApiClient.executeAuthed("GET", path, null).mapCatching { root ->
            root.arr("data").map { s ->
                RemoteLeaderboardSnapshot(
                    id = s.str("_id").ifBlank { s.str("id") },
                    period = s.str("period"),
                    periodKey = s.str("period_key"),
                    topNames = s.arr("entries").map { it.str("name") }
                )
            }
        }
    }

    suspend fun fetchPolls(): Result<List<RemotePollItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/polls", null).mapCatching { root ->
            root.arr("data").map { p ->
                @Suppress("UNCHECKED_CAST")
                val opts = (p["options"] as? List<*>)?.map { it.toString() }.orEmpty()
                val counts = (p["counts"] as? List<*>)?.map {
                    (it as? Number)?.toLong() ?: it.toString().toLongOrNull() ?: 0L
                }.orEmpty()
                RemotePollItem(
                    id = p.str("_id").ifBlank { p.str("id") },
                    question = p.str("question"),
                    options = opts,
                    counts = counts
                )
            }
        }
    }

    suspend fun votePoll(pollId: String, optionIndex: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("option_index" to optionIndex)
            EduSyncApiClient.executeAuthed("POST", "/api/polls/${pollId.trim()}/vote", body)
                .map { }
        }

    suspend fun submitCourseSurvey(
        classroomId: String,
        rating: Int,
        comment: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "classroom_id" to classroomId.trim(),
            "rating" to rating.coerceIn(1, 5),
            "comment" to comment.trim()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/feedback/surveys", body).map { }
    }
}
