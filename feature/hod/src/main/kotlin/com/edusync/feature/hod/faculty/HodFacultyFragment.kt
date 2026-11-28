package com.edusync.feature.hod.faculty

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodFacultyFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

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
        binding.tvTitle.text = "Faculty Management"
        binding.tvSubtitle.text = "Members, workload & performance ratings"
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search faculty name or email..."
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Faculty"
        binding.btnAction.setOnClickListener { showAddFacultyDialog() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderFaculty()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderFaculty()
    }

    private fun renderFaculty() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val list = HodRepository.faculty().filter {
            searchQuery.isEmpty() ||
                it.name.contains(searchQuery, ignoreCase = true) ||
                it.email.contains(searchQuery, ignoreCase = true)
        }

        list.forEach { member ->
            val card = HodUiHelpers.createGlassCard(ctx)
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
                    "Rating: ${member.rating}/5.0  •  Workload: ${member.workloadPercent}%",
                    4
                )
            )
            binding.listContainer.addView(card)
        }
    }

    private fun showAddFacultyDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(ctx).apply { hint = "Faculty Name (e.g., Dr. Kavitha Rao)" }
        val etEmail = EditText(ctx).apply { hint = "Email (e.g., kavitha@edusync.edu)" }
        layout.addView(etName)
        layout.addView(etEmail)

        AlertDialog.Builder(ctx)
            .setTitle("Add New Faculty")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val name = etName.text.toString().trim()
                val email = etEmail.text.toString().trim().ifEmpty { "faculty@edusync.edu" }
                if (name.isNotEmpty()) {
                    HodRepository.addFaculty(name, email)
                    renderFaculty()
                    GlassToast.show(ctx, "Added $name")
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
