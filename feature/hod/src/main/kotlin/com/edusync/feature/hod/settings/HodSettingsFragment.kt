package com.edusync.feature.hod.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.HodDepartmentSettings
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodSettingsFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private lateinit var etDeptName: EditText
    private lateinit var etDeptCode: EditText
    private lateinit var etEmail: EditText
    private lateinit var etBuilding: EditText
    private lateinit var etRoom: EditText
    private lateinit var etAcademicYear: EditText

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Department Settings"
        binding.tvSubtitle.text = "Department info, building location & academic year"
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Save All"
        binding.btnAction.setOnClickListener { saveSettings() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        renderForm()
    }

    private fun field(label: String, initialValue: String): EditText {
        val ctx = requireContext()
        binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, label, 8))
        return EditText(ctx).apply {
            setText(initialValue)
            textSize = 14f
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
            setPadding(
                HodUiHelpers.dp(ctx, 14),
                HodUiHelpers.dp(ctx, 10),
                HodUiHelpers.dp(ctx, 14),
                HodUiHelpers.dp(ctx, 10)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = HodUiHelpers.dp(ctx, 4) }
            binding.listContainer.addView(this)
        }
    }

    private fun renderForm() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        val s = HodRepository.settings

        etDeptName = field("Department Name", s.deptName)
        etDeptCode = field("Department Code", s.deptCode)
        etEmail = field("Contact Email", s.email)
        etBuilding = field("Building", s.building)
        etRoom = field("Room Number", s.room)
        etAcademicYear = field("Current Academic Year", s.academicYear)

        val resetBtn = HodUiHelpers.createPill(ctx, "Reset Defaults", selected = false) {
            HodRepository.resetSettings()
            renderForm()
            GlassToast.show(ctx, "Settings reset to defaults")
        }
        (resetBtn.layoutParams as LinearLayout.LayoutParams).topMargin = HodUiHelpers.dp(ctx, 16)
        binding.listContainer.addView(resetBtn)
    }

    private fun saveSettings() {
        HodRepository.updateSettings(
            HodDepartmentSettings(
                deptName = etDeptName.text.toString().trim(),
                deptCode = etDeptCode.text.toString().trim(),
                email = etEmail.text.toString().trim(),
                building = etBuilding.text.toString().trim(),
                room = etRoom.text.toString().trim(),
                academicYear = etAcademicYear.text.toString().trim()
            )
        )
        GlassToast.show(requireContext(), "Department settings saved")
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
