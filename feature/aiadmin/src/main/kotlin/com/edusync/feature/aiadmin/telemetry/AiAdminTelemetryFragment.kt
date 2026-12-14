package com.edusync.feature.aiadmin.telemetry

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.ai.AiConfig
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.aiadmin.common.AiAdminUiHelpers
import com.edusync.feature.aiadmin.common.AiAdminUiLogic
import com.edusync.feature.aiadmin.databinding.FragmentAiAdminListBinding

class AiAdminTelemetryFragment : Fragment() {

    private var _binding: FragmentAiAdminListBinding? = null
    private val binding get() = _binding!!

    private var statusFilter: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiAdminListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.tvTitle.text = "Live Telemetry"
        binding.tvSubtitle.text = "Route latency, success rate & sanitized request log"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Export"
        binding.btnAction.setOnClickListener { showExportOrClearSheet() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = AiAdminUiHelpers.dp(ctx, 6),
            minBottomPad = AiAdminUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        AiAdminUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search tier, model or error detail..."
        ) { query ->
            searchQuery = query
            renderList()
        }
        AiAdminUiHelpers.bindPullToRefresh(binding.pullToRefresh) { renderList() }

        renderFilters()
        renderList()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderList()
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Success", "Failed", "Image").forEach { filter ->
            binding.filterContainer.addView(
                AiAdminUiHelpers.createPill(ctx, filter, selected = filter == statusFilter) {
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

        val allAttempts = AiAdminRepository.recentAttempts()
        val p50 = AiAdminRepository.medianLatencyMs()
        val p95 = AiAdminRepository.p95LatencyMs()
        val successRate = AiAdminRepository.successRatePercent()

        val summaryCard = AiAdminUiHelpers.createGlassCard(ctx)
        summaryCard.addView(
            AiAdminUiHelpers.titleText(ctx, "Success: $successRate%  •  P50: ${p50} ms  •  P95: ${p95} ms", 14.5f)
        )
        summaryCard.addView(
            AiAdminUiHelpers.subtitleText(
                ctx,
                "${allAttempts.size} recorded attempts (last 40 kept in ring buffer). Pull down to refresh.",
                4
            )
        )
        binding.listContainer.addView(summaryCard)

        val filtered = AiAdminUiLogic.filterAttempts(allAttempts, statusFilter, searchQuery)
        AiAdminUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = filtered.isEmpty(),
            badge = "TELEMETRY",
            title = if (allAttempts.isEmpty()) "No Inference Logs Yet" else "No Matching Requests",
            subtitle = if (allAttempts.isEmpty()) {
                "Trigger a Ping on the Models tab or send a prompt in Studio / AI Orb to observe live route metrics."
            } else {
                "Try switching status filter or clearing the search box."
            },
            actionLabel = if (statusFilter != "All" || searchQuery.isNotEmpty()) "Reset Filters" else null
        ) {
            statusFilter = "All"
            searchQuery = ""
            binding.etSearch.setText("")
            renderFilters()
            renderList()
        }

        filtered.forEach { att ->
            val card = AiAdminUiHelpers.createGlassCard(ctx)
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(AiAdminUiHelpers.titleText(ctx, att.tier, 14.5f))
            titleCol.addView(AiAdminUiHelpers.subtitleText(ctx, "Model: ${att.model}  •  ${att.latencyMs} ms", 2))

            val statusLabel = if (att.success) "OK" else "FAILED"
            val statusColor = if (att.success) DesignR.color.stage_1_color else DesignR.color.stage_4_color
            topRow.addView(titleCol)
            topRow.addView(AiAdminUiHelpers.statusChip(ctx, statusLabel, statusColor, endMarginDp = 0))
            card.addView(topRow)

            card.addView(
                AiAdminUiHelpers.subtitleText(
                    ctx,
                    "${AiConfig.sanitizeDetail(att.detail)}\nEndpoint: ${AiConfig.sanitizeEndpoint(att.endpoint)}",
                    6
                )
            )
            binding.listContainer.addView(card)
        }
        AiAdminUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showExportOrClearSheet() {
        val ctx = requireContext()
        AiAdminUiHelpers.showChoiceSheet(
            context = ctx,
            title = "Telemetry Actions",
            subtitle = "API keys are automatically masked in exported reports.",
            options = listOf(
                "Share Sanitized Telemetry" to "Export gateway summary & request trace via Android Share",
                "Clear Telemetry Log" to "Reset ring buffer counters and start a clean window"
            ),
            destructiveIndex = 1
        ) { idx ->
            when (idx) {
                0 -> {
                    val report = AiAdminRepository.exportSanitizedTelemetryReport()
                    runCatching {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "INIXA Telemetry Audit")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        startActivity(Intent.createChooser(intent, "Share Telemetry Report"))
                    }.onFailure {
                        GlassToast.show(ctx, "No share handler available")
                    }
                }
                1 -> {
                    AiAdminRepository.clearAttempts()
                    renderList()
                    GlassToast.show(ctx, "Cleared telemetry history")
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
