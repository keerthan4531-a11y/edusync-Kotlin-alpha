package com.edusync.feature.faculty.classrooms

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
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
import com.edusync.core.data.remote.ClassroomMgmtRemoteApi
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.FacultyRemoteApi
import com.edusync.core.data.remote.ParsedAttachment
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ActionLoadingHelper
import com.edusync.core.designsystem.UIengine.AnnouncementStreamHelper
import com.edusync.core.designsystem.UIengine.AttachmentOpener
import com.edusync.core.designsystem.UIengine.ClassroomBubbleHelper
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ClassroomAnnouncement
import com.edusync.core.model.ClassroomAssignment
import com.edusync.core.model.ClassroomMaterialItem
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.PendingClassroomInvite
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyClassroomDetailBinding
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class FacultyClassroomDetailFragment : Fragment() {

    private var _binding: FragmentFacultyClassroomDetailBinding? = null
    private val binding get() = _binding!!

    private var classroomId: String = ""
    private var selectedTab: Int = 0 // 0=Stream, 1=Work, 2=Grades, 3=People
    private var workSubTab: Int = 0 // 0=Assignments, 1=Materials
    private var gradesFilter: Int = 0 // 0=All, 1=Pending, 2=Graded
    private var materialsCache: List<ClassroomMaterialItem> = emptyList()
    private var pendingInvitesCache: List<PendingClassroomInvite> = emptyList()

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
            refreshAuxiliaryData()
            renderContent()
        }
        binding.tvClassMeta.setOnClickListener {
            val code = FacultyRepository.getClassroom(classroomId)?.code.orEmpty()
            if (code.isNotBlank()) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("EduSync Join Code", code))
                GlassToast.show(ctx, "Copied join code: $code")
            }
        }
        binding.btnClassMenu.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showClassroomOverflowMenu()
        }
        refreshMeta()
        renderTabs()
        renderContent()
        refreshAuxiliaryData()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (eventType == "ANNOUNCEMENT_UPDATED" || eventType == "ANNOUNCEMENT_REPLY" || eventType == "ANNOUNCEMENT_NEW") {
                            refreshAnnouncementsFromServer()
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
            refreshAuxiliaryData()
        }
    }

    private fun refreshAuxiliaryData() {
        if (!EduSyncApiClient.hasToken()) return
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.fetchMaterials(classroomId, asFaculty = true).onSuccess { list ->
                materialsCache = list
                if (_binding != null && selectedTab == 1 && workSubTab == 1) renderContent()
            }
            ClassroomMgmtRemoteApi.fetchClassroomInvites(classroomId).onSuccess { list ->
                pendingInvitesCache = list
                if (_binding != null && selectedTab == 3) renderContent()
            }
        }
    }

    private fun refreshAnnouncementsFromServer() {
        if (!EduSyncApiClient.hasToken()) return
        viewLifecycleOwner.lifecycleScope.launch {
            FacultyRemoteApi.fetchFacultyAnnouncements(classroomId).onSuccess { list ->
                list.forEach { FacultyRepository.replaceAnnouncement(it) }
                if (_binding != null && selectedTab == 0) renderContent()
            }
        }
    }

    private fun refreshMeta() {
        val cls = FacultyRepository.getClassroom(classroomId)
        binding.tvClassName.text = cls?.name ?: "Classroom"
        val dept = cls?.department?.ifBlank { cls.subject }.orEmpty()
        val sem = cls?.semester.orEmpty()
        val code = cls?.code ?: "-"
        binding.tvClassMeta.text = listOfNotNull(
            "Code: $code",
            dept.takeIf { it.isNotBlank() },
            sem.takeIf { it.isNotBlank() }
        ).joinToString("  •  ")
    }

    private fun renderTabs() {
        val ctx = requireContext()
        val dp: (Int) -> Int = { FacultyUiHelpers.dp(ctx, it) }
        binding.tabContainer.removeAllViews()
        val tabs = listOf("Stream", "Work", "Grades", "People")
        tabs.forEachIndexed { idx, label ->
            val selected = idx == selectedTab
            val tab = TextView(ctx).apply {
                text = label
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < tabs.lastIndex) marginEnd = dp(6)
                }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    selectedTab = idx
                    renderTabs()
                    if (idx == 2) {
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching { FacultyRepository.syncFromBackend(force = true) }
                        }
                    }
                    renderContent()
                }
            }
            ThemeManager.applySelectableTab(tab, selected = selected)
            binding.tabContainer.addView(tab)
        }
    }

    private fun showClassroomOverflowMenu() {
        val cls = FacultyRepository.getClassroom(classroomId) ?: return
        val archiveLabel = if (cls.archived) "Restore Class" else "Archive Class"
        val options = listOf(
            "Post Announcement",
            "Create Assignment",
            "Upload Material",
            "Invite Student",
            "Copy Join Code",
            "Share Join Code",
            "Edit Class Details",
            "Regenerate Join Code",
            "Export Grades (CSV)",
            archiveLabel,
            "Delete Class"
        )
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = cls.name,
            subtitle = "Code: ${cls.code}",
            options = options
        ) { idx, _ ->
            if (!isAdded || _binding == null) return@show
            when (idx) {
                0 -> showAnnouncementSheet()
                1 -> showCreateAssignmentSheet()
                2 -> showAddMaterialSheet()
                3 -> showAddStudentSheet()
                4 -> copyJoinCode(cls.code)
                5 -> shareJoinCode(cls)
                6 -> showEditClassSheet(cls)
                7 -> regenerateCode(cls)
                8 -> exportGradesCsv()
                9 -> toggleArchive(cls)
                10 -> showDeleteConfirmSheet(cls)
            }
        }
    }

    private fun copyJoinCode(code: String) {
        val ctx = requireContext()
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("EduSync Join Code", code))
        GlassToast.show(ctx, "Copied join code: $code")
    }

    private fun shareJoinCode(cls: FacultyClassroom) {
        val text = "Join my EduSync classroom:\n${cls.name}\nJoin Code: ${cls.code}"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share Join Code"))
    }

    private fun showEditClassSheet(cls: FacultyClassroom) {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Edit Class Details",
            subtitle = "Course Code: ${cls.code}",
            confirmLabel = "Save Changes",
            loadingLabel = "Saving...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("name", "Classroom Name", "e.g., AI&DS", cls.name),
                FacultyUiHelpers.ModalField.Text("dept", "Department Name", "e.g., AI&DS, CSE", cls.department.ifBlank { cls.subject }),
                FacultyUiHelpers.ModalField.Text("semester", "Semester", "e.g., Semester 5", cls.semester),
                FacultyUiHelpers.ModalField.Text("desc", "Description (optional)", "Short course overview", cls.description)
            )
        ) { values ->
            val name = values["name"].orEmpty()
            val dept = values["dept"].orEmpty()
            val sem = values["semester"].orEmpty()
            val desc = values["desc"].orEmpty()
            if (name.length < 2 || dept.isBlank()) {
                GlassToast.show(ctx, "Enter class name and department")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid input"))
            }
            if (!EduSyncApiClient.hasToken()) {
                FacultyRepository.replaceClassroom(cls.copy(name = name, subject = dept, department = dept, semester = sem, description = desc))
                refreshMeta()
                GlassToast.show(ctx, "Class updated")
                return@showAsyncFormSheet Result.success(Unit)
            }
            val res = ClassroomMgmtRemoteApi.updateClassroom(
                classroomId = cls.id,
                name = name,
                subject = dept,
                department = dept,
                semester = sem,
                description = desc
            )
            res.onSuccess { updated ->
                FacultyRepository.replaceClassroom(updated)
                if (_binding != null && isAdded) {
                    refreshMeta()
                    GlassToast.show(requireContext(), "Class updated")
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Update failed")
            }
            res.map { }
        }
    }

    private fun regenerateCode(cls: FacultyClassroom) {
        if (!EduSyncApiClient.hasToken()) {
            GlassToast.show(requireContext(), "Sign in to regenerate join code")
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.regenerateCode(cls.id).onSuccess { updated ->
                FacultyRepository.replaceClassroom(updated)
                if (_binding != null && isAdded) {
                    refreshMeta()
                    GlassToast.show(requireContext(), "New join code: ${updated.code}")
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to regenerate code")
            }
        }
    }

    private fun toggleArchive(cls: FacultyClassroom) {
        val target = !cls.archived
        if (!EduSyncApiClient.hasToken()) {
            FacultyRepository.replaceClassroom(cls.copy(archived = target))
            refreshMeta()
            GlassToast.show(requireContext(), if (target) "Class archived" else "Class restored")
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.updateClassroom(classroomId = cls.id, archived = target).onSuccess { updated ->
                FacultyRepository.replaceClassroom(updated)
                if (_binding != null && isAdded) {
                    refreshMeta()
                    GlassToast.show(requireContext(), if (target) "Class archived" else "Class restored")
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Action failed")
            }
        }
    }

    private fun showDeleteConfirmSheet(cls: FacultyClassroom) {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Delete ${cls.name}?",
            subtitle = "This permanently removes announcements, assignments & submissions. Type ${cls.code} to confirm.",
            confirmLabel = "Delete Permanently",
            loadingLabel = "Deleting...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("confirm", "Type join code (${cls.code})", cls.code)
            )
        ) { values ->
            val typed = values["confirm"].orEmpty().trim().uppercase()
            if (typed != cls.code.uppercase()) {
                GlassToast.show(ctx, "Join code does not match")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Code mismatch"))
            }
            if (!EduSyncApiClient.hasToken()) {
                FacultyRepository.removeClassroomLocal(cls.id)
                GlassToast.show(ctx, "Classroom deleted")
                if (isAdded) parentFragmentManager.popBackStack()
                return@showAsyncFormSheet Result.success(Unit)
            }
            val res = ClassroomMgmtRemoteApi.deleteClassroom(cls.id)
            res.onSuccess {
                FacultyRepository.removeClassroomLocal(cls.id)
                if (isAdded) {
                    GlassToast.show(requireContext(), "Classroom deleted")
                    parentFragmentManager.popBackStack()
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Delete failed")
            }
            res
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.contentContainer.removeAllViews()
        when (selectedTab) {
            0 -> renderStream(ctx)
            1 -> renderWork(ctx)
            2 -> renderGrades(ctx)
            else -> renderPeople(ctx)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.contentContainer)
    }

    /**
     * Google Classroom–style Announcements Stream ONLY:
     * Faculty posts announcements; both faculty & students react and comment on each announcement.
     */
    private fun renderStream(ctx: Context) {
        val myUserId = SessionRepository.session.value?.id.orEmpty()
        val posts = FacultyRepository.announcementsFor(classroomId)
            .sortedWith(compareByDescending<ClassroomAnnouncement> { it.pinned }.thenByDescending { it.timestamp })

        FacultyUiHelpers.updateEmptyState(
            binding.emptyStateView,
            posts.isEmpty(),
            badge = "ANNOUNCEMENTS",
            title = "No Announcements Yet",
            subtitle = "Share updates, reminders, or notes. Students can react and reply directly under each announcement.",
            actionLabel = "+ Post Announcement"
        ) { showAnnouncementSheet() }

        posts.forEach { post ->
            val cardData = AnnouncementStreamHelper.AnnouncementCardData(
                id = post.id,
                authorName = post.author,
                timestamp = post.timestamp,
                message = post.message,
                pinned = post.pinned,
                attachmentLabel = post.attachmentTag.takeIf { it.isNotBlank() },
                reactions = post.reactions.map {
                    AnnouncementStreamHelper.ReactionUi(
                        emoji = it.emoji,
                        count = it.userIds.size,
                        reactedByMe = myUserId.isNotBlank() && it.userIds.contains(myUserId)
                    )
                },
                replies = post.replies.map {
                    AnnouncementStreamHelper.ReplyUi(
                        authorName = it.authorName,
                        authorRole = it.authorRole,
                        content = it.content,
                        createdAt = it.createdAt
                    )
                }
            )
            AnnouncementStreamHelper.addAnnouncementCard(
                container = binding.contentContainer,
                ctx = ctx,
                data = cardData,
                onReact = { emoji ->
                    if (!EduSyncApiClient.hasToken()) {
                        GlassToast.show(ctx, "Sign in to react")
                        return@addAnnouncementCard
                    }
                    viewLifecycleOwner.lifecycleScope.launch {
                        ClassroomMgmtRemoteApi.reactAnnouncement(post.id, emoji).onSuccess { updated ->
                            FacultyRepository.replaceAnnouncement(updated)
                            if (_binding != null && selectedTab == 0) renderContent()
                        }.onFailure { err ->
                            if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed")
                        }
                    }
                },
                onReplySubmit = { content, done ->
                    if (!EduSyncApiClient.hasToken()) {
                        GlassToast.show(ctx, "Sign in to reply")
                        done(false)
                        return@addAnnouncementCard
                    }
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = ClassroomMgmtRemoteApi.replyAnnouncement(post.id, content)
                        if (_binding == null || !isAdded) return@launch
                        res.onSuccess { updated ->
                            done(true)
                            FacultyRepository.replaceAnnouncement(updated)
                            renderContent()
                        }.onFailure { err ->
                            done(false)
                            GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Reply failed")
                        }
                    }
                },
                onLongPressMenu = { showAnnouncementOptions(post) }
            )
        }
    }

    private fun showAnnouncementOptions(post: ClassroomAnnouncement) {
        val pinLabel = if (post.pinned) "Unpin Announcement" else "Pin to Top"
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = "Announcement Options",
            options = listOf(pinLabel, "Edit Announcement", "Delete Announcement"),
            selectedIndex = -1
        ) { idx, _ ->
            when (idx) {
                0 -> togglePinAnnouncement(post)
                1 -> showEditAnnouncementSheet(post)
                2 -> deleteAnnouncement(post)
            }
        }
    }

    private fun togglePinAnnouncement(post: ClassroomAnnouncement) {
        val next = !post.pinned
        if (!EduSyncApiClient.hasToken()) {
            FacultyRepository.replaceAnnouncement(post.copy(pinned = next))
            renderContent()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.updateAnnouncement(post.id, pinned = next).onSuccess { updated ->
                FacultyRepository.replaceAnnouncement(updated)
                if (_binding != null && isAdded) {
                    renderContent()
                    GlassToast.show(requireContext(), if (next) "Pinned to top" else "Unpinned")
                }
            }
        }
    }

    private fun showEditAnnouncementSheet(post: ClassroomAnnouncement) {
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Edit Announcement",
            subtitle = "Updates message for all enrolled students.",
            confirmLabel = "Save",
            loadingLabel = "Saving...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("message", "Announcement", "Write message...", post.message)
            )
        ) { values ->
            val msg = values["message"].orEmpty().trim()
            if (msg.isEmpty()) {
                GlassToast.show(requireContext(), "Message cannot be empty")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty"))
            }
            if (!EduSyncApiClient.hasToken()) {
                FacultyRepository.replaceAnnouncement(post.copy(message = msg))
                renderContent()
                return@showAsyncFormSheet Result.success(Unit)
            }
            val res = ClassroomMgmtRemoteApi.updateAnnouncement(post.id, message = msg)
            res.onSuccess { updated ->
                FacultyRepository.replaceAnnouncement(updated)
                if (_binding != null && isAdded) renderContent()
            }
            res.map { }
        }
    }

    private fun deleteAnnouncement(post: ClassroomAnnouncement) {
        if (!EduSyncApiClient.hasToken()) {
            FacultyRepository.removeAnnouncementLocal(post.id)
            renderContent()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.deleteAnnouncement(post.id).onSuccess {
                FacultyRepository.removeAnnouncementLocal(post.id)
                if (_binding != null && isAdded) {
                    renderContent()
                    GlassToast.show(requireContext(), "Announcement deleted")
                }
            }
        }
    }

    /**
     * Work Tab: Assignments + Materials sub-toggle.
     */
    private fun renderWork(ctx: Context) {
        val subRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 10) }
        }
        listOf("Assignments", "Materials").forEachIndexed { idx, label ->
            subRow.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = workSubTab == idx) {
                    workSubTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.contentContainer.addView(subRow)

        if (workSubTab == 0) {
            val assignments = FacultyRepository.assignmentsFor(classroomId)
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                assignments.isEmpty(),
                badge = "ASSIGNMENTS",
                title = "No Assignments Posted",
                subtitle = "Create an assignment with a due date to sync directly to students.",
                actionLabel = "+ New Assignment"
            ) { showCreateAssignmentSheet() }

            assignments.forEach { asg ->
                val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                    isLongClickable = true
                    setOnClickListener {
                        selectedTab = 2
                        gradesFilter = 0
                        renderTabs()
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching { FacultyRepository.syncFromBackend(force = true) }
                        }
                        renderContent()
                    }
                    setOnLongClickListener {
                        Haptics.confirm(it)
                        showAssignmentOptions(asg)
                        true
                    }
                }
                card.addView(FacultyUiHelpers.titleText(ctx, asg.title, 15f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Due: ${asg.dueDate}  •  Grade: 0–100  •  ${asg.submissionCount} turned in", 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Tap to view submissions  •  Hold to edit or delete", 4))
                binding.contentContainer.addView(card)
            }
        } else {
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                materialsCache.isEmpty(),
                badge = "MATERIALS",
                title = "No Course Materials",
                subtitle = "Share notes, slides, PDFs, or reference links with enrolled students.",
                actionLabel = "+ Add Material"
            ) { showAddMaterialSheet() }

            materialsCache.forEach { mat ->
                val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                    isLongClickable = true
                    setOnClickListener { openMaterial(mat) }
                    setOnLongClickListener {
                        Haptics.confirm(it)
                        showDeleteMaterialSheet(mat)
                        true
                    }
                }
                card.addView(ClassroomBubbleHelper.createStatusBadge(ctx, mat.kind.uppercase()))
                card.addView(FacultyUiHelpers.titleText(ctx, mat.title, 15f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, mat.urlOrContent, 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Added ${mat.createdAt}  •  Hold to delete", 2))
                binding.contentContainer.addView(card)
            }
        }
    }

    private fun openMaterial(mat: ClassroomMaterialItem) {
        val url = mat.urlOrContent.trim()
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                .onFailure { GlassToast.show(requireContext(), "No browser available to open link") }
        } else {
            GlassToast.show(requireContext(), url.take(120))
        }
    }

    private fun showAssignmentOptions(asg: ClassroomAssignment) {
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = asg.title,
            options = listOf("Edit Assignment", "Delete Assignment"),
            selectedIndex = -1
        ) { idx, _ ->
            if (idx == 0) showEditAssignmentSheet(asg) else deleteAssignment(asg)
        }
    }

    private fun showEditAssignmentSheet(asg: ClassroomAssignment) {
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Edit Assignment",
            subtitle = "Grades remain strictly 0–100.",
            confirmLabel = "Save",
            loadingLabel = "Saving...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("title", "Title", "Assignment title", asg.title),
                FacultyUiHelpers.ModalField.Text("due", "Due Date", "YYYY-MM-DD", asg.dueDate)
            )
        ) { values ->
            val title = values["title"].orEmpty()
            val due = values["due"].orEmpty().ifBlank { asg.dueDate }
            if (title.isBlank()) {
                GlassToast.show(requireContext(), "Enter assignment title")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty title"))
            }
            val res = ClassroomMgmtRemoteApi.updateAssignment(asg.id, title, title, due)
            res.onSuccess {
                viewLifecycleOwner.lifecycleScope.launch { runCatching { FacultyRepository.syncFromBackend() } }
                if (isAdded) GlassToast.show(requireContext(), "Assignment updated")
            }
            res
        }
    }

    private fun deleteAssignment(asg: ClassroomAssignment) {
        if (!EduSyncApiClient.hasToken()) {
            FacultyRepository.removeAssignmentLocal(asg.id)
            renderContent()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.deleteAssignment(asg.id).onSuccess {
                FacultyRepository.removeAssignmentLocal(asg.id)
                if (_binding != null && isAdded) {
                    renderContent()
                    GlassToast.show(requireContext(), "Assignment deleted")
                }
            }
        }
    }

    private fun showAddMaterialSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Add Course Material",
            subtitle = "Visible immediately to all enrolled students.",
            confirmLabel = "Add",
            loadingLabel = "Adding...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("title", "Material Title", "e.g., Unit 3 Slides PDF"),
                FacultyUiHelpers.ModalField.Text("kind", "Type (LINK / PDF / NOTES)", "LINK", "LINK"),
                FacultyUiHelpers.ModalField.Text("url", "Link or Note Content", "https://... or summary notes")
            )
        ) { values ->
            val title = values["title"].orEmpty()
            val kind = values["kind"].orEmpty().ifBlank { "LINK" }
            val url = values["url"].orEmpty()
            if (title.isBlank() || url.isBlank()) {
                GlassToast.show(ctx, "Enter title and link/content")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty fields"))
            }
            val res = ClassroomMgmtRemoteApi.addMaterial(classroomId, title, kind, url)
            res.onSuccess { mat ->
                materialsCache = listOf(mat) + materialsCache
                if (_binding != null && isAdded) {
                    renderContent()
                    GlassToast.show(requireContext(), "Material added")
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed")
            }
            res.map { }
        }
    }

    private fun showDeleteMaterialSheet(mat: ClassroomMaterialItem) {
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = mat.title,
            options = listOf("Open Material", "Delete Material"),
            selectedIndex = -1
        ) { idx, _ ->
            if (idx == 0) {
                openMaterial(mat)
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    ClassroomMgmtRemoteApi.deleteMaterial(mat.id).onSuccess {
                        materialsCache = materialsCache.filterNot { it.id == mat.id }
                        if (_binding != null && isAdded) {
                            renderContent()
                            GlassToast.show(requireContext(), "Material deleted")
                        }
                    }
                }
            }
        }
    }

    /**
     * Grades Tab: STRICTLY 0–100 valid, filter pills, class stats, CSV export, zero-redownload preview.
     */
    private fun renderGrades(ctx: Context) {
        val allSubs = FacultyRepository.submissionsFor(classroomId)
        val filterRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 10) }
        }
        listOf("All", "Pending", "Graded").forEachIndexed { idx, label ->
            filterRow.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = gradesFilter == idx) {
                    gradesFilter = idx
                    renderContent()
                }
            )
        }
        binding.contentContainer.addView(filterRow)

        val gradedScores = allSubs.mapNotNull { it.grade }
        if (allSubs.isNotEmpty()) {
            val avg = if (gradedScores.isNotEmpty()) String.format(Locale.US, "%.1f", gradedScores.average()) else "—"
            val max = gradedScores.maxOrNull()?.toString() ?: "—"
            val pending = allSubs.count { it.grade == null }
            val statsCard = FacultyUiHelpers.createGlassCard(ctx)
            statsCard.addView(FacultyUiHelpers.titleText(ctx, "Grade Summary (0–100 Scale)", 13.5f))
            statsCard.addView(
                FacultyUiHelpers.subtitleText(
                    ctx,
                    "Avg: $avg  •  High: $max  •  Graded: ${gradedScores.size}/${allSubs.size}  •  Pending: $pending",
                    4
                )
            )
            binding.contentContainer.addView(statsCard)
        }

        val subs = when (gradesFilter) {
            1 -> allSubs.filter { it.grade == null }
            2 -> allSubs.filter { it.grade != null }
            else -> allSubs
        }
        FacultyUiHelpers.updateEmptyState(
            binding.emptyStateView,
            subs.isEmpty(),
            badge = "GRADING",
            title = if (gradesFilter == 1) "No Pending Reviews" else "No Submissions Yet",
            subtitle = "All grades are strictly validated on the 0–100 scale.",
            actionLabel = if (gradesFilter != 0) "Show All Grades" else null
        ) {
            gradesFilter = 0
            renderContent()
        }

        subs.forEach { sub ->
            val parsedAtt = AttachmentRemoteApi.parseAttachmentFromContent(sub.submissionContent)
            val cleanNotes = AttachmentRemoteApi.stripAttachmentTag(sub.submissionContent)
            val isGraded = sub.grade != null

            val card = FacultyUiHelpers.createGlassCard(ctx)
            card.addView(
                ClassroomBubbleHelper.createStatusBadge(
                    ctx,
                    if (isGraded) "Graded • ${sub.grade}/100" else "Pending Review",
                    positive = isGraded,
                    pending = !isGraded
                )
            )
            card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14.5f))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "Submitted: ${sub.submittedAt}", 2))

            when (parsedAtt) {
                is ParsedAttachment.RemoteFile -> {
                    val alreadyCached = AttachmentOpener.isCached(ctx, parsedAtt.fileId, parsedAtt.filename)
                    val openHandle = ActionLoadingHelper.createActionPill(
                        ctx = ctx,
                        text = if (alreadyCached) "View Submitted File: ${parsedAtt.filename}  ›" else "View Submitted File: ${parsedAtt.filename}  ↓",
                        primary = false,
                        accentSoft = true,
                        fillWidth = true
                    ) { handle ->
                        val cached = AttachmentOpener.cachedFile(ctx, parsedAtt.fileId, parsedAtt.filename)
                        if (cached.exists() && cached.length() > 0L) {
                            AttachmentOpener.previewCachedFile(parentFragmentManager, cached, parsedAtt.filename, parsedAtt.contentType)
                            return@createActionPill
                        }
                        handle.setLoading(true, "Loading file...")
                        viewLifecycleOwner.lifecycleScope.launch {
                            val dl = AttachmentRemoteApi.downloadAttachment(parsedAtt.fileId, parsedAtt.filename, parsedAtt.contentType)
                            if (_binding == null || !isAdded) return@launch
                            handle.setLoading(false)
                            dl.onSuccess { file ->
                                val saved = AttachmentOpener.saveToCache(requireContext(), parsedAtt.fileId, parsedAtt.filename, file.bytes)
                                handle.setLabel("View Submitted File: ${parsedAtt.filename}  ›")
                                if (saved != null) {
                                    AttachmentOpener.previewCachedFile(parentFragmentManager, saved, parsedAtt.filename, file.contentType)
                                } else {
                                    AttachmentOpener.openDownloadedFile(requireContext(), file.bytes, file.filename, file.contentType)
                                }
                            }.onFailure { err ->
                                GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Could not open attachment")
                            }
                        }
                    }
                    (openHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = FacultyUiHelpers.dp(ctx, 10)
                    card.addView(openHandle.container)
                    // Tapping the card itself also opens the submitted file first so faculty can review before grading.
                    card.setOnClickListener { openHandle.container.performClick() }
                }
                is ParsedAttachment.LegacyNameOnly -> {
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Legacy attachment (name only): ${parsedAtt.filename}", 6))
                }
                null -> Unit
            }
            if (cleanNotes.isNotBlank()) {
                card.addView(TextView(ctx).apply {
                    text = cleanNotes
                    textSize = 13f
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding(
                        FacultyUiHelpers.dp(ctx, 12),
                        FacultyUiHelpers.dp(ctx, 10),
                        FacultyUiHelpers.dp(ctx, 12),
                        FacultyUiHelpers.dp(ctx, 10)
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = FacultyUiHelpers.dp(ctx, 8) }
                })
            }
            if (sub.feedback.isNotEmpty()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 6))
            }
            val gradeHandle = ActionLoadingHelper.createActionPill(
                ctx = ctx,
                text = if (isGraded) "Update Grade (${sub.grade}/100)" else "Grade Submission (0–100)",
                primary = !isGraded,
                fillWidth = true
            ) {
                showGradeSheet(sub.id, sub.studentName, sub.grade, sub.feedback)
            }
            (gradeHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = FacultyUiHelpers.dp(ctx, 10)
            card.addView(gradeHandle.container)
            binding.contentContainer.addView(card)
        }
    }

    private fun exportGradesCsv() {
        val subs = FacultyRepository.submissionsFor(classroomId)
        if (subs.isEmpty()) {
            GlassToast.show(requireContext(), "No submissions to export")
            return
        }
        val clsName = FacultyRepository.getClassroom(classroomId)?.name ?: "Classroom"
        val csv = buildString {
            appendLine("Student,Email,Assignment,Status,Grade (0-100),Feedback,Submitted At")
            subs.forEach { s ->
                val gradeStr = s.grade?.toString() ?: ""
                appendLine("\"${s.studentName}\",\"${s.studentEmail}\",\"${s.assignmentTitle}\",\"${s.status}\",\"$gradeStr\",\"${s.feedback.replace("\"", "'")}\",\"${s.submittedAt}\"")
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "$clsName Grades (0-100)")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(intent, "Export Grades CSV"))
    }

    private fun renderPeople(ctx: Context) {
        val students = FacultyRepository.studentsFor(classroomId)
        if (pendingInvitesCache.isNotEmpty()) {
            binding.contentContainer.addView(FacultyUiHelpers.titleText(ctx, "Pending Invites (${pendingInvitesCache.size})", 13f).apply {
                setPadding(FacultyUiHelpers.dp(ctx, 4), 0, 0, FacultyUiHelpers.dp(ctx, 8))
            })
            pendingInvitesCache.forEach { inv ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(FacultyUiHelpers.titleText(ctx, inv.classroomName, 13.5f))
                col.addView(FacultyUiHelpers.subtitleText(ctx, "Invited ${inv.createdAt}", 2))
                val cancelBtn = ActionLoadingHelper.createActionPill(ctx, "Cancel", primary = false, fillWidth = false) { h ->
                    h.setLoading(true, "...")
                    viewLifecycleOwner.lifecycleScope.launch {
                        ClassroomMgmtRemoteApi.cancelInvite(inv.requestId).onSuccess {
                            pendingInvitesCache = pendingInvitesCache.filterNot { it.requestId == inv.requestId }
                            if (_binding != null && isAdded) renderContent()
                        }.onFailure { h.setLoading(false) }
                    }
                }
                row.addView(col)
                row.addView(cancelBtn.container)
                card.addView(row)
                binding.contentContainer.addView(card)
            }
        }

        FacultyUiHelpers.updateEmptyState(
            binding.emptyStateView,
            students.isEmpty() && pendingInvitesCache.isEmpty(),
            badge = "ROSTER",
            title = "No Enrolled Students",
            subtitle = "Invite students by email or share the classroom join code.",
            actionLabel = "+ Invite Student"
        ) { showAddStudentSheet() }

        students.forEach { st ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                isLongClickable = true
                setOnLongClickListener {
                    Haptics.confirm(it)
                    showStudentOptions(st.id, st.name)
                    true
                }
            }
            card.addView(FacultyUiHelpers.titleText(ctx, "${st.name} (${st.rollNumber})", 14f))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "${st.email}  •  Attendance: ${st.attendancePercent}%", 4))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "Hold to remove from classroom", 2))
            binding.contentContainer.addView(card)
        }
    }

    private fun showStudentOptions(studentId: String, studentName: String) {
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = studentName,
            options = listOf("Remove from Classroom"),
            selectedIndex = -1
        ) { _, _ ->
            viewLifecycleOwner.lifecycleScope.launch {
                val res = if (EduSyncApiClient.hasToken()) {
                    ClassroomMgmtRemoteApi.removeStudent(classroomId, studentId)
                } else Result.success(Unit)
                res.onSuccess {
                    FacultyRepository.removeStudentLocal(classroomId, studentId)
                    if (_binding != null && isAdded) {
                        refreshMeta()
                        renderContent()
                        GlassToast.show(requireContext(), "Removed $studentName")
                    }
                }.onFailure { err ->
                    if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Remove failed")
                }
            }
        }
    }

    private fun showAnnouncementSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Post Announcement",
            subtitle = "Students can react and reply under this post.",
            confirmLabel = "Post",
            loadingLabel = "Posting...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("message", "Announcement", "Write update or deadline reminder...")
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
                refreshAnnouncementsFromServer()
                renderContent()
                GlassToast.show(requireContext(), "Announcement posted")
            }.onFailure { err ->
                GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to post announcement")
            }
            res
        }
    }

    private fun showCreateAssignmentSheet() {
        val ctx = requireContext()
        val cal = Calendar.getInstance()
        DatePickerDialog(ctx, { _, year, month, dayOfMonth ->
            val dueDefault = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
            FacultyUiHelpers.showAsyncFormSheet(
                fragment = this,
                title = "New Assignment",
                subtitle = "Grades are strictly 0–100.",
                confirmLabel = "Create",
                loadingLabel = "Creating...",
                fields = listOf(
                    FacultyUiHelpers.ModalField.Text("title", "Assignment Title", "e.g., Lab 5 Graph Algorithms"),
                    FacultyUiHelpers.ModalField.Text("due", "Due Date", "YYYY-MM-DD", dueDefault)
                )
            ) { values ->
                val title = values["title"].orEmpty()
                if (title.isEmpty()) {
                    GlassToast.show(ctx, "Enter assignment title")
                    return@showAsyncFormSheet Result.failure(IllegalArgumentException("Empty title"))
                }
                val due = values["due"].orEmpty().ifEmpty { dueDefault }
                val res = FacultyRepository.createAssignmentRemote(classroomId, title, due, 100)
                if (!isAdded || _binding == null) return@showAsyncFormSheet res
                res.onSuccess {
                    refreshMeta()
                    renderContent()
                    GlassToast.show(requireContext(), "Assignment created & students notified")
                }.onFailure { err ->
                    GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to create assignment")
                }
                res
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun showGradeSheet(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Grade $studentName",
            subtitle = "Score must be between 0 and 100 only.",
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
                GlassToast.show(ctx, "Grade must be between 0 and 100 only")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid grade"))
            }
            val feedback = values["feedback"].orEmpty()
            val res = FacultyRepository.gradeSubmissionRemote(subId, grade, feedback)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                renderContent()
                GlassToast.show(requireContext(), "Saved grade $grade/100")
            }.onFailure { err ->
                GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to save grade")
            }
            res
        }
    }

    private fun showAddStudentSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Invite Student",
            subtitle = "Sends an invitation & notification to the student.",
            confirmLabel = "Invite",
            loadingLabel = "Inviting...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("name", "Student Name", "e.g., Kavya Menon"),
                FacultyUiHelpers.ModalField.Text("roll", "Roll Number", "e.g., 22CS041"),
                FacultyUiHelpers.ModalField.Text("email", "Email", "student@edusync.edu", "", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            )
        ) { values ->
            val name = values["name"].orEmpty()
            val email = values["email"].orEmpty().trim()
            if (name.isEmpty() || !email.contains('@') || !email.contains('.')) {
                GlassToast.show(ctx, "Enter valid student name & email")
                return@showAsyncFormSheet Result.failure(IllegalArgumentException("Invalid input"))
            }
            val roll = values["roll"].orEmpty().ifEmpty { "22CS099" }
            val res = FacultyRepository.inviteStudentRemote(classroomId, name, email, roll)
            if (!isAdded || _binding == null) return@showAsyncFormSheet res
            res.onSuccess {
                refreshAuxiliaryData()
                refreshMeta()
                renderContent()
                GlassToast.show(requireContext(), "Invite & notification sent to $email")
            }.onFailure { err ->
                GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to invite student")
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
