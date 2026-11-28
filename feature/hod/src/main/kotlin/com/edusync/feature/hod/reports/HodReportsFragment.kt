package com.edusync.feature.hod.reports

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodReportsBinding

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
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search reports..."
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Generate"
        binding.btnAction.setOnClickListener { showGenerateReportDialog() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderReports()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderTabs()
        renderReports()
    }

    private fun renderSummary() {
        val all = HodRepository.reports()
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
                    renderReports()
                }
            )
        }
    }

    private fun renderReports() {
        val ctx = requireContext()
        renderSummary()
        binding.listContainer.removeAllViews()

        val list = HodRepository.reports().filter { r ->
            val matchTab = selectedTab == "All" || r.status.equals(selectedTab, ignoreCase = true)
            val matchSearch = searchQuery.isEmpty() || r.title.contains(searchQuery, ignoreCase = true)
            matchTab && matchSearch
        }

        list.forEach { rep ->
            val card = HodUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener {
                    GlassToast.show(ctx, "${rep.title} (${rep.format} • ${rep.size})")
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
            card.addView(HodUiHelpers.subtitleText(ctx, "Size: ${rep.size}  •  Tap to preview", 5))
            binding.listContainer.addView(card)
        }
    }

    private fun showGenerateReportDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etTitle = EditText(ctx).apply { hint = "Report Title (e.g., Monthly Lab Audit)" }
        val etType = EditText(ctx).apply { hint = "Category (Academic / Attendance / Resource)"; setText("Academic") }
        val etFormat = EditText(ctx).apply { hint = "Format (PDF / Excel / CSV)"; setText("PDF") }
        layout.addView(etTitle)
        layout.addView(etType)
        layout.addView(etFormat)

        AlertDialog.Builder(ctx)
            .setTitle("Generate Custom Report")
            .setView(layout)
            .setPositiveButton("Generate") { _, _ ->
                val title = etTitle.text.toString().trim()
                val type = etType.text.toString().trim().ifEmpty { "Academic" }
                val format = etFormat.text.toString().trim().ifEmpty { "PDF" }
                if (title.isNotEmpty()) {
                    HodRepository.generateReport(title, type, format)
                    renderReports()
                    GlassToast.show(ctx, "Generated $title")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
