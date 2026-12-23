package com.edusync.mobile.agent

import android.content.Context
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.core.model.MailItem

/**
 * In-app AI Agent with real, live control over EduSync's Mail, Classroom Invites,
 * Notifications, Classrooms, Progress, Voice Settings, and Screen Navigation.
 */
object EduSyncAiAgent {

    data class AgentResult(
        val replyText: String,
        val spokenSummary: String,
        val badgeLabel: String = "INIXA Agent • Executed"
    )

    @Volatile
    private var lastReferencedMailId: String? = null

    @Volatile
    private var awaitingReplyBody: Boolean = false

    fun resetConversationState() {
        lastReferencedMailId = null
        awaitingReplyBody = false
    }

    /**
     * Injects live inbox/invite/notification counts into free-form LLM requests so INIXA
     * always has accurate real-time campus awareness even for open-ended questions.
     */
    fun buildLiveContextSnapshot(): String {
        val unreadMails = MailAndNotifRepository.mails.value.count { !it.isTrash && !it.isSentByMe && !it.isRead }
        val totalMails = MailAndNotifRepository.mails.value.count { !it.isTrash && !it.isSentByMe }
        val unreadNotifs = MailAndNotifRepository.notifications.value.count { it.isNew }
        val invites = ClassroomRepository.pendingInvites.value.size
        val classrooms = ClassroomRepository.classrooms.value.size
        return """
            Live EduSync App State:
            - Unread emails: $unreadMails (total inbox: $totalMails)
            - Unread notifications: $unreadNotifs
            - Pending classroom invites: $invites
            - Enrolled classrooms: $classrooms
        """.trimIndent()
    }

    suspend fun tryExecute(
        context: Context,
        rawPrompt: String,
        onNavigate: (String) -> Unit
    ): AgentResult? {
        val trimmed = rawPrompt.trim()
        if (trimmed.isEmpty()) return null

        // Multi-turn follow-up: user previously said "reply panniru" without text
        if (awaitingReplyBody) {
            awaitingReplyBody = false
            return executeReplyMail(trimmed)
        }

        val intent = AgentIntentParser.parse(trimmed) ?: return null

        return when (intent) {
            AgentIntent.CheckMail -> executeCheckMail()
            is AgentIntent.ReplyMail -> {
                if (intent.body.isNullOrBlank()) {
                    val target = resolveReplyTarget()
                    if (target == null) {
                        AgentResult(
                            replyText = "Your inbox is empty, so there is no email to reply to right now.",
                            spokenSummary = "Your inbox is empty, so there is no email to reply to."
                        )
                    } else {
                        awaitingReplyBody = true
                        lastReferencedMailId = target.id
                        AgentResult(
                            replyText = "Sure! What message should I reply to **${target.sender.name}** (*${target.subject}*)?",
                            spokenSummary = "Sure! What message should I reply to ${target.sender.name} about ${target.subject}?",
                            badgeLabel = "INIXA Agent • Waiting for reply text"
                        )
                    }
                } else {
                    executeReplyMail(intent.body)
                }
            }
            AgentIntent.CheckClassroomInvites -> executeCheckInvites()
            is AgentIntent.RespondClassroomInvite -> executeRespondInvite(intent.accept)
            is AgentIntent.JoinClassroom -> executeJoinClassroom(intent.code)
            AgentIntent.CheckNotifications -> executeCheckNotifications()
            AgentIntent.MarkAllNotificationsRead -> executeMarkAllNotifsRead()
            AgentIntent.CheckClassrooms -> executeCheckClassrooms()
            AgentIntent.CheckProgress -> executeCheckProgress()
            is AgentIntent.SwitchVoice -> executeSwitchVoice(context, intent.voice)
            is AgentIntent.OpenScreen -> {
                onNavigate(intent.screen)
                AgentResult(
                    replyText = "Opening **${intent.screen.replaceFirstChar { it.uppercase() }}** for you.",
                    spokenSummary = "Opening ${intent.screen} now."
                )
            }
        }
    }

    private suspend fun executeCheckMail(): AgentResult {
        runCatching { MailAndNotifRepository.syncFromBackend() }
        val inbox = MailAndNotifRepository.mails.value.filter { !it.isTrash && !it.isSentByMe }
        if (inbox.isEmpty()) {
            return AgentResult(
                replyText = "I checked your **EduSync Mailbox** — no messages right now.",
                spokenSummary = "I checked your EduSync mailbox. You have no messages right now."
            )
        }
        val unread = inbox.filter { !it.isRead }
        val latest = (if (unread.isNotEmpty()) unread else inbox).take(3)
        lastReferencedMailId = latest.first().id

        val md = buildString {
            appendLine("### Mailbox Update")
            appendLine("- **Unread:** ${unread.size} | **Total Inbox:** ${inbox.size}")
            appendLine()
            latest.forEachIndexed { idx, mail ->
                val badge = if (!mail.isRead) "[Unread]" else "[Read]"
                val snippet = mail.body.replace("\n", " ").trim().take(90)
                appendLine("${idx + 1}. $badge **${mail.subject}** — from ${mail.sender.name}")
                if (snippet.isNotEmpty()) appendLine("   $snippet")
            }
            appendLine()
            append("Say **\"Reply ...\"** anytime and I will send the reply right away.")
        }

        val top = latest.first()
        val spoken = if (unread.isNotEmpty()) {
            "You have ${unread.size} unread email${if (unread.size == 1) "" else "s"}. " +
                "Latest is from ${top.sender.name}, subject: ${top.subject}. " +
                "Tell me what to reply and I will send it for you."
        } else {
            "No unread emails. Your latest message is from ${top.sender.name} about ${top.subject}."
        }
        return AgentResult(md, spoken, "INIXA Agent • Mailbox Synced")
    }

    private fun resolveReplyTarget(): MailItem? {
        val inbox = MailAndNotifRepository.mails.value.filter { !it.isTrash && !it.isSentByMe }
        val refId = lastReferencedMailId
        return inbox.firstOrNull { it.id == refId }
            ?: inbox.firstOrNull { !it.isRead }
            ?: inbox.firstOrNull()
    }

    private suspend fun executeReplyMail(replyBody: String): AgentResult {
        runCatching { MailAndNotifRepository.syncFromBackend() }
        val target = resolveReplyTarget() ?: return AgentResult(
            replyText = "I could not find any email in your inbox to reply to.",
            spokenSummary = "I could not find any email in your inbox to reply to."
        )
        val subject = if (target.subject.startsWith("Re:", ignoreCase = true)) {
            target.subject
        } else {
            "Re: ${target.subject}"
        }
        val res = MailAndNotifRepository.sendMailRemote(
            recipientEmail = target.sender.email,
            subject = subject,
            body = replyBody
        )
        MailAndNotifRepository.markRead(target.id)
        return if (res.isSuccess) {
            AgentResult(
                replyText = "Reply sent!\n- **To:** ${target.sender.name} (${target.sender.email})\n- **Subject:** $subject\n- **Message:** $replyBody",
                spokenSummary = "Done! I replied to ${target.sender.name} saying: $replyBody",
                badgeLabel = "INIXA Agent • Reply Sent"
            )
        } else {
            AgentResult(
                replyText = "Could not send the reply right now (${res.exceptionOrNull()?.message ?: "network error"}).",
                spokenSummary = "Sorry, I could not send the reply right now. Please try again.",
                badgeLabel = "INIXA Agent • Send Failed"
            )
        }
    }

    private suspend fun executeCheckInvites(): AgentResult {
        runCatching { ClassroomRepository.syncFromBackend() }
        val invites = ClassroomRepository.pendingInvites.value
        if (invites.isEmpty()) {
            return AgentResult(
                replyText = "You have **no pending classroom invites** right now.",
                spokenSummary = "You have no pending classroom invites right now."
            )
        }
        val md = buildString {
            appendLine("### Pending Classroom Invites (${invites.size})")
            invites.forEach { inv ->
                appendLine("- **${inv.classroomName}** (${inv.classroomCode}) — from ${inv.facultyName}")
            }
            appendLine()
            append("Say **\"Accept classroom request\"** to join immediately.")
        }
        val first = invites.first()
        val spoken = "You have ${invites.size} pending classroom invite${if (invites.size == 1) "" else "s"}. " +
            "Latest is ${first.classroomName} from ${first.facultyName}. Say accept classroom request to join."
        return AgentResult(md, spoken, "INIXA Agent • Invites Synced")
    }

    private suspend fun executeRespondInvite(accept: Boolean): AgentResult {
        runCatching { ClassroomRepository.syncFromBackend() }
        val invites = ClassroomRepository.pendingInvites.value
        val target = invites.firstOrNull()
        if (target == null) {
            return AgentResult(
                replyText = "No pending classroom requests found right now.",
                spokenSummary = "There are no pending classroom requests right now."
            )
        }
        val res = ClassroomRepository.respondInviteRemote(target.requestId, accept)
        val actionWord = if (accept) "Accepted" else "Declined"
        return if (res.isSuccess) {
            AgentResult(
                replyText = "$actionWord **${target.classroomName}** (${target.classroomCode}) from **${target.facultyName}**.",
                spokenSummary = if (accept) {
                    "Done! I accepted your invite and joined ${target.classroomName}."
                } else {
                    "Done! I declined the invite for ${target.classroomName}."
                },
                badgeLabel = "INIXA Agent • Invite $actionWord"
            )
        } else {
            AgentResult(
                replyText = "Could not ${if (accept) "accept" else "decline"} the invite (${res.exceptionOrNull()?.message ?: "network error"}).",
                spokenSummary = "Sorry, I could not update that classroom request right now."
            )
        }
    }

    private fun executeJoinClassroom(code: String): AgentResult {
        ClassroomRepository.joinByCodeRemote(code)
        return AgentResult(
            replyText = "Joining classroom with code **$code**.",
            spokenSummary = "Joining classroom with code $code now.",
            badgeLabel = "INIXA Agent • Join Requested"
        )
    }

    private suspend fun executeCheckNotifications(): AgentResult {
        runCatching { MailAndNotifRepository.syncFromBackend() }
        val notifs = MailAndNotifRepository.notifications.value
        val unread = notifs.filter { it.isNew }
        if (notifs.isEmpty()) {
            return AgentResult(
                replyText = "You have **no notifications** right now.",
                spokenSummary = "You have no notifications right now."
            )
        }
        val show = (if (unread.isNotEmpty()) unread else notifs).take(3)
        val md = buildString {
            appendLine("### Notifications")
            appendLine("- **Unread:** ${unread.size}")
            show.forEach { n ->
                appendLine("- **${n.title}**: ${n.message}")
            }
        }
        val first = show.first()
        val spoken = if (unread.isNotEmpty()) {
            "You have ${unread.size} unread notification${if (unread.size == 1) "" else "s"}. Latest is: ${first.title}."
        } else {
            "All caught up! Your latest notification was: ${first.title}."
        }
        return AgentResult(md, spoken, "INIXA Agent • Alerts Synced")
    }

    private suspend fun executeMarkAllNotifsRead(): AgentResult {
        MailAndNotifRepository.markAllNotificationsReadRemote()
        return AgentResult(
            replyText = "All notifications marked as **read**.",
            spokenSummary = "Done! I marked all your notifications as read.",
            badgeLabel = "INIXA Agent • Alerts Cleared"
        )
    }

    private suspend fun executeCheckClassrooms(): AgentResult {
        runCatching { ClassroomRepository.syncFromBackend() }
        val classes = ClassroomRepository.classrooms.value
        if (classes.isEmpty()) {
            return AgentResult(
                replyText = "You are not enrolled in any classrooms yet. Say **\"Join class CODE\"** to join one.",
                spokenSummary = "You are not enrolled in any classrooms yet."
            )
        }
        val md = buildString {
            appendLine("### Your Classrooms (${classes.size})")
            classes.take(5).forEach { c ->
                appendLine("- **${c.name}** (${c.code}) — ${c.facultyName}")
            }
        }
        val spoken = "You are enrolled in ${classes.size} classroom${if (classes.size == 1) "" else "s"}, including ${classes.first().name}."
        return AgentResult(md, spoken, "INIXA Agent • Classrooms Synced")
    }

    private fun executeCheckProgress(): AgentResult {
        val s = SessionRepository.session.value
            ?: return AgentResult("Please sign in first to view your progress.", "Please sign in first.")
        return AgentResult(
            replyText = "### Your Progress\n- **Level:** ${s.level}\n- **XP:** ${s.xp}\n- **Coins:** ${s.coins}\n- **Streak:** ${s.currentStreak} day(s)",
            spokenSummary = "You are at Level ${s.level} with ${s.xp} XP, ${s.coins} coins, and a ${s.currentStreak} day streak.",
            badgeLabel = "INIXA Agent • Live Stats"
        )
    }

    private fun executeSwitchVoice(context: Context, voice: String): AgentResult {
        VoicePreferences.setSelectedVoice(context, voice)
        return AgentResult(
            replyText = "Switched AI voice to **$voice**.",
            spokenSummary = "Voice switched to $voice! How does this sound?",
            badgeLabel = "INIXA Agent • Voice Updated"
        )
    }
}
