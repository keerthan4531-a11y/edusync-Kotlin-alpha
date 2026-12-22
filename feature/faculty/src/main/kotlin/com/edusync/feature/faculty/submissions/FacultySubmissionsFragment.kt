package com.edusync.feature.faculty.submissions

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import android.widget.LinearLayout
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.remote.AttachmentRemoteApi
import com.edusync.core.data.remote.ParsedAttachment
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.ActionLoadingHelper
import com.edusync.core.designsystem.UIengine.AttachmentOpener
import com.edusync.core.designsystem.UIengine.ClassroomBubbleHelper
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultySubmissionsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var statusFilter: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.tvTitle.text = "Assignment Submissions"
        binding.tvSubtitle.text = "Search, filter & grade student work"
        binding.filterScroll.visibility = View.VISIBLE

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = FacultyUiHelpers.dp(ctx, 6),
            minBottomPad = FacultyUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        FacultyUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search student, assignment or classroom..."
        ) { query ->
            searchQuery = query
            renderList()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderList() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FacultyRepository.submissionsState.collect {
                    if (_binding != null) renderList()
                }
            }
        }

        renderFilters()
        renderList()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderList()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Pending", "Graded").forEach { filter ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, filter, selected = filter == statusFilter) {
                    statusFilter = filter
                    renderFilters()
                    renderList()
                }
            )
        }
    }

    private fun renderList() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val items = FacultyUiLogic.filterSubmissions(
            all = FacultyRepository.submissions(),
            statusFilter = statusFilter,
            query = searchQuery
        )

        FacultyUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = items.isEmpty(),
            badge = "SUBMISSIONS",
            title = "No Matching Submissions",
            subtitle = "Try switching filters or clearing the search box.",
            actionLabel = if (statusFilter != "All" || searchQuery.isNotEmpty()) "Reset Filters" else null
        ) {
            statusFilter = "All"
            searchQuery = ""
            binding.etSearch.setText("")
            renderFilters()
            renderList()
        }

        items.forEach { sub ->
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
            card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14f))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "${sub.classroomName}  •  ${sub.studentEmail}  •  ${sub.submittedAt}", 2))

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
                                handle.setLabel("View Submitted File: ${parsedAtt.filename}  ›")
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
                    card.setOnClickListener { openHandle.container.performClick() }
                }
                is ParsedAttachment.LegacyNameOnly -> {
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Legacy attachment (name only): ${parsedAtt.filename}", 4))
                }
                null -> Unit
            }
            if (cleanNotes.isNotBlank()) {
                card.addView(android.widget.TextView(ctx).apply {
                    text = cleanNotes
                    textSize = 13f
                    setTextColor(androidx.core.content.ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface))
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_inset)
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
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 4))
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
            binding.listContainer.addView(card)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showGradeSheet(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        FacultyUiHelpers.showAsyncFormSheet(
            fragment = this,
            title = "Grade $studentName",
            subtitle = "Enter marks from 0 to 100 and optional feedback.",
            confirmLabel = "Save Grade",
            loadingLabel = "Saving...",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "grade",
                    label = "Marks (0–100)",
                    hint = "0 to 100",
                    initialValue = currentGrade?.toString().orEmpty(),
                    inputType = InputType.TYPE_CLASS_NUMBER
                ),
                FacultyUiHelpers.ModalField.Text(
                    key = "feedback",
                    label = "Feedback",
                    hint = "Feedback for $studentName",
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
                renderList()
                GlassToast.show(requireContext(), "Graded $studentName: $grade/100")
            }.onFailure { err ->
                val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to save grade" }
                    ?: "Failed to save grade"
                GlassToast.show(requireContext(), errMsg)
            }
            res
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
