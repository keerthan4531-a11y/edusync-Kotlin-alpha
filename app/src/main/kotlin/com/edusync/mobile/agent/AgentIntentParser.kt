package com.edusync.mobile.agent

import com.edusync.core.designsystem.voice.OpenAiFmTtsEngine

sealed class AgentIntent {
    data object CheckMail : AgentIntent()
    data class ReplyMail(val body: String?) : AgentIntent()
    data object CheckClassroomInvites : AgentIntent()
    data class RespondClassroomInvite(val accept: Boolean) : AgentIntent()
    data class JoinClassroom(val code: String) : AgentIntent()
    data object CheckNotifications : AgentIntent()
    data object MarkAllNotificationsRead : AgentIntent()
    data object CheckClassrooms : AgentIntent()
    data object CheckProgress : AgentIntent()
    data class SwitchVoice(val voice: String) : AgentIntent()
    data class OpenScreen(val screen: String) : AgentIntent()
}

/**
 * Pure Kotlin English / Tanglish / Tamil intent parser for the EduSync in-app AI Agent.
 * Zero Android dependencies so it can be unit tested directly on the JVM.
 */
object AgentIntentParser {

    private val REPLY_TRIGGER_REGEX = Regex(
        """(?i)(?:reply|replay|respond)(?:\s+(?:panniru|pannu|panna|to\s+(?:it|that|mail|email)|saying|with|msg|message))?[\s:,-]*(.*)"""
    )
    private val JOIN_CODE_REGEX = Regex(
        """(?i)(?:join\s+(?:class|classroom)|class\s+join)(?:\s+(?:code|with\s+code))?\s+([A-Za-z0-9]{4,12})"""
    )
    private val VOICE_CHANGE_REGEX = Regex(
        """(?i)(?:change|switch|set|use)\s+(?:the\s+)?voice(?:\s+to)?\s+([a-z]+)|voice\s+(?:to\s+)?([a-z]+)"""
    )

    fun parse(rawInput: String): AgentIntent? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()

        // 1. Voice switching (all 13 OpenAI.fm voices)
        VOICE_CHANGE_REGEX.find(text)?.let { match ->
            val candidate = (match.groupValues[1].ifBlank { match.groupValues[2] }).lowercase()
            if (candidate in OpenAiFmTtsEngine.SUPPORTED_VOICES) {
                return AgentIntent.SwitchVoice(candidate)
            }
        }

        // 2. Join classroom by code
        JOIN_CODE_REGEX.find(text)?.let { match ->
            val code = match.groupValues[1].uppercase()
            return AgentIntent.JoinClassroom(code)
        }

        // 3. Accept / Decline Classroom Invite (English + Tanglish)
        val mentionsClassroomInvite = lower.contains("classroom") ||
            lower.contains("class rq") ||
            lower.contains("class req") ||
            lower.contains("invite") ||
            lower.contains("join request") ||
            lower.contains("class request")
        if (mentionsClassroomInvite) {
            val wantsAccept = lower.contains("accept") ||
                lower.contains("approve") ||
                lower.contains("join panniru") ||
                lower.contains("accpet") ||
                lower.contains("accept pann")
            val wantsDecline = lower.contains("decline") ||
                lower.contains("reject") ||
                lower.contains("cancel") ||
                lower.contains("deny")
            if (wantsAccept) return AgentIntent.RespondClassroomInvite(accept = true)
            if (wantsDecline) return AgentIntent.RespondClassroomInvite(accept = false)
            if (lower.contains("check") || lower.contains("pending") || lower.contains("any") ||
                lower.contains("irukka") || lower.contains("vanthu") || lower.contains("list")
            ) {
                return AgentIntent.CheckClassroomInvites
            }
        }

        // 4. Reply to mail (supports English + Tanglish "replay panniru / reply pannu")
        if (lower.contains("reply") || lower.contains("replay") || lower.contains("respond")) {
            val m = REPLY_TRIGGER_REGEX.find(text)
            val body = m?.groupValues?.getOrNull(1)
                ?.trim()
                ?.removePrefix("that ")
                ?.removePrefix("saying ")
                ?.removePrefix("nu ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            // Ignore generic study questions like "how does reply work"
            val isActionLike = lower.contains("mail") ||
                lower.contains("pann") ||
                lower.contains("athuku") ||
                lower.contains("send") ||
                lower.startsWith("reply") ||
                lower.startsWith("replay") ||
                lower.startsWith("respond") ||
                body != null
            if (isActionLike) {
                return AgentIntent.ReplyMail(body)
            }
        }

        // 5. Open / Navigate screens
        if (lower.startsWith("open ") || lower.startsWith("go to ") || lower.startsWith("show ")) {
            when {
                lower.contains("mail") || lower.contains("inbox") -> return AgentIntent.OpenScreen("mail")
                lower.contains("notif") || lower.contains("alert") -> return AgentIntent.OpenScreen("notifications")
                lower.contains("classroom") || lower.contains("class") -> return AgentIntent.OpenScreen("classrooms")
                lower.contains("setting") -> return AgentIntent.OpenScreen("settings")
                lower.contains("profile") -> return AgentIntent.OpenScreen("profile")
                lower.contains("home") || lower.contains("dashboard") -> return AgentIntent.OpenScreen("home")
                lower.contains("stage") -> return AgentIntent.OpenScreen("stages")
            }
        }

        // 6. Mark all notifications read
        if ((lower.contains("notif") || lower.contains("alert")) &&
            (lower.contains("mark all") || lower.contains("read all") || lower.contains("clear"))
        ) {
            return AgentIntent.MarkAllNotificationsRead
        }

        // 7. Check notifications / alerts
        if ((lower.contains("notif") || lower.contains("alert")) &&
            (lower.contains("check") || lower.contains("any") || lower.contains("new") ||
                lower.contains("irukka") || lower.contains("vanthu") || lower.contains("unread") ||
                lower.contains("show") || lower.contains("list"))
        ) {
            return AgentIntent.CheckNotifications
        }

        // 8. Check mail / inbox (English + Tanglish)
        if ((lower.contains("mail") || lower.contains("inbox")) &&
            (lower.contains("check") || lower.contains("any") || lower.contains("new") ||
                lower.contains("irukka") || lower.contains("vanthu") || lower.contains("unread") ||
                lower.contains("sollu") || lower.contains("read") || lower.contains("latest"))
        ) {
            return AgentIntent.CheckMail
        }

        // 9. Enrolled classrooms summary
        if ((lower.contains("my class") || lower.contains("classrooms") || lower.contains("enrolled class")) &&
            (lower.contains("list") || lower.contains("show") || lower.contains("check") ||
                lower.contains("enna") || lower.contains("my"))
        ) {
            return AgentIntent.CheckClassrooms
        }

        // 10. Student progress / XP / Coins / Streak
        if (lower.contains("my xp") || lower.contains("my coins") || lower.contains("my streak") ||
            lower.contains("my level") || lower.contains("my progress") ||
            (lower.contains("evlo") && (lower.contains("xp") || lower.contains("coin") || lower.contains("streak")))
        ) {
            return AgentIntent.CheckProgress
        }

        return null
    }
}
