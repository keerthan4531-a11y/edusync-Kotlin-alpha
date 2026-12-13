package com.edusync.feature.hod.approvals

import android.content.Context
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
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.HodApprovalItem
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodApprovalsBinding
import kotlinx.coroutines.launch

class HodApprovalsFragment : Fragment() {

    private var _binding: FragmentHodApprovalsBinding? = null
    private val binding get() = _binding!!

    private var filterStatus: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodApprovalsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Approvals Management"
        binding.tvSubtitle.text = "Faculty leaves, budgets, communities & appeals"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Approve All"
        binding.btnAction.setOnClickListener {
            val count = HodRepository.quickApproveAllPending()
            GlassToast.show(requireContext(), "Approved $count pending requests")
        }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search request title or requester..."
        ) { query ->
            searchQuery = query
            renderList(HodRepository.approvals())
        }

        binding.btnBack.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrApprovals) {
            HodRepository.refreshFromSync()
        }

        renderFilters()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HodRepository.approvalsState.collect { approvals ->
                    renderList(approvals)
                }
            }
        }
    }

    private fun renderSummary(all: List<HodApprovalItem> = HodRepository.approvals()) {
        binding.tvPendingCount.text = all.count { it.status == ApprovalStatus.PENDING }.toString()
        binding.tvUrgentCount.text = all.count {
            it.priority == ApprovalPriority.URGENT && it.status == ApprovalStatus.PENDING
        }.toString()
        binding.tvCompletedCount.text = all.count { it.status != ApprovalStatus.PENDING }.toString()
    }

    private fun priorityColorRes(priority: ApprovalPriority): Int = when (priority) {
        ApprovalPriority.URGENT -> DesignR.color.stage_4_color
        ApprovalPriority.HIGH -> DesignR.color.stage_1_color
        ApprovalPriority.MEDIUM -> DesignR.color.stage_2_color
        ApprovalPriority.LOW -> DesignR.color.stage_3_color
    }

    private fun statusColorRes(status: ApprovalStatus): Int = when (status) {
        ApprovalStatus.PENDING -> DesignR.color.edusync_accent
        ApprovalStatus.APPROVED -> DesignR.color.stage_3_color
        ApprovalStatus.REJECTED -> DesignR.color.stage_4_color
    }

    private fun badge(ctx: Context, text: String, colorRes: Int): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 10f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setBackgroundResource(DesignR.drawable.bg_glass_pill)
        setTextColor(ContextCompat.getColor(ctx, colorRes))
        setPadding(
            HodUiHelpers.dp(ctx, 10), HodUiHelpers.dp(ctx, 4),
            HodUiHelpers.dp(ctx, 10), HodUiHelpers.dp(ctx, 4)
        )
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = HodUiHelpers.dp(ctx, 8) }
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Pending", "Urgent", "Approved", "Rejected").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == filterStatus) {
                    filterStatus = tab
                    renderFilters()
                    renderList(HodRepository.approvals())
                }
            )
        }
    }

    private fun renderList(allApprovals: List<HodApprovalItem> = HodRepository.approvals()) {
        if (_binding == null) return
        val ctx = requireContext()
        renderSummary(allApprovals)
        binding.listContainer.removeAllViews()

        val list = HodUiLogic.filterApprovals(allApprovals, filterStatus, searchQuery)

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyApprovalsState,
            isEmpty = list.isEmpty(),
            badge = "APPROVALS",
            title = "No Requests Found",
            subtitle = "No approvals match the \"$filterStatus\" filter or search query.",
            actionLabel = if (filterStatus != "All" || searchQuery.isNotEmpty()) "Show All" else "Refresh"
        ) {
            if (filterStatus != "All" || searchQuery.isNotEmpty()) {
                filterStatus = "All"
                searchQuery = ""
                binding.etSearch.setText("")
                renderFilters()
                renderList()
            } else {
                HodRepository.refreshFromSync()
            }
        }
        if (list.isEmpty()) return

        list.forEach { item ->
            val card = HodUiHelpers.createGlassCard(ctx)

            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            head.addView(badge(ctx, item.priority.name, priorityColorRes(item.priority)))
            head.addView(TextView(ctx).apply {
                text = item.type
                textSize = 11f
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            card.addView(head)

            card.addView(HodUiHelpers.titleText(ctx, item.title, 15f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = HodUiHelpers.dp(ctx, 6) }
            })
            card.addView(HodUiHelpers.subtitleText(ctx, "Requested by ${item.requester}", 3))
            card.addView(HodUiHelpers.subtitleText(ctx, item.description, 5))

            val metaRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = HodUiHelpers.dp(ctx, 6) }
            }
            metaRow.addView(badge(ctx, item.status.name, statusColorRes(item.status)))
            metaRow.addView(HodUiHelpers.subtitleText(ctx, "Submitted: ${item.submitted}  •  Due: ${item.due}", 0).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginStart = HodUiHelpers.dp(ctx, 6) }
            })
            card.addView(metaRow)

            if (item.status == ApprovalStatus.PENDING) {
                val actions = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding(
                        HodUiHelpers.dp(ctx, 8), HodUiHelpers.dp(ctx, 6),
                        HodUiHelpers.dp(ctx, 8), HodUiHelpers.dp(ctx, 6)
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = HodUiHelpers.dp(ctx, 10) }
                }
                actions.addView(HodUiHelpers.createPill(ctx, "Approve", selected = true) {
                    HodRepository.updateApproval(item.id, ApprovalStatus.APPROVED)
                    renderList()
                    GlassToast.show(ctx, "Approved: ${item.title}")
                })
                actions.addView(HodUiHelpers.createPill(ctx, "Reject", selected = false) {
                    HodRepository.updateApproval(item.id, ApprovalStatus.REJECTED)
                    renderList()
                    GlassToast.show(ctx, "Rejected: ${item.title}")
                })
                card.addView(actions)
            }
            binding.listContainer.addView(card)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
