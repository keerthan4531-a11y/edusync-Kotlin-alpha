package com.edusync.feature.hod.faculty

import android.os.Bundle
import android.text.InputType
import android.util.Patterns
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
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.HodFacultyMember
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodListBinding
import kotlinx.coroutines.launch

class HodFacultyFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var searchQuery: String = ""
    private var statusFilter: String = "All"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Faculty Management"
        binding.tvSubtitle.text = "Members, workload & performance ratings"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Faculty"
        binding.btnAction.setOnClickListener { showAddFacultyDialog() }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search faculty name or email..."
        ) { query ->
            searchQuery = query
            renderFaculty(HodRepository.faculty())
        }

        binding.btnBack.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrList) {
            HodRepository.refreshFromSync()
        }

        renderFilters()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HodRepository.facultyState.collect { facultyList ->
                    renderFaculty(facultyList)
                }
            }
        }
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Active", "On Leave", "Probation").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == statusFilter) {
                    statusFilter = tab
                    renderFilters()
                    renderFaculty(HodRepository.faculty())
                }
            )
        }
    }

    private fun renderFaculty(allFaculty: List<HodFacultyMember> = HodRepository.faculty()) {
        if (_binding == null) return
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val list = HodUiLogic.filterFaculty(allFaculty, statusFilter, searchQuery)

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyListState,
            isEmpty = list.isEmpty(),
            badge = "DIRECTORY",
            title = "No Faculty Found",
            subtitle = "No faculty members match \"$statusFilter\" filter or your search.",
            actionLabel = if (statusFilter != "All" || searchQuery.isNotEmpty()) "Reset Filters" else "+ Add Faculty"
        ) {
            if (statusFilter != "All" || searchQuery.isNotEmpty()) {
                statusFilter = "All"
                searchQuery = ""
                binding.etSearch.setText("")
                renderFilters()
                renderFaculty()
            } else {
                showAddFacultyDialog()
            }
        }
        if (list.isEmpty()) return

        list.forEach { member ->
            val card = HodUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showEditFacultyDialog(member) }
            }
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(HodUiHelpers.titleText(ctx, member.name, 15f))
            info.addView(HodUiHelpers.subtitleText(ctx, member.email, 2))

            val statusColor = when (member.status) {
                "Active" -> DesignR.color.stage_1_color
                "On Leave" -> DesignR.color.edusync_accent
                else -> DesignR.color.stage_4_color
            }
            val badge = TextView(ctx).apply {
                text = member.status
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, statusColor))
                setPadding(
                    HodUiHelpers.dp(ctx, 10),
                    HodUiHelpers.dp(ctx, 5),
                    HodUiHelpers.dp(ctx, 10),
                    HodUiHelpers.dp(ctx, 5)
                )
            }
            topRow.addView(info)
            topRow.addView(badge)
            card.addView(topRow)

            card.addView(
                HodUiHelpers.subtitleText(
                    ctx,
                    "Classes: ${member.classesCount}  •  Students: ${member.studentsCount}  •  Assignments: ${member.assignmentsCount}",
                    8
                )
            )
            card.addView(
                HodUiHelpers.subtitleText(
                    ctx,
                    "Rating: ${String.format(java.util.Locale.US, "%.1f", member.rating)}/5.0  •  Workload: ${member.workloadPercent}%  •  Tap to edit",
                    4
                )
            )
            binding.listContainer.addView(card)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showEditFacultyDialog(member: com.edusync.core.model.HodFacultyMember) {
        val ctx = requireContext()
        val statuses = listOf("Active", "On Leave", "Probation")
        val selectedIdx = statuses.indexOfFirst { it.equals(member.status, ignoreCase = true) }.coerceAtLeast(0)
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = member.name,
            subtitle = "Update availability & teaching workload",
            confirmLabel = "Save Changes",
            fields = listOf(
                HodUiHelpers.ModalField.Options("status", "Availability Status", statuses, selectedIdx),
                HodUiHelpers.ModalField.Text(
                    key = "workload",
                    label = "Workload (%)",
                    hint = "0 - 100",
                    initialValue = member.workloadPercent.toString(),
                    inputType = InputType.TYPE_CLASS_NUMBER
                )
            )
        ) { values ->
            val newStatus = values["status"].orEmpty().ifEmpty { member.status }
            val newLoad = values["workload"].orEmpty().toIntOrNull()
            if (newLoad == null || newLoad !in 0..100) {
                GlassToast.show(ctx, "Enter a workload percentage from 0 to 100")
                return@showFormSheet false
            }
            HodRepository.updateFacultyStatusAndWorkload(member.id, newStatus, newLoad)
            renderFaculty()
            GlassToast.show(ctx, "Updated ${member.name}: $newStatus ($newLoad%)")
            true
        }
    }

    private fun showAddFacultyDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Add New Faculty",
            subtitle = "Enter member details for the department directory",
            confirmLabel = "Add Faculty",
            fields = listOf(
                HodUiHelpers.ModalField.Text("name", "Full Name", "e.g., Dr. Kavitha Rao"),
                HodUiHelpers.ModalField.Text(
                    key = "email",
                    label = "Email Address (optional)",
                    hint = "Leave blank to auto-generate @edusync.edu",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                )
            )
        ) { values ->
            val name = values["name"].orEmpty()
            if (name.isEmpty()) {
                GlassToast.show(ctx, "Enter a faculty name")
                return@showFormSheet false
            }
            val email = values["email"].orEmpty().ifEmpty {
                HodRepository.sanitizeInstitutionalEmail(name)
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                GlassToast.show(ctx, "Enter a valid email address")
                return@showFormSheet false
            }
            if (!HodRepository.addFaculty(name, email)) {
                GlassToast.show(ctx, "Faculty email $email is already registered")
                return@showFormSheet false
            }
            renderFaculty()
            GlassToast.show(ctx, "Added $name")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
