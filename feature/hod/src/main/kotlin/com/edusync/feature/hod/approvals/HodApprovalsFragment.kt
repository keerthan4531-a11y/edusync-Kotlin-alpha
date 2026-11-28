package com.edusync.feature.hod.approvals

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodApprovalsFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var filterStatus: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Approvals Management"
        binding.tvSubtitle.text = "Faculty leaves, budgets, communities & appeals"
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search request title or requester..."
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Approve All"
        binding.btnAction.setOnClickListener {
            val count = HodRepository.quickApproveAllPending()
            renderList()
            GlassToast.show(requireContext(), "Approved $count pending requests")
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderFilters()
        renderList()
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Pending", "Urgent", "Approved", "Rejected").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == filterStatus) {
                    filterStatus = tab
                    renderFilters()
                    renderList()
                }
            )
        }
    }

    private fun renderList() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val list = HodRepository.approvals().filter { item ->
            val matchStatus = when (filterStatus) {
                "Pending" -> item.status == ApprovalStatus.PENDING
                "Urgent" -> item.priority == ApprovalPriority.URGENT && item.status == ApprovalStatus.PENDING
                "Approved" -> item.status == ApprovalStatus.APPROVED
                "Rejected" -> item.status == ApprovalStatus.REJECTED
                else -> true
            }
            val matchQuery = searchQuery.isEmpty() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.requester.contains(searchQuery, ignoreCase = true)
            matchStatus && matchQuery
        }

        if (list.isEmpty()) {
            binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, "No approvals match this filter."))
            return
        }

        list.forEach { item ->
            val card = HodUiHelpers.createGlassCard(ctx)
            card.addView(HodUiHelpers.titleText(ctx, item.title, 15f))
            card.addView(HodUiHelpers.subtitleText(ctx, "${item.type}  •  ${item.requester}  •  Priority: ${item.priority.name}", 2))
            card.addView(HodUiHelpers.subtitleText(ctx, item.description, 6))
            card.addView(HodUiHelpers.subtitleText(ctx, "Submitted: ${item.submitted}  •  Due: ${item.due}  •  Status: ${item.status.name}", 6))

            if (item.status == ApprovalStatus.PENDING) {
                val actions = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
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
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
