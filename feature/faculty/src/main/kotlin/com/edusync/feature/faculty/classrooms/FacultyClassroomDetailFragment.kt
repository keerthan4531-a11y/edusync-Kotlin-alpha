package com.edusync.feature.faculty.classrooms

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.AttachmentRemoteApi
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.FacultyRemoteApi
import com.edusync.core.data.remote.ParsedAttachment
import kotlinx.coroutines.launch
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ActionLoadingHelper
import com.edusync.core.designsystem.UIengine.AttachmentOpener
import com.edusync.core.designsystem.UIengine.ClassroomBubbleHelper
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyClassroomDetailBinding

class FacultyClassroomDetailFragment : Fragment() {

    private var _binding: FragmentFacultyClassroomDetailBinding? = null
    private val binding get() = _binding!!

    private var classroomId: String = ""
    private var selectedTab: Int = 0 // 0=Stream, 1=Classwork, 2=Grades, 3=People
    private var pendingOnlyGrades: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        classroomId = arguments?.getString(ARG_ID).orEmpty()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyClassroomDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = FacultyUiHelpers.dp(ctx, 6),
            minBottomPad = FacultyUiHelpers.dp(ctx, 104)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) {
            refreshMeta()
            renderContent()
        }
        refreshMeta()
        renderTabs()
        renderContent()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (eventType == "CLASSROOM_CHAT" && selectedTab == 0) {
                            renderContent()
                        }
                    }
                }
                launch { FacultyRepository.classroomsState.collect { if (_binding != null) refreshMeta() } }
                launch { FacultyRepository.studentsState.collect { if (_binding != null && selectedTab == 3) renderContent() } }
                launch { FacultyRepository.submissionsState.collect { if (_binding != null && selectedTab == 2) renderContent() } }
                launch { FacultyRepository.assignmentsState.collect { if (_binding != null && selectedTab == 1) renderContent() } }
                launch { FacultyRepository.announcementsState.collect { if (_binding != null && selectedTab == 0) renderContent() } }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            refreshMeta()
            renderContent()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun refreshMeta() {
        val cls = FacultyRepository.getClassroom(classroomId)
        binding.tvClassName.text = cls?.name ?: "Classroom"
        val count = cls?.studentCount ?: 0
        val studentLabel = if (count == 1) "Student" else "Students"
        binding.tvClassMeta.text = "Code: ${cls?.code ?: "-"}  •  $count $studentLabel"
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.tabContainer.removeAllViews()
        val tabs = listOf("Stream", "Classwork", "Grades", "People")
        tabs.forEachIndexed { idx, label ->
            binding.tabContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.btnTabAction.text = when (selectedTab) {
            0 -> "+ Announce"
            1 -> "+ Assignment"
            2 -> if (pendingOnlyGrades) "All Grades" else "Pending Only"
            else -> "+ Add Student"
        }
        binding.btnTabAction.setOnClickListener {
            when (selectedTab) {
                0 -> showAnnouncementSheet()
                1 -> showCreateAssignmentSheet()
                2 -> {
                    pendingOnlyGrades = !pendingOnlyGrades
                    renderTabs()
                    renderContent()
                }
                else -> showAddStudentSheet()
            }
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.contentContainer.removeAllViews()
        when (selectedTab) {
            0 -> {
                val posts = FacultyRepository.announcementsFor(classroomId)
                binding.emptyStateView.visibility = View.GONE

                // Classroom Discussion (Faculty & Students)
                val chatCard = FacultyUiHelpers.createGlassCard(ctx)
                chatCard.addView(FacultyUiHelpers.titleText(ctx, "Classroom Discussion (Staff & Students)", 14f))
                val chatList = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, FacultyUiHelpers.dp(ctx, 8), 0, FacultyUiHelpers.dp(ctx, 8))
                }
                chatCard.addView(chatList)
                val etChat = android.widget.EditText(ctx).apply {
                    hint = "Reply to students in this classroom..."
                    setHintTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                    textSize = 13.5f
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding(FacultyUiHelpers.dp(ctx, 14), FacultyUiHelpers.dp(ctx, 10), FacultyUiHelpers.dp(ctx, 14), FacultyUiHelpers.dp(ctx, 10))
                }
                chatCard.addView(etChat)
                val sendHandle = ActionLoadingHelper.createActionPill(
                    ctx = ctx,
                    text = "Send Message",
                    primary = true,
                    fillWidth = true
                ) { handle ->
                    val txt = etChat.text?.toString()?.trim().orEmpty()
                    if (txt.isEmpty()) {
                        GlassToast.show(ctx, "Write a message first")
                        return@createActionPill
                    }
                    handle.setLoading(true, "Sending...")
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = FacultyRemoteApi.sendClassroomMessage(classroomId, txt)
                        if (_binding == null || !isAdded) return@launch
                        handle.setLoading(false)
                        res.onSuccess {
                            etChat.text?.clear()
                            renderContent()
                        }.onFailure {
                            GlassToast.show(requireContext(), it.message?.substringAfter(": ") ?: "Failed to send")
                        }
                    }
                }
                (sendHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = FacultyUiHelpers.dp(ctx, 8)
                chatCard.addView(sendHandle.container)
                binding.contentContainer.addView(chatCard)

                val myUserId = SessionRepository.session.value?.id.orEmpty()
                if (EduSyncApiClient.hasToken()) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        FacultyRemoteApi.fetchClassroomMessages(classroomId).onSuccess { msgs ->
                            if (_binding == null || !isAdded) return@onSuccess
                            chatList.removeAllViews()
                            if (msgs.isEmpty()) {
                                chatList.addView(FacultyUiHelpers.subtitleText(ctx, "No messages yet. Say hello to your students!", 1))
                            } else {
                                msgs.takeLast(30).forEach { m ->
                                    ClassroomBubbleHelper.addChatBubble(
                                        container = chatList,
                                        ctx = ctx,
                                        senderName = m.senderName,
                                        senderRole = m.senderRole,
                                        content = m.content,
                                        createdAt = m.createdAt,
                                        isMine = myUserId.isNotBlank() && m.senderId == myUserId
                                    )
                                }
                            }
                        }
                    }
                }

                posts.forEach { post ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, post.author, 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, post.timestamp, 2))
                    card.addView(TextView(ctx).apply {
                        text = post.message
                        textSize = 13f
                        setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = FacultyUiHelpers.dp(ctx, 8) }
                    })
                    binding.contentContainer.addView(card)
                }
            }
            1 -> {
                val assignments = FacultyRepository.assignmentsFor(classroomId)
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    assignments.isEmpty(),
                    badge = "CLASSWORK",
                    title = "No Assignments Posted",
                    subtitle = "Create an assignment to sync directly to student classrooms.",
                    actionLabel = "+ New Assignment"
                ) { showCreateAssignmentSheet() }

                assignments.forEach { asg ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, asg.title, 15f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Due: ${asg.dueDate}  •  Max Marks: ${asg.maxMarks}  •  ${asg.submissionCount} turned in", 4))
                    binding.contentContainer.addView(card)
                }
            }
            2 -> {
                val allSubs = FacultyRepository.submissionsFor(classroomId)
                val subs = if (pendingOnlyGrades) allSubs.filter { it.status == "Pending" } else allSubs
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    subs.isEmpty(),
                    badge = "GRADING",
                    title = if (pendingOnlyGrades) "No Pending Reviews" else "No Submissions Yet",
                    subtitle = if (pendingOnlyGrades) "All turned-in assignments in this course are graded." else "Student submissions will appear here automatically.",
                    actionLabel = if (pendingOnlyGrades) "Show All Grades" else null
                ) {
                    pendingOnlyGrades = false
                    renderTabs()
                    renderContent()
                }

                subs.forEach { sub ->
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showGradeSheet(sub.id, sub.studentName, sub.grade, sub.feedback) }
                    }
                    val isGraded = sub.grade != null
                    card.addView(
                        ClassroomBubbleHelper.createStatusBadge(
                            ctx,
                            if (isGraded) "Graded • ${sub.grade}/100" else "Pending Review • Tap to grade ›",
                            positive = isGraded,
                            pending = !isGraded
                        )
                    )
                    card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, sub.submittedAt, 2))

                    val parsedAtt = AttachmentRemoteApi.parseAttachmentFromContent(sub.submissionContent)
                    val cleanNotes = AttachmentRemoteApi.stripAttachmentTag(sub.submissionContent)
                    when (parsedAtt) {
                        is ParsedAttachment.RemoteFile -> {
                            val alreadyCached = AttachmentOpener.isCached(ctx, parsedAtt.fileId, parsedAtt.filename)
                            val openHandle = ActionLoadingHelper.createActionPill(
                                ctx = ctx,
                                text = if (alreadyCached) "View: ${parsedAtt.filename}  ›" else "View: ${parsedAtt.filename}  ↓",
                                primary = false,
                                accentSoft = true,
                                fillWidth = true
                            ) { handle ->
                                val cached = AttachmentOpener.cachedFile(ctx, parsedAtt.fileId, parsedAtt.filename)
                                if (cached.exists() && cached.length() > 0L) {
                                    AttachmentOpener.previewCachedFile(
                                        parentFragmentManager,
                                        cached,
                                        parsedAtt.filename,
                                        parsedAtt.contentType
                                    )
                                    return@createActionPill
                                }
                                handle.setLoading(true, "Loading file...")
                                viewLifecycleOwner.lifecycleScope.launch {
                                    val dl = AttachmentRemoteApi.downloadAttachment(
                                        fileId = parsedAtt.fileId,
                                        fallbackName = parsedAtt.filename,
                                        fallbackMime = parsedAtt.contentType
                                    )
                                    if (_binding == null || !isAdded) return@launch
                                    handle.setLoading(false)
                                    dl.onSuccess { file ->
                                        val saved = AttachmentOpener.saveToCache(
                                            requireContext(),
                                            parsedAtt.fileId,
                                            parsedAtt.filename,
                                            file.bytes
                                        )
                                        handle.setLabel("View: ${parsedAtt.filename}  ›")
                                        if (saved != null) {
                                            AttachmentOpener.previewCachedFile(
                                                parentFragmentManager,
                                                saved,
                                                parsedAtt.filename,
                                                file.contentType
                                            )
                                        } else {
                                            AttachmentOpener.openDownloadedFile(
                                                requireContext(),
                                                file.bytes,
                                                file.filename,
                                                file.contentType
                                            )
                                        }
                                    }.onFailure { err ->
                                        GlassToast.show(
                                            requireContext(),
                                            err.message?.substringAfter(": ") ?: "Could not open attachment"
                                        )
                                    }
                                }
                            }
                            (openHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = FacultyUiHelpers.dp(ctx, 8)
                            card.addView(openHandle.container)
                        }
                        is ParsedAttachment.LegacyNameOnly -> {
                            card.addView(FacultyUiHelpers.subtitleText(ctx, "Legacy attachment (name only): ${parsedAtt.filename}", 4))
                        }
                        null -> Unit
                    }
                    if (cleanNotes.isNotBlank()) {
                        card.addView(FacultyUiHelpers.subtitleText(ctx, "Work: ${cleanNotes.take(180)}", 6))
                    }
                    if (sub.feedback.isNotEmpty()) {
                        card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 4))
                    }
                    binding.contentContainer.addView(card)
                }
            }
            else -> {
                val students = FacultyRepository.studentsFor(classroomId)
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    students.isEmpty(),
                    badge = "ROSTER",
                    title = "No Enrolled Students",
                    subtitle = "Enroll students manually or share your classroom join code.",
                    actionLabel = "+ Add Student"
                ) { showAddStudentSheet() }

                students.forEach { st ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, "${st.name} (${st.rollNumber})", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${st.email}  •  Attendance: ${st.attendancePercent}%", 4))
                    binding.contentContainer.addView(card)
                }
            }
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.contentContainer)
    }

    private fun showAnnouncementSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Post Announcement",
            subtitle = "Broadcasts to students in this classroom.",
            confirmLabel = "Post",
            loadingLabel = "Posting...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "message",
                    label = "Announcement",
                    hint = "Write update or deadline reminder..."
                )
            )
        ) { values ->
            val msg = values["message"].orEmpty()
            if (msg.isEmpty()) {
                GlassToast.show(ctx, "Enter an announcement message")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty message"))
            }
            val author = SessionRepository.session.value?.name ?: "Faculty"
            val res = FacultyRepository.postAnnouncementRemote(classroomId, author, msg)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                renderContent()
                GlassToast.show(requireContext(), "Announcement posted")
            }.onFailure { err ->
                val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to post announcement" }
                    ?: "Failed to post announcement"
                GlassToast.show(requireContext(), errMsg)
            }
            res
        }
    }

    private fun showCreateAssignmentSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "New Assignment",
            subtitle = "Creates classwork synced with Student classrooms.",
            confirmLabel = "Create",
            loadingLabel = "Creating...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("title", "Assignment Title", "e.g., Lab 5 Graph Algorithms"),
                FacultyUiHelpers.ModalField.Text("due", "Due Date", "e.g., Dec 20", "Due Dec 20"),
                FacultyUiHelpers.ModalField.Text("marks", "Max Marks", "100", "100", InputType.TYPE_CLASS_NUMBER)
            )
        ) { values ->
            val title = values["title"].orEmpty()
            if (title.isEmpty()) {
                GlassToast.show(ctx, "Enter assignment title")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty title"))
            }
            val due = values["due"].orEmpty().ifEmpty { "Due Dec 20" }
            val maxMarks = FacultyUiLogic.parsePositiveCount(values["marks"].orEmpty(), max = 500)
            if (maxMarks == null) {
                GlassToast.show(ctx, "Enter valid max marks (1–500)")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid marks"))
            }
            val res = FacultyRepository.createAssignmentRemote(classroomId, title, due, maxMarks)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                refreshMeta()
                renderContent()
                GlassToast.show(requireContext(), "Assignment created & students notified")
            }.onFailure { err ->
                val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to create assignment" }
                    ?: "Failed to create assignment"
                GlassToast.show(requireContext(), errMsg)
            }
            res
        }
    }

    private fun showGradeSheet(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Grade $studentName",
            subtitle = "Score must be between 0 and 100.",
            confirmLabel = "Save Grade",
            loadingLabel = "Saving...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "grade",
                    label = "Marks (0–100)",
                    hint = "Enter score 0 to 100",
                    initialValue = currentGrade?.toString().orEmpty(),
                    inputType = InputType.TYPE_CLASS_NUMBER
                ),
                FacultyUiHelpers.ModalField.Text(
                    key = "feedback",
                    label = "Feedback",
                    hint = "Constructive feedback for student",
                    initialValue = currentFeedback
                )
            )
        ) { values ->
            val grade = FacultyUiLogic.parseScoreInRange(values["grade"].orEmpty(), 100)
            if (grade == null) {
                GlassToast.show(ctx, "Enter a valid grade between 0 and 100")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid grade"))
            }
            val feedback = values["feedback"].orEmpty()
            val res = FacultyRepository.gradeSubmissionRemote(subId, grade, feedback)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                renderContent()
                GlassToast.show(requireContext(), "Saved grade $grade/100")
            }.onFailure { err ->
                val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to save grade" }
                    ?: "Failed to save grade"
                GlassToast.show(requireContext(), errMsg)
            }
            res
        }
    }

    private fun showAddStudentSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Enroll Student",
            subtitle = "Adds student directly to roster & updates headcount.",
            confirmLabel = "Enroll",
            loadingLabel = "Inviting...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("name", "Student Name", "e.g., Kavya Menon"),
                FacultyUiHelpers.ModalField.Text("roll", "Roll Number", "e.g., 22CS041"),
                FacultyUiHelpers.ModalField.Text("email", "Email", "student@edusync.edu", "", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            )
        ) { values ->
            val name = values["name"].orEmpty()
            if (name.isEmpty()) {
                GlassToast.show(ctx, "Enter student name")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty name"))
            }
            val roll = values["roll"].orEmpty().ifEmpty { "22CS099" }
            val email = values["email"].orEmpty().ifEmpty { "student@edusync.edu" }
            if (!email.contains('@') || !email.contains('.')) {
                GlassToast.show(ctx, "Enter a valid email address")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid email"))
            }
            val res = FacultyRepository.inviteStudentRemote(classroomId, name, email, roll)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                refreshMeta()
                renderContent()
                GlassToast.show(requireContext(), "Invite & notification sent to $email")
            }.onFailure { err ->
                val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to invite student" }
                    ?: "Failed to invite student"
                GlassToast.show(requireContext(), errMsg)
            }
            res
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "classroom_id"
        fun newInstance(classroomId: String) = FacultyClassroomDetailFragment().apply {
            arguments = Bundle().apply { putString(ARG_ID, classroomId) }
        }
    }
}
