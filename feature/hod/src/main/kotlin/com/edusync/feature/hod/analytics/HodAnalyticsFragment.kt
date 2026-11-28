package com.edusync.feature.hod.analytics

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodAnalyticsFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Faculty, 1=Student, 2=Course, 3=Resource, 4=Research

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Department Analytics"
        binding.tvSubtitle.text = "Performance KPIs, utilization gauges & insights"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Export"
        binding.btnAction.setOnClickListener {
            GlassToast.show(requireContext(), "Exported department analytics snapshot")
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        renderTabs()
        renderContent()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Faculty", "Student", "Course", "Resource", "Research").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val summaryCard = HodUiHelpers.createGlassCard(ctx)
        summaryCard.addView(HodUiHelpers.titleText(ctx, "Department Gauges", 15f))
        summaryCard.addView(HodUiHelpers.subtitleText(ctx, "Course Completion: 92%  •  Resource Utilization: 84%  •  Faculty Satisfaction: 88%", 4))
        binding.listContainer.addView(summaryCard)

        val rows = when (selectedTab) {
            0 -> listOf(
                "Dr. Priya Sharma (Professor)" to "3 Courses • Rating 4.8 • Attendance 96% • Performance 92%",
                "Dr. Meera Nair (Asst. Prof.)" to "3 Courses • Rating 4.7 • Attendance 98% • Performance 94%",
                "Dr. Arun Kumar (Assoc. Prof.)" to "2 Courses • Rating 4.5 • Attendance 94% • Performance 87%",
                "Dr. Rajan Pillai (Professor)" to "4 Courses • Rating 4.3 • Attendance 91% • Performance 83%"
            )
            1 -> listOf(
                "1st Year (120 Students)" to "Avg GPA 7.8 • Pass Rate 94% • Attendance 88%",
                "2nd Year (110 Students)" to "Avg GPA 7.5 • Pass Rate 91% • Attendance 85%",
                "3rd Year (105 Students)" to "Avg GPA 7.9 • Pass Rate 95% • Placement 68%",
                "4th Year (98 Students)" to "Avg GPA 8.1 • Pass Rate 97% • Placement 87%"
            )
            2 -> listOf(
                "CS301 Data Structures" to "110 Enrolled • Avg Grade B+ • Pass Rate 92% • Rating 4.7",
                "CS302 Database Systems" to "108 Enrolled • Avg Grade B • Pass Rate 88% • Rating 4.5",
                "CS401 Machine Learning" to "85 Enrolled • Avg Grade A- • Pass Rate 94% • Rating 4.9",
                "CS402 Computer Networks" to "105 Enrolled • Avg Grade B+ • Pass Rate 90% • Rating 4.4"
            )
            3 -> listOf(
                "Computers (80 Total)" to "72 In Use • 6 Available • 2 Maintenance • 90% Utilization",
                "Networking Equip. (25 Total)" to "20 In Use • 3 Available • 2 Maintenance • 80% Utilization",
                "Lab Equipment (45 Total)" to "38 In Use • 5 Available • 2 Maintenance • 84% Utilization"
            )
            else -> listOf(
                "Dr. Priya Sharma" to "8 Publications • 124 Citations • 2 Projects • Grants ₹12L",
                "Dr. Meera Nair" to "6 Publications • 98 Citations • 3 Projects • Grants ₹18L",
                "Dr. Arun Kumar" to "5 Publications • 72 Citations • 2 Patents • Grants ₹8L"
            )
        }

        rows.forEach { (title, sub) ->
            val card = HodUiHelpers.createGlassCard(ctx)
            card.addView(HodUiHelpers.titleText(ctx, title, 14f))
            card.addView(HodUiHelpers.subtitleText(ctx, sub, 4))
            binding.listContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
