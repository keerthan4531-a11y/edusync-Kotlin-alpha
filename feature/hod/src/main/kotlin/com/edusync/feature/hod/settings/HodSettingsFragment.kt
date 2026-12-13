package com.edusync.feature.hod.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding
import kotlinx.coroutines.launch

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

        binding.btnBack.visibility = View.GONE
        binding.emptyListState.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrList) {
            HodRepository.refreshFromSync()
        }

        findAncestorScrollView(binding.listContainer)?.let { scroll ->
            val baseBottom = scroll.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
                val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
                val pad = if (ime.bottom > 0) ime.bottom + HodUiHelpers.dp(v.context, 14) else baseBottom
                v.updatePadding(bottom = pad)
                insets
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HodRepository.settingsState.collect {
                    renderForm()
                }
            }
        }
    }

    private fun findAncestorScrollView(view: View): ScrollView? {
        var parent = view.parent
        while (parent is View) {
            if (parent is ScrollView) return parent
            parent = parent.parent
        }
        return null
    }

    private fun field(label: String, initialValue: String): EditText {
        val ctx = requireContext()
        binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, label, 8))
        return EditText(ctx).apply {
            setText(initialValue)
            textSize = 14f
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
            setPadding(
                HodUiHelpers.dp(ctx, 16),
                HodUiHelpers.dp(ctx, 12),
                HodUiHelpers.dp(ctx, 16),
                HodUiHelpers.dp(ctx, 12)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = HodUiHelpers.dp(ctx, 6) }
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
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun saveSettings() {
        val deptName = etDeptName.text.toString().trim()
        val deptCode = etDeptCode.text.toString().trim().uppercase()
        val email = etEmail.text.toString().trim()
        val building = etBuilding.text.toString().trim()
        val room = etRoom.text.toString().trim()
        val academicYear = etAcademicYear.text.toString().trim()

        if (deptName.isEmpty() || deptCode.isEmpty() || academicYear.isEmpty()) {
            GlassToast.show(requireContext(), "Department name, code & year are required")
            return
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            GlassToast.show(requireContext(), "Enter a valid contact email")
            return
        }

        HodRepository.updateSettings(
            HodRepository.settings.copy(
                deptName = deptName,
                deptCode = deptCode,
                email = email,
                building = building.ifEmpty { "Tech Block A" },
                room = room.ifEmpty { "A-401" },
                academicYear = academicYear
            )
        )
        GlassToast.show(requireContext(), "Department settings saved")
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
