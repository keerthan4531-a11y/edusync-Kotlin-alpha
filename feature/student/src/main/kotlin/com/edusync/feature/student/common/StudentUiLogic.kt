package com.edusync.feature.student.common

import com.edusync.core.data.SessionRepository
import java.net.URI

/**
 * Pure Kotlin validation and formatting helpers for `:feature:student`.
 * Kept Android-free so unit tests run directly on the JVM.
 */
object StudentUiLogic {

    data class LevelProgress(
        val level: Int,
        val xpIntoLevel: Int,
        val xpPerLevel: Int = 500,
        val percent: Int
    )

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val PHONE_ALLOWED_REGEX = Regex("^[0-9+\\-()\\s]+$")

    fun isValidEmail(raw: String): Boolean {
        val clean = raw.trim()
        return clean.isNotEmpty() && EMAIL_REGEX.matches(clean)
    }

    fun isValidName(raw: String): Boolean = raw.trim().length >= 2

    fun isValidOptionalPhone(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return true
        if (!PHONE_ALLOWED_REGEX.matches(clean)) return false
        val digits = clean.count { it.isDigit() }
        return digits in 7..15
    }

    fun isValidOptionalHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return true
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && host.contains('.') && !clean.contains(' ')
    }

    fun isValidClassCode(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length >= 4 && clean.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    }

    fun computeLevelProgress(xp: Int, minPercent: Int = 6): LevelProgress {
        val safeXp = xp.coerceAtLeast(0)
        val level = SessionRepository.levelForXp(safeXp)
        val intoLevel = safeXp % 500
        val pct = ((intoLevel * 100) / 500).coerceIn(minPercent, 100)
        return LevelProgress(
            level = level,
            xpIntoLevel = intoLevel,
            xpPerLevel = 500,
            percent = pct
        )
    }
}
