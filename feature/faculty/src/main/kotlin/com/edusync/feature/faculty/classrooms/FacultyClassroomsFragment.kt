package com.edusync.feature.faculty.classrooms

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import com.edusync.core.data.remote.ClassroomMgmtRemoteApi
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.FacultyClassroom
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding
import kotlinx.coroutines.launch

class FacultyClassroomsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var searchQuery: String = ""
    private var showArchived: Boolean = false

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
        binding.tvTitle.text = "Faculty Classrooms"
        binding.tvSubtitle.text = "Tap to open  •  Hold any class for options"
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Create"
        binding.btnAction.setOnClickListener { openCreateSheet() }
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
            hint = "Search name, code, department or semester..."
        ) { query ->
            searchQuery = query
            renderClassrooms()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderClassrooms() }
        renderFilterTabs()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FacultyRepository.classroomsState.collect {
                    if (_binding != null) renderClassrooms()
                }
            }
        }
        renderClassrooms()
    }

    private fun renderFilterTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Active" to false, "Archived" to true).forEach { (label, archivedFlag) ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = showArchived == archivedFlag) {
                    showArchived = archivedFlag
                    renderFilterTabs()
                    renderClassrooms()
                }
            )
        }
    }

    private fun openCreateSheet() {
        CreateClassroomBottomSheet { renderClassrooms() }
            .show(parentFragmentManager, "CreateClassroomBottomSheet")
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderClassrooms()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    /**
     * Strict card layout per user specification:
     * Displays ONLY Course Code (tap-to-copy), Name, Department Name, and Semester.
     * Long-press opens the full lifecycle management sheet.
     */
    private fun renderClassrooms() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        val classrooms = FacultyRepository.classrooms()
            .filter { it.archived == showArchived }
            .filter { cls ->
                searchQuery.isEmpty() ||
                    cls.name.contains(searchQuery, ignoreCase = true) ||
                    cls.code.contains(searchQuery, ignoreCase = true) ||
                    cls.department.contains(searchQuery, ignoreCase = true) ||
                    cls.semester.contains(searchQuery, ignoreCase = true)
            }

        FacultyUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = classrooms.isEmpty(),
            badge = if (showArchived) "ARCHIVED" else "CLASSROOMS",
            title = when {
                searchQuery.isNotEmpty() -> "No Matching Classrooms"
                showArchived -> "No Archived Classrooms"
                else -> "No Classrooms Yet"
            },
            subtitle = when {
                searchQuery.isNotEmpty() -> "No courses match \"$searchQuery\"."
                showArchived -> "Hold any active class to archive it at semester end."
                else -> "Create a classroom to generate a student join code."
            },
            actionLabel = when {
                searchQuery.isNotEmpty() -> "Clear Search"
                showArchived -> "View Active"
                else -> "+ Create Classroom"
            }
        ) {
            when {
                searchQuery.isNotEmpty() -> {
                    searchQuery = ""
                    binding.etSearch.setText("")
                    renderClassrooms()
                }
                showArchived -> {
                    showArchived = false
                    renderFilterTabs()
                    renderClassrooms()
                }
                else -> openCreateSheet()
            }
        }

        classrooms.forEach { cls ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                isLongClickable = true
                setOnClickListener {
                    FacultyUiHelpers.navigateTo(
                        this@FacultyClassroomsFragment,
                        FacultyClassroomDetailFragment.newInstance(cls.id)
                    )
                }
                setOnLongClickListener {
                    Haptics.confirm(it)
                    showClassOptionsSheet(cls)
                    true
                }
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleView = FacultyUiHelpers.titleText(ctx, cls.name, 16.5f).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = FacultyUiHelpers.dp(ctx, 10)
                }
            }
            val codeBadge = TextView(ctx).apply {
                text = "Code: ${cls.code}"
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                isClickable = true
                isFocusable = true
                setPadding(
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5),
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5)
                )
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    copyJoinCode(cls.code)
                }
            }
            topRow.addView(titleView)
            topRow.addView(codeBadge)
            card.addView(topRow)

            val deptLabel = cls.department.ifBlank { cls.subject }.ifBlank { "—" }
            val semLabel = cls.semester.ifBlank { "Semester —" }
            card.addView(FacultyUiHelpers.subtitleText(ctx, deptLabel, 6))
            card.addView(
                TextView(ctx).apply {
                    text = semLabel
                    textSize = 12f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = FacultyUiHelpers.dp(ctx, 4) }
                }
            )
            binding.listContainer.addView(card)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun copyJoinCode(code: String) {
        val ctx = context ?: return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("EduSync Join Code", code))
        GlassToast.show(ctx, "Copied join code: $code")
    }

    private fun shareJoinCode(cls: FacultyClassroom) {
        val ctx = context ?: return
        val msg = "Join ${cls.name} on EduSync!\nDepartment: ${cls.department.ifBlank { cls.subject }}\n${if (cls.semester.isNotBlank()) "Semester: ${cls.semester}\n" else ""}Join Code: ${cls.code}"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, msg)
        }
        startActivity(Intent.createChooser(send, "Share Join Code"))
    }

    private fun showClassOptionsSheet(cls: FacultyClassroom) {
        val archiveLabel = if (cls.archived) "Restore Class" else "Archive Class"
        val options = listOf(
            "Edit Class Details",
            "Copy Join Code",
            "Share Join Code",
            "Regenerate Join Code",
            archiveLabel,
            "Delete Class"
        )
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = cls.name,
            options = options,
            selectedIndex = -1
        ) { idx, _ ->
            when (idx) {
                0 -> showEditClassSheet(cls)
                1 -> copyJoinCode(cls.code)
                2 -> shareJoinCode(cls)
                3 -> regenerateCode(cls)
                4 -> toggleArchive(cls)
                5 -> showDeleteConfirmSheet(cls)
            }
        }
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
                renderClassrooms()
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
                    renderClassrooms()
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
                    renderClassrooms()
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
            renderClassrooms()
            GlassToast.show(requireContext(), if (target) "Class archived" else "Class restored")
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.updateClassroom(classroomId = cls.id, archived = target).onSuccess { updated ->
                FacultyRepository.replaceClassroom(updated)
                if (_binding != null && isAdded) {
                    renderClassrooms()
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
                renderClassrooms()
                GlassToast.show(ctx, "Classroom deleted")
                return@showAsyncFormSheet Result.success(Unit)
            }
            val res = ClassroomMgmtRemoteApi.deleteClassroom(cls.id)
            res.onSuccess {
                FacultyRepository.removeClassroomLocal(cls.id)
                if (_binding != null && isAdded) {
                    renderClassrooms()
                    GlassToast.show(requireContext(), "Classroom deleted")
                }
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Delete failed")
            }
            res
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
