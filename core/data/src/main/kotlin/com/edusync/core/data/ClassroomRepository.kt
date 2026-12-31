package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.model.AnnouncementItem
import com.edusync.core.model.AssignmentItem
import com.edusync.core.model.AssignmentSubmissionItem
import com.edusync.core.model.ClassroomItem
import com.edusync.core.model.PendingClassroomInvite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object ClassroomRepository {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _classrooms = MutableStateFlow(
        listOf(
            ClassroomItem("cls-1", "Data Structures & Algorithms", "DSA204", "Dr. Priya Nair", "priya@edusync.edu", 48),
            ClassroomItem("cls-2", "Professional Communication Lab", "COM101", "Prof. Ananya Rao", "ananya@edusync.edu", 52)
        )
    )
    val classrooms: StateFlow<List<ClassroomItem>> = _classrooms.asStateFlow()

    private val _pendingInvites = MutableStateFlow(
        listOf(
            PendingClassroomInvite("req-1", "cls-3", "Full-Stack Android Lab", "AND305", "Dr. Karthik Raj", "karthik@edusync.edu", "2h ago")
        )
    )
    val pendingInvites: StateFlow<List<PendingClassroomInvite>> = _pendingInvites.asStateFlow()

    private val _announcements = MutableStateFlow(
        listOf(
            AnnouncementItem("a1", "cls-1", "Lab Exam 2 syllabus updated: Trees, Graphs & Dynamic Programming.", "Today, 9:30 AM"),
            AnnouncementItem("a2", "cls-1", "Submit Two Sum & Binary Search assignments before Friday 6 PM.", "Yesterday"),
            AnnouncementItem("a3", "cls-2", "Speaking assessment slots are open in Stage 1 module.", "2 days ago")
        )
    )
    val announcements: StateFlow<List<AnnouncementItem>> = _announcements.asStateFlow()

    private val _seenAnnouncementIds = MutableStateFlow<Set<String>>(emptySet())
    val seenAnnouncementIds: StateFlow<Set<String>> = _seenAnnouncementIds.asStateFlow()

    fun markAnnouncementRead(id: String) {
        if (id.isBlank()) return
        if (id in _seenAnnouncementIds.value) return
        _seenAnnouncementIds.value = _seenAnnouncementIds.value + id
        persist()
    }

    fun markAllAnnouncementsRead(ids: Collection<String>) {
        val next = _seenAnnouncementIds.value + ids.filter { it.isNotBlank() }
        if (next != _seenAnnouncementIds.value) {
            _seenAnnouncementIds.value = next
            persist()
        }
    }

    suspend fun refreshAnnouncements(): Result<List<AnnouncementItem>> {
        if (!EduSyncApiClient.hasToken()) {
            return Result.success(_announcements.value)
        }
        val res = EduSyncApiClient.fetchAnnouncements()
        res.onSuccess { list ->
            _announcements.value = list
            persist()
        }
        return res
    }

    private val _assignments = MutableStateFlow(
        listOf(
            AssignmentItem(
                id = "asg-1",
                classroomId = "cls-1",
                title = "Implement Binary Search Tree",
                description = "Write insert, search, and inorder traversal in Python or Kotlin.",
                dueDate = "Due Dec 02",
                xpReward = 75,
                coinReward = 50,
                maxPoints = 100,
                submission = null
            ),
            AssignmentItem(
                id = "asg-2",
                classroomId = "cls-1",
                title = "Two Sum Optimal Solution",
                description = "Solve Two Sum in O(n) using a HashMap.",
                dueDate = "Due Nov 25",
                xpReward = 50,
                coinReward = 30,
                maxPoints = 100,
                submission = AssignmentSubmissionItem("sub-1", "fun twoSum(nums: IntArray, target: Int) { ... }", 95, "Clean O(n) solution!", "GRADED", "Nov 24")
            )
        )
    )
    val assignments: StateFlow<List<AssignmentItem>> = _assignments.asStateFlow()

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    suspend fun respondInviteRemote(requestId: String, accept: Boolean): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) {
            respondInvite(requestId, accept)
            return Result.success(Unit)
        }
        val res = EduSyncApiClient.respondClassroomInvite(requestId, accept)
        res.onSuccess {
            val invite = _pendingInvites.value.find { it.requestId == requestId }
            _pendingInvites.value = _pendingInvites.value.filterNot { it.requestId == requestId }
            if (accept && invite != null) {
                upsertFromFaculty(
                    id = invite.classroomId,
                    name = invite.classroomName,
                    code = invite.classroomCode,
                    facultyName = invite.facultyName,
                    facultyEmail = invite.facultyEmail,
                    studentCount = 1
                )
            }
            persist()
            syncFromBackend()
        }
        return res
    }

    fun respondInvite(requestId: String, accept: Boolean) {
        val invite = _pendingInvites.value.find { it.requestId == requestId } ?: return
        _pendingInvites.value = _pendingInvites.value.filterNot { it.requestId == requestId }
        if (accept) {
            _classrooms.value = _classrooms.value + ClassroomItem(
                id = invite.classroomId,
                name = invite.classroomName,
                code = invite.classroomCode,
                facultyName = invite.facultyName,
                facultyEmail = invite.facultyEmail,
                studentCount = 36
            )
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                EduSyncApiClient.respondClassroomInvite(requestId, accept)
                syncFromBackend()
            }
        }
    }

    fun clearMockDataForLiveSession() {
        _classrooms.value = emptyList()
        _pendingInvites.value = emptyList()
        _announcements.value = emptyList()
        _assignments.value = emptyList()
    }

    suspend fun syncFromBackend() = coroutineScope {
        if (!EduSyncApiClient.hasToken()) return@coroutineScope
        launch { EduSyncApiClient.fetchClassrooms().onSuccess { _classrooms.value = it } }
        launch { EduSyncApiClient.fetchClassroomInvites().onSuccess { _pendingInvites.value = it } }
        launch { EduSyncApiClient.fetchAnnouncements().onSuccess { _announcements.value = it } }
        launch { EduSyncApiClient.fetchAssignments().onSuccess { _assignments.value = it } }
    }.also {
        if (EduSyncApiClient.hasToken()) persist()
    }

    fun joinByCodeRemote(code: String) {
        if (!EduSyncApiClient.hasToken()) {
            joinByCode(code)
            return
        }
        syncScope.launch {
            EduSyncApiClient.joinClassroom(code).onSuccess {
                syncFromBackend()
            }
        }
    }

    fun joinByCode(code: String): Boolean {
        val clean = code.trim().uppercase()
        if (clean.length < 4) return false
        if (_classrooms.value.any { it.code.equals(clean, ignoreCase = true) }) return true
        val matchedFaculty = FacultyRepository.findClassroomByCode(clean)
        _classrooms.value = _classrooms.value + if (matchedFaculty != null) {
            ClassroomItem(
                id = matchedFaculty.id,
                name = matchedFaculty.name,
                code = matchedFaculty.code,
                facultyName = SessionRepository.session.value?.name ?: "Faculty Lead",
                facultyEmail = SessionRepository.session.value?.email ?: "faculty@edusync.edu",
                studentCount = matchedFaculty.studentCount.coerceAtLeast(1)
            )
        } else {
            ClassroomItem(
                id = "cls-${System.currentTimeMillis()}",
                name = "Classroom $clean",
                code = clean,
                facultyName = "Department Faculty",
                facultyEmail = "faculty@edusync.edu",
                studentCount = 28
            )
        }
        persist()
        return true
    }

    fun upsertFromFaculty(
        id: String,
        name: String,
        code: String,
        facultyName: String,
        facultyEmail: String,
        studentCount: Int
    ) {
        val item = ClassroomItem(id, name, code, facultyName, facultyEmail, studentCount)
        val exists = _classrooms.value.any { it.id == id || it.code.equals(code, ignoreCase = true) }
        _classrooms.value = if (exists) {
            _classrooms.value.map {
                if (it.id == id || it.code.equals(code, ignoreCase = true)) item else it
            }
        } else {
            _classrooms.value + item
        }
        persist()
    }

    fun addAnnouncementFromFaculty(classroomId: String, message: String, timestamp: String) {
        val item = AnnouncementItem(
            id = "ann_${System.currentTimeMillis()}",
            classroomId = classroomId,
            content = message,
            createdAt = timestamp
        )
        _announcements.value = listOf(item) + _announcements.value
        persist()
    }

    fun addAssignmentFromFaculty(
        id: String,
        classroomId: String,
        title: String,
        dueDate: String,
        maxPoints: Int
    ) {
        if (_assignments.value.any { it.id == id }) return
        _assignments.value = listOf(
            AssignmentItem(
                id = id,
                classroomId = classroomId,
                title = title,
                description = "Assigned via Faculty Portal",
                dueDate = dueDate,
                xpReward = 75,
                coinReward = 50,
                maxPoints = maxPoints,
                submission = null
            )
        ) + _assignments.value
        persist()
    }

    fun applyGradeFromFaculty(
        assignmentTitle: String,
        classroomId: String,
        grade: Int,
        feedback: String
    ) {
        _assignments.value = _assignments.value.map { asg ->
            val sameRoom = classroomId.isBlank() || asg.classroomId == classroomId
            val existingSub = asg.submission
            if (sameRoom && existingSub != null && asg.title.equals(assignmentTitle, ignoreCase = true)) {
                asg.copy(
                    submission = existingSub.copy(
                        grade = grade,
                        feedback = feedback.ifBlank { "Graded by faculty" },
                        status = "GRADED"
                    )
                )
            } else {
                asg
            }
        }
        persist()
    }

    suspend fun submitAssignmentRemote(
        assignmentId: String,
        content: String
    ): Result<AssignmentSubmissionItem> {
        val target = _assignments.value.find { it.id == assignmentId }
            ?: return Result.failure(IllegalStateException("Assignment not found"))
        if (!EduSyncApiClient.hasToken()) {
            submitAssignment(assignmentId, content)
            val sub = _assignments.value.find { it.id == assignmentId }?.submission
                ?: return Result.failure(IllegalStateException("Submission failed"))
            return Result.success(sub)
        }
        val res = EduSyncApiClient.submitAssignment(assignmentId, content)
        res.onSuccess { sub ->
            _assignments.value = _assignments.value.map {
                if (it.id == assignmentId) it.copy(submission = sub) else it
            }
            val session = SessionRepository.session.value
            FacultyRepository.recordStudentSubmissionFromStudent(
                classroomId = target.classroomId,
                classroomName = _classrooms.value.find { it.id == target.classroomId }?.name ?: "Classroom",
                assignmentTitle = target.title,
                studentName = session?.name ?: "Student",
                studentEmail = session?.email ?: "student@edusync.edu"
            )
            persist()
            syncFromBackend()
        }
        return res
    }

    fun submitAssignment(assignmentId: String, code: String) {
        val target = _assignments.value.find { it.id == assignmentId } ?: return
        _assignments.value = _assignments.value.map {
            if (it.id == assignmentId) {
                it.copy(
                    submission = AssignmentSubmissionItem(
                        id = "sub-${System.currentTimeMillis()}",
                        code = code,
                        grade = null,
                        feedback = null,
                        status = "SUBMITTED",
                        createdAt = "Just now"
                    )
                )
            } else it
        }
        val session = SessionRepository.session.value
        FacultyRepository.recordStudentSubmissionFromStudent(
            classroomId = target.classroomId,
            classroomName = _classrooms.value.find { it.id == target.classroomId }?.name ?: "Classroom",
            assignmentTitle = target.title,
            studentName = session?.name ?: "Student",
            studentEmail = session?.email ?: "student@edusync.edu"
        )
        SessionRepository.awardXpAndCoins(target.xpReward, target.coinReward)
        persist()
        if (EduSyncApiClient.hasToken()) {
            syncScope.launch {
                EduSyncApiClient.submitAssignment(assignmentId, code).onSuccess {
                    syncFromBackend()
                }
            }
        }
    }

    fun replaceAnnouncement(updated: AnnouncementItem) {
        _announcements.value = _announcements.value.map {
            if (it.id == updated.id) updated else it
        }
        persist()
    }

    fun removeClassroomLocal(classroomId: String) {
        _classrooms.value = _classrooms.value.filterNot { it.id == classroomId }
        _announcements.value = _announcements.value.filterNot { it.classroomId == classroomId }
        _assignments.value = _assignments.value.filterNot { it.classroomId == classroomId }
        persist()
    }

    fun clearSubmissionLocal(assignmentId: String) {
        _assignments.value = _assignments.value.map {
            if (it.id == assignmentId) it.copy(submission = null) else it
        }
        persist()
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _classrooms.value.forEach { c ->
            appendLine(PersistenceCodec.joinFields("CR", c.id, c.name, c.code, c.facultyName, c.facultyEmail, c.studentCount))
        }
        _pendingInvites.value.forEach { inv ->
            appendLine(PersistenceCodec.joinFields("IV", inv.requestId, inv.classroomId, inv.classroomName, inv.classroomCode, inv.facultyName, inv.facultyEmail, inv.createdAt))
        }
        _announcements.value.forEach { a ->
            appendLine(PersistenceCodec.joinFields("AN", a.id, a.classroomId, a.content, a.createdAt))
        }
        _seenAnnouncementIds.value.forEach { id ->
            appendLine(PersistenceCodec.joinFields("ANR", id))
        }
        _assignments.value.forEach { asg ->
            val sub = asg.submission
            appendLine(
                PersistenceCodec.joinFields(
                    "AS", asg.id, asg.classroomId, asg.title, asg.description, asg.dueDate,
                    asg.xpReward, asg.coinReward, asg.maxPoints,
                    sub != null,
                    sub?.id ?: "", sub?.code ?: "", sub?.grade?.toString() ?: "",
                    sub?.feedback ?: "", sub?.status ?: "", sub?.createdAt ?: ""
                )
            )
        }
    }

    internal fun restoreState(raw: String) {
        val rooms = mutableListOf<ClassroomItem>()
        val invites = mutableListOf<PendingClassroomInvite>()
        var hasInvitesMarker = false
        val anns = mutableListOf<AnnouncementItem>()
        val seenAnnIds = mutableSetOf<String>()
        val asgs = mutableListOf<AssignmentItem>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "CR" -> if (p.size >= 7) {
                        rooms += ClassroomItem(p[1], p[2], p[3], p[4], p[5], p[6].toInt())
                    }
                    "IV" -> if (p.size >= 8) {
                        hasInvitesMarker = true
                        invites += PendingClassroomInvite(p[1], p[2], p[3], p[4], p[5], p[6], p[7])
                    }
                    "AN" -> if (p.size >= 5) {
                        anns += AnnouncementItem(p[1], p[2], p[3], p[4])
                    }
                    "ANR" -> if (p.size >= 2) {
                        seenAnnIds += p[1]
                    }
                    "AS" -> if (p.size >= 16) {
                        val hasSub = p[9].toBoolean()
                        val sub = if (hasSub) {
                            AssignmentSubmissionItem(
                                id = p[10],
                                code = p[11],
                                grade = p[12].toIntOrNull(),
                                feedback = p[13].ifEmpty { null },
                                status = p[14],
                                createdAt = p[15]
                            )
                        } else null
                        asgs += AssignmentItem(
                            id = p[1], classroomId = p[2], title = p[3], description = p[4],
                            dueDate = p[5], xpReward = p[6].toInt(), coinReward = p[7].toInt(),
                            maxPoints = p[8].toInt(), submission = sub
                        )
                    }
                }
            }
        }
        if (rooms.isNotEmpty()) _classrooms.value = rooms
        if (hasInvitesMarker || rooms.size > 2) _pendingInvites.value = invites
        if (anns.isNotEmpty()) _announcements.value = anns
        if (seenAnnIds.isNotEmpty()) _seenAnnouncementIds.value = seenAnnIds
        if (asgs.isNotEmpty()) _assignments.value = asgs
    }
}
