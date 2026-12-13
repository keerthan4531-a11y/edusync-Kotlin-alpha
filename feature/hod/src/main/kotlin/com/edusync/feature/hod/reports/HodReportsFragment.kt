package com.edusync.feature.hod.reports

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
import com.edusync.core.model.HodReportItem
import com.edusync.feature.hod.common.HodExportHelper
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodReportsBinding
import kotlinx.coroutines.launch

class HodReportsFragment : Fragment() {

    private var _binding: FragmentHodReportsBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodReportsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Department Reports"
        binding.tvSubtitle.text = "Generate, schedule & download department reports"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Generate"
        binding.btnAction.setOnClickListener { showGenerateReportDialog() }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search reports..."
        ) { query ->
            searchQuery = query
            renderReports(HodRepository.reports())
        }

        binding.btnBack.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrReports) {
            HodRepository.refreshFromSync()
        }

        renderTabs()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HodRepository.reportsState.collect { reports ->
                    renderReports(reports)
                }
            }
        }
    }

    private fun renderSummary(all: List<HodReportItem> = HodRepository.reports()) {
        binding.tvGeneratedCount.text = all.count { it.status.equals("Generated", ignoreCase = true) }.toString()
        binding.tvScheduledCount.text = all.count { it.status.equals("Scheduled", ignoreCase = true) }.toString()
        binding.tvPendingCount.text = all.count { it.status.equals("Pending", ignoreCase = true) }.toString()
    }

    private fun statusColorRes(status: String): Int = when (status.lowercase()) {
        "generated" -> DesignR.color.stage_3_color
        "scheduled" -> DesignR.color.stage_2_color
        "pending" -> DesignR.color.stage_4_color
        else -> DesignR.color.edusync_accent
    }

    private fun formatColorRes(format: String): Int = when (format.uppercase()) {
        "PDF" -> DesignR.color.stage_1_color
        "EXCEL" -> DesignR.color.stage_3_color
        "CSV" -> DesignR.color.stage_2_color
        "JSON" -> DesignR.color.edusync_accent
        else -> DesignR.color.mobile_color_on_surface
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

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Generated", "Scheduled", "Pending").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == selectedTab) {
                    selectedTab = tab
                    renderTabs()
                    renderReports(HodRepository.reports())
                }
            )
        }
    }

    private fun renderReports(allReports: List<HodReportItem> = HodRepository.reports()) {
        if (_binding == null) return
        val ctx = requireContext()
        renderSummary(allReports)
        binding.listContainer.removeAllViews()

        val list = HodUiLogic.filterReports(allReports, selectedTab, searchQuery)

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyReportsState,
            isEmpty = list.isEmpty(),
            badge = "REPORTS",
            title = "No Reports Found",
            subtitle = "No reports match \"$selectedTab\" or your search query.",
            actionLabel = if (selectedTab != "All" || searchQuery.isNotEmpty()) "Reset Filters" else "+ Generate"
        ) {
            if (selectedTab != "All" || searchQuery.isNotEmpty()) {
                selectedTab = "All"
                searchQuery = ""
                binding.etSearch.setText("")
                renderTabs()
                renderReports()
            } else {
                showGenerateReportDialog()
            }
        }
        if (list.isEmpty()) return

        list.forEach { rep ->
            val card = HodUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener {
                    if (rep.status.equals("Generated", ignoreCase = true)) {
                        HodExportHelper.exportReportFile(ctx, rep, viewLifecycleOwner.lifecycleScope)
                    } else {
                        HodUiHelpers.showChoiceSheet(
                            context = ctx,
                            title = rep.title,
                            subtitle = "Status: ${rep.status} · Format: ${rep.format.uppercase()}",
                            options = listOf(
                                "Generate & Share" to "Finalize report and open export sheet",
                                "Mark as Generated" to "Prepare report without sharing yet"
                            )
                        ) { idx ->
                            val readyReport = HodRepository.markReportGenerated(rep.id) ?: rep
                            if (idx == 0) {
                                HodExportHelper.exportReportFile(ctx, readyReport, viewLifecycleOwner.lifecycleScope)
                            } else {
                                GlassToast.show(ctx, "${readyReport.title} marked Generated")
                            }
                        }
                    }
                }
            }

            val badgeRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            badgeRow.addView(badge(ctx, rep.status, statusColorRes(rep.status)))
            badgeRow.addView(badge(ctx, rep.format.uppercase(), formatColorRes(rep.format)))
            card.addView(badgeRow)

            card.addView(HodUiHelpers.titleText(ctx, rep.title, 15f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = HodUiHelpers.dp(ctx, 6) }
            })
            card.addView(HodUiHelpers.subtitleText(ctx, "${rep.type}  •  By ${rep.author}  •  ${rep.date}", 3))
            val sizeLabel = if (rep.size == "-") "Pending generation" else "Size: ${rep.size}"
            val actionHint = if (rep.status.equals("Generated", ignoreCase = true)) "Tap to export/share" else "Tap to generate & export"
            card.addView(HodUiHelpers.subtitleText(ctx, "$sizeLabel  •  $actionHint", 5))
            binding.listContainer.addView(card)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showGenerateReportDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Generate Custom Report",
            subtitle = "Build and archive a new department report",
            confirmLabel = "Generate",
            fields = listOf(
                HodUiHelpers.ModalField.Text("title", "Report Title", "e.g., Monthly Lab Audit"),
                HodUiHelpers.ModalField.Options(
                    key = "type",
                    label = "Category",
                    options = listOf("Academic", "Attendance", "Faculty", "Resource", "Financial")
                ),
                HodUiHelpers.ModalField.Options(
                    key = "format",
                    label = "Export Format",
                    options = listOf("PDF", "Excel", "CSV", "JSON")
                )
            )
        ) { values ->
            val title = values["title"].orEmpty()
            val type = values["type"].orEmpty().ifEmpty { "Academic" }
            val format = values["format"].orEmpty().ifEmpty { "PDF" }
            if (title.isEmpty()) {
                GlassToast.show(ctx, "Enter a report title")
                return@showFormSheet false
            }
            HodRepository.generateReport(title, type, format)
            GlassToast.show(ctx, "Generated $title ($format)")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
