package com.edusync.feature.student.classrooms

import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.AttachmentRemoteApi
import com.edusync.core.data.remote.ClassroomMgmtRemoteApi
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.ParsedAttachment
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ActionLoadingHelper
import com.edusync.core.designsystem.UIengine.AnnouncementStreamHelper
import com.edusync.core.designsystem.UIengine.AttachmentOpener
import com.edusync.core.designsystem.UIengine.ClassroomBubbleHelper
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AnnouncementItem
import com.edusync.core.model.AssignmentItem
import com.edusync.core.model.ClassroomMaterialItem
import com.edusync.core.model.ClassroomPersonItem
import com.edusync.feature.student.databinding.FragmentClassroomDetailBinding
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class ClassroomDetailFragment : Fragment() {

    private var _binding: FragmentClassroomDetailBinding? = null
    private val binding get() = _binding!!
    private var activeTab = "stream"
    private var workSubTab = 0 // 0=Assignments, 1=Materials
    private var materialsCache: List<ClassroomMaterialItem> = emptyList()
    private var peopleCache: List<ClassroomPersonItem> = emptyList()
    private var currentClassroomId = ""
    private var currentClassroomName = ""
    private var selectedAssignmentId: String? = null
    private val attachedDocs = mutableMapOf<String, String>() // assignmentId -> display name
    private val attachedDocUris = mutableMapOf<String, Uri>() // assignmentId -> real content URI
    private var pendingDocAssignmentId: String? = null
    private var savedListScrollY: Int = 0

    private val assignmentBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (selectedAssignmentId != null) {
                selectedAssignmentId = null
                isEnabled = false
                if (_binding != null) {
                    binding.assignmentDetailSkeleton.root.visibility = View.GONE
                    binding.detailTabContent.visibility = View.VISIBLE
                    binding.tvDetailTitle.text = currentClassroomName
                    binding.tabStream.parent?.let { (it as? View)?.visibility = View.VISIBLE }
                    renderClasswork(currentClassroomId)
                    val restoreY = savedListScrollY
                    binding.scrollClassroomDetail.post {
                        _binding?.scrollClassroomDetail?.scrollTo(0, restoreY)
                    }
                }
            }
        }
    }

    private val docPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val asgId = pendingDocAssignmentId ?: selectedAssignmentId ?: return@registerForActivityResult
        pendingDocAssignmentId = null
        if (uri == null || _binding == null || !isAdded) return@registerForActivityResult
        val fileName = resolveFileName(uri) ?: "Document"
        attachedDocs[asgId] = fileName
        attachedDocUris[asgId] = uri
        if (activeTab == "classwork" && currentClassroomId.isNotBlank()) {
            selectedAssignmentId = asgId
            renderAssignmentDetail(currentClassroomId, asgId)
        }
        GlassToast.show(requireContext(), "Attached: $fileName")
    }

    private fun resolveFileName(uri: Uri): String? {
        val resolver = context?.contentResolver ?: return null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentClassroomDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_ACTIVE_TAB, activeTab)
        outState.putString(STATE_SELECTED_ASG, selectedAssignmentId)
        outState.putString(STATE_PENDING_DOC_ASG, pendingDocAssignmentId)
        val keys = ArrayList(attachedDocs.keys)
        val vals = ArrayList(attachedDocs.values)
        outState.putStringArrayList(STATE_DOC_KEYS, keys)
        outState.putStringArrayList(STATE_DOC_VALS, vals)
        val uriKeys = ArrayList(attachedDocUris.keys)
        val uriVals = ArrayList(attachedDocUris.values.map { it.toString() })
        outState.putStringArrayList("state_uri_keys", uriKeys)
        outState.putStringArrayList("state_uri_vals", uriVals)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val classroomId = arguments?.getString(ARG_ID).orEmpty()
        currentClassroomId = classroomId
        val classroomName = arguments?.getString(ARG_NAME).orEmpty()
        currentClassroomName = classroomName

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getString(STATE_ACTIVE_TAB) ?: "stream"
            selectedAssignmentId = savedInstanceState.getString(STATE_SELECTED_ASG)
            pendingDocAssignmentId = savedInstanceState.getString(STATE_PENDING_DOC_ASG)
            val keys = savedInstanceState.getStringArrayList(STATE_DOC_KEYS).orEmpty()
            val vals = savedInstanceState.getStringArrayList(STATE_DOC_VALS).orEmpty()
            keys.zip(vals).forEach { (k, v) -> attachedDocs[k] = v }
            val uriKeys = savedInstanceState.getStringArrayList("state_uri_keys").orEmpty()
            val uriVals = savedInstanceState.getStringArrayList("state_uri_vals").orEmpty()
            uriKeys.zip(uriVals).forEach { (k, v) -> runCatching { attachedDocUris[k] = Uri.parse(v) } }
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, assignmentBackCallback)

        binding.tvDetailTitle.text = classroomName
        binding.btnBackClassrooms.visibility = View.GONE

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollClassroomDetail,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )
        binding.ptrClassroomDetail.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { ClassroomRepository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    val asgId = selectedAssignmentId
                    if (asgId != null) {
                        renderAssignmentDetail(classroomId, asgId)
                    } else {
                        selectTab(activeTab, classroomId)
                    }
                    binding.ptrClassroomDetail.finishRefreshing()
                }
            }
        }

        binding.tabStream.setOnClickListener { selectTab("stream", classroomId) }
        binding.tabClasswork.setOnClickListener { selectTab("classwork", classroomId) }
        binding.tabGrades.setOnClickListener { selectTab("grades", classroomId) }
        binding.tabPeople.setOnClickListener { selectTab("people", classroomId) }

        val restoredAsgId = selectedAssignmentId
        if (activeTab == "classwork" && !restoredAsgId.isNullOrBlank()) {
            renderAssignmentDetail(classroomId, restoredAsgId)
        } else {
            selectTab(activeTab, classroomId)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (eventType == "ANNOUNCEMENT_UPDATED" || eventType == "ANNOUNCEMENT_REPLY" || eventType == "ANNOUNCEMENT_NEW") {
                            runCatching { ClassroomRepository.syncFromBackend() }
                        }
                    }
                }
                launch {
                    ClassroomRepository.announcements.drop(1).collect {
                        if (activeTab == "stream" && selectedAssignmentId == null) renderStream(classroomId)
                    }
                }
                launch {
                    ClassroomRepository.assignments.drop(1).collect {
                        if (activeTab == "classwork") {
                            val openAsg = selectedAssignmentId
                            if (openAsg != null) {
                                renderAssignmentDetail(classroomId, openAsg)
                            } else {
                                renderClasswork(classroomId)
                            }
                        }
                    }
                }
                launch {
                    ClassroomRepository.classrooms.drop(1).collect {
                        if (activeTab == "people" && selectedAssignmentId == null) renderPeople(classroomId)
                    }
                }
            }
        }
    }

    private fun selectTab(tab: String, classroomId: String) {
        activeTab = tab
        selectedAssignmentId = null
        assignmentBackCallback.isEnabled = false
        binding.tvDetailTitle.text = currentClassroomName
        binding.tabStream.parent?.let { (it as? View)?.visibility = View.VISIBLE }
        binding.assignmentDetailSkeleton.root.visibility = View.GONE
        binding.detailTabContent.visibility = View.VISIBLE

        listOf(
            binding.tabStream to "stream",
            binding.tabClasswork to "classwork",
            binding.tabGrades to "grades",
            binding.tabPeople to "people"
        ).forEach { (view, key) ->
            ThemeManager.applySelectableTab(view, selected = key == tab)
        }

        when (tab) {
            "stream" -> renderStream(classroomId)
            "classwork" -> renderWork(classroomId)
            "grades" -> renderMyGrades(classroomId)
            "people" -> renderPeople(classroomId)
        }
    }

    private fun styleDynamicContent() {
        val b = _binding ?: return
        b.detailTabContent.post {
            if (_binding != null && isAdded) {
                ThemeManager.reapplyAppearance(b.detailTabContent)
            }
        }
    }

    private fun renderStream(classroomId: String) {
        val ctx = requireContext()
        val myUserId = SessionRepository.session.value?.id.orEmpty()
        binding.detailTabContent.removeAllViews()
        val items = ClassroomRepository.announcements.value
            .filter { it.classroomId == classroomId }
            .sortedWith(compareByDescending<AnnouncementItem> { it.pinned }.thenByDescending { it.createdAt })

        if (items.isEmpty()) {
            binding.emptyStateClassroomDetail.configure(
                badge = "ANNOUNCEMENTS",
                title = "No Announcements Yet",
                subtitle = "Faculty updates appear here. You can react and reply directly under each announcement."
            )
            binding.emptyStateClassroomDetail.setEmptyVisible(true)
            return
        }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)

        items.forEach { item ->
            val cardData = AnnouncementStreamHelper.AnnouncementCardData(
                id = item.id,
                authorName = item.authorName.ifBlank { "Faculty" },
                timestamp = item.createdAt,
                message = item.content,
                pinned = item.pinned,
                attachmentLabel = item.attachmentTag.takeIf { it.isNotBlank() },
                reactions = item.reactions.map {
                    AnnouncementStreamHelper.ReactionUi(
                        emoji = it.emoji,
                        count = it.userIds.size,
                        reactedByMe = myUserId.isNotBlank() && it.userIds.contains(myUserId)
                    )
                },
                replies = item.replies.map {
                    AnnouncementStreamHelper.ReplyUi(
                        authorName = it.authorName,
                        authorRole = it.authorRole,
                        content = it.content,
                        createdAt = it.createdAt
                    )
                }
            )
            AnnouncementStreamHelper.addAnnouncementCard(
                container = binding.detailTabContent,
                ctx = ctx,
                data = cardData,
                onReact = { emoji ->
                    if (!EduSyncApiClient.hasToken()) {
                        GlassToast.show(ctx, "Sign in to react")
                        return@addAnnouncementCard
                    }
                    viewLifecycleOwner.lifecycleScope.launch {
                        ClassroomMgmtRemoteApi.reactAnnouncement(item.id, emoji).onSuccess { updated ->
                            ClassroomRepository.replaceAnnouncement(
                                item.copy(
                                    pinned = updated.pinned,
                                    reactions = updated.reactions,
                                    replies = updated.replies
                                )
                            )
                            if (_binding != null && activeTab == "stream") renderStream(classroomId)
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
                        val res = ClassroomMgmtRemoteApi.replyAnnouncement(item.id, content)
                        if (_binding == null || !isAdded) return@launch
                        res.onSuccess { updated ->
                            done(true)
                            ClassroomRepository.replaceAnnouncement(
                                item.copy(
                                    pinned = updated.pinned,
                                    reactions = updated.reactions,
                                    replies = updated.replies
                                )
                            )
                            renderStream(classroomId)
                        }.onFailure { err ->
                            done(false)
                            GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Reply failed")
                        }
                    }
                }
            )
        }
        styleDynamicContent()
    }

    private fun renderWork(classroomId: String) {
        val ctx = requireContext()
        val dp: (Int) -> Int = { (it * resources.displayMetrics.density).toInt() }
        binding.detailTabContent.removeAllViews()
        val subRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        listOf("Assignments", "Materials").forEachIndexed { idx, label ->
            val pill = TextView(ctx).apply {
                text = label
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(dp(14), dp(7), dp(14), dp(7))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    workSubTab = idx
                    renderWork(classroomId)
                }
            }
            ThemeManager.applySelectableTab(pill, selected = workSubTab == idx)
            subRow.addView(pill)
        }
        binding.detailTabContent.addView(subRow)

        if (workSubTab == 0) {
            renderClassworkContentOnly(classroomId)
        } else {
            renderMaterials(classroomId)
        }
    }

    private fun renderMaterials(classroomId: String) {
        val ctx = requireContext()
        val dp: (Int) -> Int = { (it * resources.displayMetrics.density).toInt() }
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        if (EduSyncApiClient.hasToken() && materialsCache.none { it.classroomId == classroomId }) {
            viewLifecycleOwner.lifecycleScope.launch {
                ClassroomMgmtRemoteApi.fetchMaterials(classroomId).onSuccess { list ->
                    materialsCache = list
                    if (_binding != null && activeTab == "classwork" && workSubTab == 1) {
                        renderWork(classroomId)
                    }
                }
            }
        }
        val items = materialsCache.filter { it.classroomId == classroomId }
        if (items.isEmpty()) {
            binding.emptyStateClassroomDetail.configure(
                badge = "MATERIALS",
                title = "No Materials Yet",
                subtitle = "Slides, PDFs, notes, and links shared by faculty will appear here."
            )
            binding.emptyStateClassroomDetail.setEmptyVisible(true)
            return
        }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)
        items.forEach { mat ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    val url = mat.urlOrContent.trim()
                    if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                        runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) }
                            .onFailure { GlassToast.show(ctx, "No browser available") }
                    } else {
                        GlassToast.show(ctx, url.take(120))
                    }
                }
            }
            card.addView(ClassroomBubbleHelper.createStatusBadge(ctx, mat.kind.uppercase()))
            card.addView(TextView(ctx).apply {
                text = mat.title
                textSize = 15f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                setPadding(0, dp(6), 0, dp(2))
            })
            card.addView(TextView(ctx).apply {
                text = mat.urlOrContent
                textSize = 12.5f
                setTextColor(secondary)
            })
            binding.detailTabContent.addView(card)
        }
        styleDynamicContent()
    }

    private fun renderMyGrades(classroomId: String) {
        val ctx = requireContext()
        val dp: (Int) -> Int = { (it * resources.displayMetrics.density).toInt() }
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val positive = ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
        binding.detailTabContent.removeAllViews()

        val items = ClassroomRepository.assignments.value.filter { it.classroomId == classroomId }
        val gradedScores = items.mapNotNull { it.submission?.grade }
        if (items.isEmpty()) {
            binding.emptyStateClassroomDetail.configure(
                badge = "GRADES",
                title = "No Grades Yet",
                subtitle = "Your graded coursework scores (0–100 scale) will appear here."
            )
            binding.emptyStateClassroomDetail.setEmptyVisible(true)
            return
        }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)

        val avgStr = if (gradedScores.isNotEmpty()) String.format(java.util.Locale.US, "%.1f%%", gradedScores.average()) else "Pending"
        val summaryCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        summaryCard.addView(TextView(ctx).apply {
            text = "My Overall Average: $avgStr"
            textSize = 15.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(onSurface)
        })
        summaryCard.addView(TextView(ctx).apply {
            text = "${gradedScores.size} of ${items.size} assignments graded  •  Scale: 0–100"
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(3), 0, 0)
        })
        binding.detailTabContent.addView(summaryCard)

        items.forEach { asg ->
            val sub = asg.submission
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(ctx).apply {
                text = asg.title
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val gradeLabel = when {
                sub?.grade != null -> "${sub.grade}/100"
                sub != null -> "Pending"
                else -> "Not submitted"
            }
            top.addView(TextView(ctx).apply {
                text = gradeLabel
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (sub?.grade != null) positive else accent)
            })
            card.addView(top)
            if (!sub?.feedback.isNullOrBlank()) {
                card.addView(TextView(ctx).apply {
                    text = "Feedback: ${sub?.feedback}"
                    textSize = 12f
                    setTextColor(secondary)
                    setPadding(0, dp(4), 0, 0)
                })
            }
            binding.detailTabContent.addView(card)
        }
        styleDynamicContent()
    }

    /** Compact clickable Google Classroom-style assignment list (tap card to open detail page). */
    private fun renderClasswork(classroomId: String) {
        renderWork(classroomId)
    }

    private fun renderClassworkContentOnly(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val dp: (Int) -> Int = { (it * density).toInt() }

        val items = ClassroomRepository.assignments.value.filter { it.classroomId == classroomId }
        if (items.isEmpty()) {
            binding.emptyStateClassroomDetail.configure(
                badge = "CLASSWORK",
                title = "No Assignments Yet",
                subtitle = "Published coursework and tasks for this classroom will show up here."
            )
            binding.emptyStateClassroomDetail.setEmptyVisible(true)
            return
        }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)

        items.forEach { asg ->
            val sub = asg.submission
            val (statusLabel, statusColor) = when {
                sub == null -> "Assigned  ›" to accent
                sub.grade != null -> "Graded ${sub.grade}/${asg.maxPoints}" to ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
                else -> "Turned in" to ContextCompat.getColor(ctx, DesignR.color.stage_3_color)
            }

            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(18), dp(16), dp(18), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    savedListScrollY = binding.scrollClassroomDetail.scrollY
                    selectedAssignmentId = asg.id
                    binding.scrollClassroomDetail.scrollTo(0, 0)
                    renderAssignmentDetail(classroomId, asg.id)
                }
            }
            val leftCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(10)
                }
            }
            leftCol.addView(TextView(ctx).apply {
                text = asg.title
                textSize = 15.5f
                letterSpacing = -0.015f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            leftCol.addView(TextView(ctx).apply {
                text = "${asg.dueDate}  •  ${asg.maxPoints} pts  •  +${asg.xpReward} XP"
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, dp(3), 0, 0)
            })

            val statusText = TextView(ctx).apply {
                text = statusLabel
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(statusColor)
            }

            card.addView(leftCol)
            card.addView(statusText)
            binding.detailTabContent.addView(card)
        }
        styleDynamicContent()
    }

    /** Full-screen Google Classroom-style Assignment Detail & Submission view (uses phone back). */
    private fun renderAssignmentDetail(classroomId: String, assignmentId: String) {
        val ctx = context ?: return
        val asg: AssignmentItem = ClassroomRepository.assignments.value.find { it.id == assignmentId }
            ?: run {
                if (ClassroomRepository.assignments.value.isEmpty() && EduSyncApiClient.hasToken()) {
                    assignmentBackCallback.isEnabled = true
                    binding.tabStream.parent?.let { (it as? View)?.visibility = View.GONE }
                    binding.emptyStateClassroomDetail.setEmptyVisible(false)
                    com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper.setLoading(
                        skeletonView = binding.assignmentDetailSkeleton.root,
                        loading = true,
                        contentView = binding.detailTabContent,
                        emptyView = binding.emptyStateClassroomDetail
                    )
                    viewLifecycleOwner.lifecycleScope.launch {
                        runCatching { ClassroomRepository.syncFromBackend() }
                        if (_binding == null || !isAdded || selectedAssignmentId != assignmentId) return@launch
                        com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper.setLoading(
                            skeletonView = binding.assignmentDetailSkeleton.root,
                            loading = false,
                            contentView = binding.detailTabContent
                        )
                        if (ClassroomRepository.assignments.value.any { it.id == assignmentId }) {
                            renderAssignmentDetail(classroomId, assignmentId)
                        } else {
                            selectedAssignmentId = null
                            assignmentBackCallback.isEnabled = false
                            binding.tvDetailTitle.text = currentClassroomName
                            binding.tabStream.parent?.let { (it as? View)?.visibility = View.VISIBLE }
                            renderClasswork(classroomId)
                        }
                    }
                    return
                }
                selectedAssignmentId = null
                assignmentBackCallback.isEnabled = false
                binding.tvDetailTitle.text = currentClassroomName
                binding.tabStream.parent?.let { (it as? View)?.visibility = View.VISIBLE }
                renderClasswork(classroomId)
                return
            }

        assignmentBackCallback.isEnabled = true
        binding.assignmentDetailSkeleton.root.visibility = View.GONE
        binding.detailTabContent.visibility = View.VISIBLE
        binding.tvDetailTitle.text = asg.title
        binding.tabStream.parent?.let { (it as? View)?.visibility = View.GONE }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)

        val density = resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * density).toInt() }
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        binding.detailTabContent.removeAllViews()

        // Compact wrapping metadata chips row below title (Due Date, Points, XP)
        val metaChips = mutableListOf<Pair<String, Boolean>>()
        val formattedDue = formatDueChipLabel(asg.dueDate)
        if (formattedDue.isNotBlank()) metaChips += formattedDue to false
        if (asg.maxPoints > 0) metaChips += "${asg.maxPoints} pts" to false
        if (asg.xpReward > 0) metaChips += "+${asg.xpReward} XP" to true
        if (metaChips.isNotEmpty()) {
            val chipContainer = android.widget.HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            val chipRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            metaChips.forEachIndexed { idx, (label, isAccent) ->
                chipRow.addView(TextView(ctx).apply {
                    text = label
                    textSize = 11.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(if (isAccent) accent else onSurface)
                    setBackgroundResource(
                        if (isAccent) DesignR.drawable.bg_accent_soft_pill
                        else DesignR.drawable.bg_glass_pill
                    )
                    setPadding(dp(11), dp(6), dp(11), dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < metaChips.lastIndex) marginEnd = dp(8)
                    }
                })
            }
            chipContainer.addView(chipRow)
            binding.detailTabContent.addView(chipContainer)
        }

        // Assignment Instructions Card (shown ONLY when a real, non-duplicate description exists)
        val cleanDescription = asg.description.trim()
        val hasDistinctDescription = cleanDescription.isNotEmpty() &&
            !cleanDescription.equals(asg.title.trim(), ignoreCase = true)
        if (hasDistinctDescription) {
            val infoCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(18), dp(16), dp(18), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            infoCard.addView(TextView(ctx).apply {
                text = "INSTRUCTIONS"
                textSize = 10f
                letterSpacing = 0.09f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(secondary)
                setPadding(0, 0, 0, dp(8))
            })
            infoCard.addView(TextView(ctx).apply {
                text = cleanDescription
                textSize = 14f
                setLineSpacing(0f, 1.25f)
                setTextColor(onSurface)
            })
            binding.detailTabContent.addView(infoCard)
        }

        // Your Work Card
        val workCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(18), dp(16), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        workCard.addView(TextView(ctx).apply {
            text = "YOUR WORK"
            textSize = 10f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setPadding(0, 0, 0, dp(10))
        })

        val submission = asg.submission
        if (submission != null) {
            val isGraded = submission.grade != null
            val badgeRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            badgeRow.addView(
                ClassroomBubbleHelper.createStatusBadge(
                    ctx,
                    if (isGraded) "Graded • ${submission.grade}/${asg.maxPoints}" else "Submitted • Pending",
                    positive = isGraded,
                    pending = !isGraded
                )
            )
            workCard.addView(badgeRow)

            // Parse real uploaded attachment vs legacy filename-only tag.
            val parsedAttachment = AttachmentRemoteApi.parseAttachmentFromContent(submission.code)
            val cleanNotes = AttachmentRemoteApi.stripAttachmentTag(submission.code)

            when (parsedAttachment) {
                is ParsedAttachment.RemoteFile -> {
                    val alreadyCached = AttachmentOpener.isCached(ctx, parsedAttachment.fileId, parsedAttachment.filename)
                    val openHandle = ActionLoadingHelper.createActionPill(
                        ctx = ctx,
                        text = if (alreadyCached) "View: ${parsedAttachment.filename}  ›" else "View: ${parsedAttachment.filename}  ↓",
                        primary = false,
                        accentSoft = true,
                        fillWidth = true
                    ) { handle ->
                        val cached = AttachmentOpener.cachedFile(ctx, parsedAttachment.fileId, parsedAttachment.filename)
                        if (cached.exists() && cached.length() > 0L) {
                            // Zero network request — open straight from cache in Google Classroom-style viewer!
                            AttachmentOpener.previewCachedFile(
                                parentFragmentManager,
                                cached,
                                parsedAttachment.filename,
                                parsedAttachment.contentType
                            )
                            return@createActionPill
                        }
                        handle.setLoading(true, "Loading file...")
                        viewLifecycleOwner.lifecycleScope.launch {
                            val dl = AttachmentRemoteApi.downloadAttachment(
                                fileId = parsedAttachment.fileId,
                                fallbackName = parsedAttachment.filename,
                                fallbackMime = parsedAttachment.contentType
                            )
                            if (_binding == null || !isAdded) return@launch
                            handle.setLoading(false)
                            dl.onSuccess { file ->
                                val saved = AttachmentOpener.saveToCache(
                                    requireContext(),
                                    parsedAttachment.fileId,
                                    parsedAttachment.filename,
                                    file.bytes
                                )
                                handle.setLabel("View: ${parsedAttachment.filename}  ›")
                                if (saved != null) {
                                    AttachmentOpener.previewCachedFile(
                                        parentFragmentManager,
                                        saved,
                                        parsedAttachment.filename,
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
                                val msg = err.message?.substringAfter(": ")?.ifBlank { "Could not open attachment" }
                                    ?: "Could not open attachment"
                                GlassToast.show(requireContext(), msg)
                            }
                        }
                    }
                    (openHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(10)
                    workCard.addView(openHandle.container)
                }
                is ParsedAttachment.LegacyNameOnly -> {
                    workCard.addView(TextView(ctx).apply {
                        text = "Attachment (older format — name only): ${parsedAttachment.filename}"
                        textSize = 12f
                        setTextColor(secondary)
                        setBackgroundResource(DesignR.drawable.bg_neu_inset)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(10) }
                    })
                }
                null -> Unit
            }

            if (cleanNotes.isNotBlank()) {
                workCard.addView(TextView(ctx).apply {
                    text = "SUBMITTED ANSWER"
                    textSize = 10f
                    letterSpacing = 0.09f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(secondary)
                    setPadding(0, dp(12), 0, dp(6))
                })
                workCard.addView(TextView(ctx).apply {
                    text = cleanNotes
                    textSize = 13f
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                })
            }
            if (!submission.feedback.isNullOrBlank()) {
                workCard.addView(TextView(ctx).apply {
                    text = "FACULTY FEEDBACK"
                    textSize = 10f
                    letterSpacing = 0.09f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(secondary)
                    setPadding(0, dp(14), 0, dp(6))
                })
                workCard.addView(TextView(ctx).apply {
                    text = submission.feedback
                    textSize = 13.5f
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                })
            }
            if (!isGraded) {
                val unsubmitHandle = ActionLoadingHelper.createActionPill(
                    ctx = ctx,
                    text = "Unsubmit Work",
                    primary = false,
                    fillWidth = true
                ) { handle ->
                    handle.setLoading(true, "Withdrawing...")
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = if (EduSyncApiClient.hasToken()) {
                            ClassroomMgmtRemoteApi.unsubmitAssignment(asg.id)
                        } else Result.success(Unit)
                        if (_binding == null || !isAdded) return@launch
                        handle.setLoading(false)
                        res.onSuccess {
                            ClassroomRepository.clearSubmissionLocal(asg.id)
                            GlassToast.show(requireContext(), "Submission withdrawn — you can edit & resubmit")
                            renderAssignmentDetail(classroomId, asg.id)
                        }.onFailure { err ->
                            GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to unsubmit")
                        }
                    }
                }
                (unsubmitHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(12)
                workCard.addView(unsubmitHandle.container)
            }
        } else {
            val etAnswer = EditText(ctx).apply {
                hint = "Type your answer, notes, or paste code..."
                textSize = 14f
                setTextColor(onSurface)
                setHintTextColor(secondary)
                setBackgroundResource(DesignR.drawable.bg_neu_inset)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                minLines = 3
                maxLines = 8
                gravity = Gravity.TOP or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            workCard.addView(etAnswer)

            val attachedName = attachedDocs[asg.id]
            val attachedUri = attachedDocUris[asg.id]
            if (!attachedName.isNullOrBlank()) {
                val previewRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                    setPadding(dp(14), dp(9), dp(10), dp(9))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                }
                val tvPreview = TextView(ctx).apply {
                    text = attachedName
                    textSize = 12.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accent)
                    isClickable = attachedUri != null
                    isFocusable = attachedUri != null
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(6)
                    }
                    setOnClickListener {
                        if (attachedUri != null) {
                            Haptics.nav(it, dragging = false)
                            val mime = ctx.contentResolver.getType(attachedUri).orEmpty()
                                .ifBlank { "application/octet-stream" }
                            // Preview directly from local content URI — ZERO upload or download!
                            AttachmentOpener.previewLocalUri(
                                parentFragmentManager,
                                attachedUri,
                                attachedName,
                                mime
                            )
                        }
                    }
                }
                val btnRemove = TextView(ctx).apply {
                    text = "✕"
                    textSize = 13.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(secondary)
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(4), dp(8), dp(4))
                    setOnClickListener {
                        attachedDocs.remove(asg.id)
                        attachedDocUris.remove(asg.id)
                        renderAssignmentDetail(classroomId, asg.id)
                    }
                }
                previewRow.addView(tvPreview)
                previewRow.addView(btnRemove)
                workCard.addView(previewRow)
            }

            val btnAttach = TextView(ctx).apply {
                text = "Attach Document"
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(11), dp(16), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    pendingDocAssignmentId = asg.id
                    runCatching {
                        docPickerLauncher.launch(arrayOf("*/*"))
                    }.onFailure {
                        pendingDocAssignmentId = null
                        GlassToast.show(ctx, "File picker unavailable")
                    }
                }
            }
            workCard.addView(btnAttach)

            val submitRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setBackgroundResource(DesignR.drawable.bg_primary_pill)
                foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
                isClickable = true
                isFocusable = true
                setPadding(dp(18), dp(13), dp(18), dp(13))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }
            val spinner = ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall).apply {
                visibility = View.GONE
                indeterminateTintList = ColorStateList.valueOf(onInverse)
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) }
            }
            val submitText = TextView(ctx).apply {
                text = "Submit Assignment"
                textSize = 13.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onInverse)
            }
            submitRow.addView(spinner)
            submitRow.addView(submitText)
            submitRow.setOnClickListener {
                if (!submitRow.isEnabled) return@setOnClickListener
                Haptics.confirm(it)
                val typed = etAnswer.text?.toString()?.trim().orEmpty()
                val docName = attachedDocs[asg.id].orEmpty()
                val docUri = attachedDocUris[asg.id]
                if (typed.isEmpty() && docUri == null && docName.isBlank()) {
                    GlassToast.show(ctx, "Type your answer or attach a document first")
                    return@setOnClickListener
                }
                submitRow.isEnabled = false
                submitRow.animate().alpha(0.78f).scaleX(0.985f).scaleY(0.985f).setDuration(120L).start()
                spinner.visibility = View.VISIBLE
                submitText.text = if (docUri != null) "Uploading..." else "Submitting..."
                viewLifecycleOwner.lifecycleScope.launch {
                    val fileTag = if (docUri != null) {
                        val bytes = runCatching {
                            requireContext().contentResolver.openInputStream(docUri)?.use { it.readBytes() }
                        }.getOrNull()
                        if (bytes == null || bytes.isEmpty()) {
                            if (_binding != null && isAdded) {
                                spinner.visibility = View.GONE
                                submitRow.isEnabled = true
                                submitRow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
                                submitText.text = "Submit Assignment"
                                GlassToast.show(requireContext(), "Could not read selected file")
                            }
                            return@launch
                        }
                        if (bytes.size > AttachmentRemoteApi.MAX_INLINE_BYTES) {
                            if (_binding != null && isAdded) {
                                spinner.visibility = View.GONE
                                submitRow.isEnabled = true
                                submitRow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
                                submitText.text = "Submit Assignment"
                                GlassToast.show(requireContext(), "Attachment must be 4 MB or smaller")
                            }
                            return@launch
                        }
                        val mime = requireContext().contentResolver.getType(docUri).orEmpty()
                            .ifBlank { "application/octet-stream" }
                        val uploadRes = AttachmentRemoteApi.uploadAttachment(
                            filename = docName.ifBlank { "attachment" },
                            contentType = mime,
                            bytes = bytes
                        )
                        val uploaded = uploadRes.getOrElse { err ->
                            if (_binding != null && isAdded) {
                                spinner.visibility = View.GONE
                                submitRow.isEnabled = true
                                submitRow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
                                submitText.text = "Submit Assignment"
                                val msg = err.message?.substringAfter(": ")?.ifBlank { "Upload failed" } ?: "Upload failed"
                                GlassToast.show(requireContext(), msg)
                            }
                            return@launch
                        }
                        // Cache uploaded bytes locally so the student never has to re-download their own file!
                        AttachmentOpener.saveToCache(
                            requireContext(),
                            uploaded.fileId,
                            uploaded.filename,
                            bytes
                        )
                        AttachmentRemoteApi.encodeAttachmentTag(
                            uploaded.fileId,
                            uploaded.filename,
                            uploaded.contentType
                        )
                    } else {
                        ""
                    }

                    if (_binding != null && isAdded) submitText.text = "Submitting..."
                    val payload = buildString {
                        if (fileTag.isNotBlank()) append(fileTag)
                        if (typed.isNotBlank()) {
                            if (isNotEmpty()) append("\n")
                            append(typed)
                        }
                    }.trim()
                    val res = ClassroomRepository.submitAssignmentRemote(asg.id, payload)
                    if (_binding == null || !isAdded) return@launch
                    spinner.visibility = View.GONE
                    submitRow.isEnabled = true
                    submitRow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(120L).start()
                    submitText.text = "Submit Assignment"
                    res.onSuccess {
                        attachedDocs.remove(asg.id)
                        attachedDocUris.remove(asg.id)
                        GlassToast.show(requireContext(), "Assignment submitted!")
                        renderAssignmentDetail(classroomId, asg.id)
                    }.onFailure { err ->
                        val msg = err.message?.substringAfter(": ")?.ifBlank { "Submit failed" } ?: "Submit failed"
                        GlassToast.show(requireContext(), msg)
                    }
                }
            }
            workCard.addView(submitRow)
        }

        binding.detailTabContent.addView(workCard)
        styleDynamicContent()
    }

    private fun renderPeople(classroomId: String) {
        val ctx = requireContext()
        val dp: (Int) -> Int = { (it * resources.displayMetrics.density).toInt() }
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val cls = ClassroomRepository.classrooms.value.find { it.id == classroomId }

        binding.emptyStateClassroomDetail.setEmptyVisible(false)
        binding.detailTabContent.removeAllViews()

        if (EduSyncApiClient.hasToken() && peopleCache.isEmpty()) {
            viewLifecycleOwner.lifecycleScope.launch {
                ClassroomMgmtRemoteApi.fetchPeople(classroomId).onSuccess { list ->
                    peopleCache = list
                    if (_binding != null && activeTab == "people") renderPeople(classroomId)
                }
            }
        }

        // Instructor card
        val instCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        instCard.addView(TextView(ctx).apply {
            text = "INSTRUCTOR"
            textSize = 10f
            letterSpacing = 0.08f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
        })
        instCard.addView(TextView(ctx).apply {
            text = cls?.facultyName ?: "Instructor"
            textSize = 15.5f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })
        if (!cls?.facultyEmail.isNullOrBlank()) {
            instCard.addView(TextView(ctx).apply {
                text = cls?.facultyEmail.orEmpty()
                textSize = 12.5f
                setTextColor(secondary)
            })
        }
        binding.detailTabContent.addView(instCard)

        // Classmates (Privacy-safe: Name + Department only, no classmate emails)
        val classmates = peopleCache.filter { !it.role.equals("FACULTY", true) }
        val stuCount = if (classmates.isNotEmpty()) classmates.size else (cls?.studentCount ?: 0)
        val stuLabel = if (stuCount == 1) "Student" else "Students"
        binding.detailTabContent.addView(TextView(ctx).apply {
            text = "CLASSMATES ($stuCount $stuLabel)"
            textSize = 10f
            letterSpacing = 0.08f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setPadding(dp(4), 0, 0, dp(8))
        })
        classmates.forEach { person ->
            val pCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            pCard.addView(TextView(ctx).apply {
                text = person.name
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
            })
            if (person.department.isNotBlank()) {
                pCard.addView(TextView(ctx).apply {
                    text = person.department
                    textSize = 12f
                    setTextColor(secondary)
                })
            }
            binding.detailTabContent.addView(pCard)
        }

        // Leave Classroom button
        val leaveHandle = ActionLoadingHelper.createActionPill(
            ctx = ctx,
            text = "Leave Classroom",
            primary = false,
            fillWidth = true
        ) { handle ->
            com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet.show(
                fragmentManager = parentFragmentManager,
                title = "Leave ${currentClassroomName}?",
                options = listOf("Yes, Leave Classroom", "Cancel"),
                selectedIndex = -1
            ) { idx, _ ->
                if (idx != 0) return@show
                handle.setLoading(true, "Leaving...")
                viewLifecycleOwner.lifecycleScope.launch {
                    val res = if (EduSyncApiClient.hasToken()) {
                        ClassroomMgmtRemoteApi.leaveClassroom(classroomId)
                    } else Result.success(Unit)
                    if (_binding == null || !isAdded) return@launch
                    handle.setLoading(false)
                    res.onSuccess {
                        ClassroomRepository.removeClassroomLocal(classroomId)
                        GlassToast.show(requireContext(), "Left classroom")
                        parentFragmentManager.popBackStack()
                    }.onFailure { err ->
                        GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to leave")
                    }
                }
            }
        }
        (leaveHandle.container.layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(12)
        binding.detailTabContent.addView(leaveHandle.container)
        styleDynamicContent()
    }

    private fun formatDueChipLabel(rawDue: String): String {
        val clean = rawDue.trim()
        if (clean.isBlank()) return ""
        val parsed = runCatching {
            val iso = clean.take(10)
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                isLenient = false
            }.parse(iso)
        }.getOrNull()
        val display = if (parsed != null) {
            java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(parsed)
        } else {
            clean.removePrefix("Due ").removePrefix("due ").trim()
        }
        return if (display.isBlank()) "" else "Due $display"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_NAME = "arg_name"
        private const val STATE_ACTIVE_TAB = "state_active_tab"
        private const val STATE_SELECTED_ASG = "state_selected_asg"
        private const val STATE_PENDING_DOC_ASG = "state_pending_doc_asg"
        private const val STATE_DOC_KEYS = "state_doc_keys"
        private const val STATE_DOC_VALS = "state_doc_vals"

        fun newInstance(id: String, name: String) = ClassroomDetailFragment().apply {
            arguments = bundleOf(ARG_ID to id, ARG_NAME to name)
        }
    }
}
