package com.edusync.core.data

import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Typed error classification & safe retry helper for Stage 3 real-time sync.
 */
object Stage3SyncHelper {

    enum class SyncState { IDLE, SYNCING, SYNCED, ERROR }

    sealed class Stage3Error(val userMessage: String, val retryable: Boolean) {
        data object Unauthorized : Stage3Error("Session expired. Please sign in again.", false)
        data object Forbidden : Stage3Error("You don't have access to this project.", false)
        data object NotFound : Stage3Error("This project or file no longer exists.", false)
        data object Conflict : Stage3Error("Another change conflicted. Refreshing latest version.", false)
        data object RateLimited : Stage3Error("Too many requests. Please wait a moment.", true)
        data class Validation(val detail: String) : Stage3Error(detail, false)
        data class Network(val detail: String) : Stage3Error(detail, true)
        data class Server(val detail: String) : Stage3Error(detail, true)
    }

    fun classify(err: Throwable?): Stage3Error {
        val raw = err?.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            "401" in raw || "unauthorized" in lower -> Stage3Error.Unauthorized
            "403" in raw || "forbidden" in lower -> Stage3Error.Forbidden
            "404" in raw || "not found" in lower -> Stage3Error.NotFound
            "409" in raw || "conflict" in lower -> Stage3Error.Conflict
            "429" in raw || "too many" in lower -> Stage3Error.RateLimited
            "400" in raw || "invalid" in lower || "exceeds" in lower || "traversal" in lower ->
                Stage3Error.Validation(raw.ifBlank { "Invalid request data." })
            "timeout" in lower || "unable to resolve" in lower || "failed to connect" in lower || "network" in lower ->
                Stage3Error.Network("Connection lost. Changes stay cached until online.")
            "500" in raw || "502" in raw || "503" in raw || "504" in raw ->
                Stage3Error.Server("Server is temporarily busy. Please retry.")
            else -> Stage3Error.Server(raw.ifBlank { "Sync failed. Please try again." })
        }
    }

    /**
     * Retries transient errors (network / 429 / 5xx) with jittered backoff.
     * Never retries client/auth errors (400 / 401 / 403 / 404 / 409).
     */
    suspend fun <T> withRetry(
        maxAttempts: Int = 2,
        initialDelayMs: Long = 500L,
        block: suspend () -> Result<T>
    ): Result<T> {
        var attempt = 0
        var delayMs = initialDelayMs
        var lastResult: Result<T>
        while (true) {
            lastResult = block()
            if (lastResult.isSuccess) return lastResult
            attempt++
            val classified = classify(lastResult.exceptionOrNull())
            if (attempt >= maxAttempts || !classified.retryable) {
                return lastResult
            }
            delay(delayMs + Random.nextLong(0L, 250L))
            delayMs = (delayMs * 2).coerceAtMost(4000L)
        }
    }
}
