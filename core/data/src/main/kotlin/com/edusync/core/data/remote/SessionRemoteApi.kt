package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteDeviceSession(
    val id: String,
    val deviceLabel: String,
    val userAgent: String,
    val createdAt: String,
    val lastSeenAt: String,
    val revoked: Boolean
)

/**
 * Modular REST client for persistent multi-device sessions (`/api/auth/sessions`).
 */
object SessionRemoteApi {

    suspend fun fetchActiveSessions(): Result<List<RemoteDeviceSession>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/auth/sessions", null).mapCatching { root ->
                root.arr("data").map { s ->
                    RemoteDeviceSession(
                        id = s.str("id").ifBlank { s.str("_id") },
                        deviceLabel = s.str("device_label").ifBlank { "Device" },
                        userAgent = s.str("user_agent"),
                        createdAt = s.str("created_at").take(16).replace("T", " "),
                        lastSeenAt = s.str("last_seen_at").take(16).replace("T", " "),
                        revoked = s.bool("revoked")
                    )
                }
            }
        }

    suspend fun revokeSession(sessionId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed(
            "DELETE",
            "/api/auth/sessions/${sessionId.trim()}",
            null
        ).mapCatching { root ->
            root.obj("data")?.bool("revoked") ?: false
        }
    }

    suspend fun revokeAllSessions(): Result<Int> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("POST", "/api/auth/sessions/revoke-all", null)
            .mapCatching { root ->
                root.obj("data")?.intVal("revoked_count") ?: 0
            }
    }
}
