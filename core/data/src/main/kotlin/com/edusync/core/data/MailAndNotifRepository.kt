package com.edusync.core.data

import com.edusync.core.model.MailFolder
import com.edusync.core.model.MailItem
import com.edusync.core.model.MailUser
import com.edusync.core.model.NotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MailAndNotifRepository {

    private val me = MailUser("stu-1", "Aarav Kumar", "student@edusync.edu")
    val directory = listOf(
        MailUser("fac-1", "Dr. Priya Nair", "priya@edusync.edu"),
        MailUser("hod-1", "Prof. Karthik Raj", "karthik@edusync.edu"),
        MailUser("stu-2", "Divya Sharma", "divya@edusync.edu"),
        MailUser("stu-3", "Rohan Verma", "rohan@edusync.edu")
    )

    private val _mails = MutableStateFlow(
        listOf(
            MailItem(
                id = "m1",
                sender = directory[0],
                recipient = me,
                subject = "DSA Lab Assignment 3 Feedback",
                body = "Great job on your Two Sum optimal solution. Please also complete the BST traversal exercise before Friday.",
                isRead = false,
                isStarred = true,
                isTrash = false,
                isSentByMe = false,
                createdAt = "10:15 AM"
            ),
            MailItem(
                id = "m2",
                sender = directory[1],
                recipient = me,
                subject = "Department Hackathon Registration",
                body = "Stage 3 project teams can now register for the upcoming inter-college hackathon. Form teams of 3-4 in EduSync.",
                isRead = true,
                isStarred = false,
                isTrash = false,
                isSentByMe = false,
                createdAt = "Yesterday"
            ),
            MailItem(
                id = "m3",
                sender = me,
                recipient = directory[0],
                subject = "Query regarding Lab Exam 2",
                body = "Ma'am, will Dynamic Programming be included in Lab Exam 2?",
                isRead = true,
                isStarred = false,
                isTrash = false,
                isSentByMe = true,
                createdAt = "Nov 25"
            )
        )
    )
    val mails: StateFlow<List<MailItem>> = _mails.asStateFlow()

    private val _notifications = MutableStateFlow(
        listOf(
            NotificationItem("n1", "Daily Challenges Refreshed!", "Complete Easy, Medium & Hard challenges today for up to 100 XP.", "2 hours ago", "CHALLENGE", true),
            NotificationItem("n2", "Level Up: Stage 1 Master", "You unlocked Stage 2 Coding Fundamentals with your XP!", "Yesterday", "STAGE", true),
            NotificationItem("n3", "New Badge Earned", "Earned 'Speed Demon' badge for completing 3 challenges under 5 minutes.", "3 days ago", "BADGE", false),
            NotificationItem("n4", "Profile Updated", "Your academic and contact details have been saved.", "1 week ago", "PROFILE", false)
        )
    )
    val notifications: StateFlow<List<NotificationItem>> = _notifications.asStateFlow()

    fun mailsInFolder(folder: MailFolder, query: String = ""): List<MailItem> {
        val q = query.trim().lowercase()
        return _mails.value.filter { mail ->
            val inFolder = when (folder) {
                MailFolder.INBOX -> !mail.isTrash && !mail.isSentByMe
                MailFolder.SENT -> !mail.isTrash && mail.isSentByMe
                MailFolder.STARRED -> !mail.isTrash && mail.isStarred
                MailFolder.TRASH -> mail.isTrash
            }
            val matchesQuery = q.isEmpty() ||
                mail.subject.lowercase().contains(q) ||
                mail.sender.name.lowercase().contains(q) ||
                mail.body.lowercase().contains(q)
            inFolder && matchesQuery
        }
    }

    fun markRead(mailId: String) {
        _mails.value = _mails.value.map { if (it.id == mailId) it.copy(isRead = true) else it }
    }

    fun toggleStar(mailId: String) {
        _mails.value = _mails.value.map { if (it.id == mailId) it.copy(isStarred = !it.isStarred) else it }
    }

    fun toggleTrash(mailId: String) {
        _mails.value = _mails.value.map { if (it.id == mailId) it.copy(isTrash = !it.isTrash) else it }
    }

    fun sendMail(recipientEmail: String, subject: String, body: String) {
        val target = directory.find { it.email.equals(recipientEmail.trim(), ignoreCase = true) }
            ?: MailUser("ext", recipientEmail.substringBefore("@"), recipientEmail.trim())
        val newMail = MailItem(
            id = "m-${System.currentTimeMillis()}",
            sender = me,
            recipient = target,
            subject = subject.trim(),
            body = body.trim(),
            isRead = true,
            isStarred = false,
            isTrash = false,
            isSentByMe = true,
            createdAt = "Just now"
        )
        _mails.value = listOf(newMail) + _mails.value
    }

    fun markAllNotificationsRead() {
        _notifications.value = _notifications.value.map { it.copy(isNew = false) }
    }
}
