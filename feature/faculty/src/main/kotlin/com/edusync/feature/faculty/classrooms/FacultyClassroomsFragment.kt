package com.edusync.feature.faculty.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyClassroomsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Faculty Classrooms"
        binding.tvSubtitle.text = "Manage courses, join codes & assignments"
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Create"
        binding.btnAction.setOnClickListener {
            CreateClassroomBottomSheet { renderClassrooms() }
                .show(parentFragmentManager, "CreateClassroomBottomSheet")
        }
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        renderClassrooms()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderClassrooms()
    }

    private fun renderClassrooms() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        val classrooms = FacultyRepository.classrooms()

        classrooms.forEach { cls ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener {
                    FacultyUiHelpers.navigateTo(
                        this@FacultyClassroomsFragment,
                        FacultyClassroomDetailFragment.newInstance(cls.id)
                    )
                }
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(FacultyUiHelpers.titleText(ctx, cls.name, 16f))
            titleCol.addView(FacultyUiHelpers.subtitleText(ctx, cls.subject, 2))

            val codeBadge = TextView(ctx).apply {
                text = "Code: ${cls.code}"
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                setPadding(
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5),
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5)
                )
            }

            topRow.addView(titleCol)
            topRow.addView(codeBadge)
            card.addView(topRow)

            if (cls.description.isNotEmpty()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, cls.description, 8))
            }

            val metrics = TextView(ctx).apply {
                text = "${cls.studentCount} Students  •  ${cls.assignmentCount} Assignments"
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = FacultyUiHelpers.dp(ctx, 10) }
            }
            card.addView(metrics)
            binding.listContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
