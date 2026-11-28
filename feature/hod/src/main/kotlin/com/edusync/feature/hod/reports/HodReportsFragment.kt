package com.edusync.feature.hod.reports

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodReportsFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: String = "All"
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
            card.addView(HodUiHelpers.titleText(ctx, rep.title, 15f))
            card.addView(HodUiHelpers.subtitleText(ctx, "${rep.type}  •  By ${rep.author}  •  ${rep.date}", 2))
            card.addView(HodUiHelpers.subtitleText(ctx, "Format: ${rep.format}  •  Size: ${rep.size}  •  Status: ${rep.status}", 6))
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
