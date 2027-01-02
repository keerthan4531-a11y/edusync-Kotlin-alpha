package com.edusync.feature.stage4.jobs

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.BottomSheetJobDetailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Full untruncated detail reader for a Stage 4 JobOpeningItem.
 * Displays strictly real model fields (`role`, `company`, `location`, `packageLpa`, `skillsRequired`, `matchScore`, `applied`).
 */
class JobDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetJobDetailBinding? = null
    private val binding get() = _binding!!

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetJobDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { _binding != null && isAdded }

        val id = arguments?.getString(ARG_ID).orEmpty()
        val role = arguments?.getString(ARG_ROLE).orEmpty()
        val company = arguments?.getString(ARG_COMPANY).orEmpty()
        val location = arguments?.getString(ARG_LOCATION).orEmpty()
        val packageLpa = arguments?.getString(ARG_PACKAGE).orEmpty()
        val skills = arguments?.getString(ARG_SKILLS).orEmpty()
        val matchScore = arguments?.getInt(ARG_MATCH, 0) ?: 0
        var applied = arguments?.getBoolean(ARG_APPLIED, false) ?: false
        var saved = arguments?.getBoolean(ARG_SAVED, false) ?: false

        binding.tvDetailJobRole.text = role
        binding.tvDetailJobCompany.text = company

        if (matchScore > 0) {
            binding.tvDetailJobMatch.text = "$matchScore% match"
            binding.tvDetailJobMatch.visibility = View.VISIBLE
        } else {
            binding.tvDetailJobMatch.visibility = View.GONE
        }

        if (location.isNotEmpty()) {
            binding.tvDetailJobLocation.text = location
            binding.tvDetailJobLocation.visibility = View.VISIBLE
        } else {
            binding.tvDetailJobLocation.visibility = View.GONE
        }

        if (packageLpa.isNotEmpty()) {
            binding.tvDetailJobPackage.text = packageLpa
            binding.tvDetailJobPackage.visibility = View.VISIBLE
        } else {
            binding.tvDetailJobPackage.visibility = View.GONE
        }

        if (skills.isNotEmpty()) {
            binding.tvDetailSkillsLabel.visibility = View.VISIBLE
            binding.tvDetailJobSkills.text = skills
            binding.tvDetailJobSkills.visibility = View.VISIBLE
        } else {
            binding.tvDetailSkillsLabel.visibility = View.GONE
            binding.tvDetailJobSkills.visibility = View.GONE
        }

        fun applyBtnUi() {
            if (applied) {
                binding.btnDetailApplyJob.text = "Applied"
                binding.btnDetailApplyJob.isEnabled = false
                binding.btnDetailApplyJob.isClickable = false
                binding.btnDetailApplyJob.setBackgroundResource(R.drawable.bg_s4_pill_applied)
                binding.btnDetailApplyJob.setTextColor(Color.parseColor("#22C55E"))
            } else {
                binding.btnDetailApplyJob.text = "Apply Now"
                binding.btnDetailApplyJob.isEnabled = true
                binding.btnDetailApplyJob.isClickable = true
                binding.btnDetailApplyJob.setBackgroundResource(R.drawable.bg_s4_cta_white)
                binding.btnDetailApplyJob.setTextColor(Color.parseColor("#090D16"))
            }
        }
        applyBtnUi()

        fun saveBtnUi() {
            if (saved) {
                binding.btnDetailSaveJob.text = "Saved"
                binding.btnDetailSaveJob.setBackgroundResource(R.drawable.bg_s4_chip_selected)
                binding.btnDetailSaveJob.setTextColor(Color.WHITE)
            } else {
                binding.btnDetailSaveJob.text = "Save"
                binding.btnDetailSaveJob.setBackgroundResource(R.drawable.bg_s4_chip_unselected)
                binding.btnDetailSaveJob.setTextColor(Color.parseColor("#CBD5E1"))
            }
        }
        saveBtnUi()

        binding.btnDetailSaveJob.setOnClickListener {
            saved = !saved
            saveBtnUi()
            onSaveToggled?.invoke(id, saved)
            GlassToast.show(requireContext(), if (saved) "Saved job" else "Removed from Saved")
        }

        binding.btnDetailApplyJob.setOnClickListener {
            if (applied) return@setOnClickListener
            Stage4Repository.applyJob(id)
            applied = true
            applyBtnUi()
            GlassToast.show(requireContext(), "Applied to $company")
        }
    }

    var onSaveToggled: ((jobId: String, saved: Boolean) -> Unit)? = null

    override fun onDestroyView() {
        onSaveToggled = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_ROLE = "arg_role"
        private const val ARG_COMPANY = "arg_company"
        private const val ARG_LOCATION = "arg_location"
        private const val ARG_PACKAGE = "arg_package"
        private const val ARG_SKILLS = "arg_skills"
        private const val ARG_MATCH = "arg_match"
        private const val ARG_APPLIED = "arg_applied"
        private const val ARG_SAVED = "arg_saved"

        fun newInstance(
            id: String,
            role: String,
            company: String,
            location: String,
            packageLpa: String,
            skills: String,
            matchScore: Int,
            applied: Boolean,
            saved: Boolean = false
        ) = JobDetailBottomSheet().apply {
            arguments = bundleOf(
                ARG_ID to id,
                ARG_ROLE to role,
                ARG_COMPANY to company,
                ARG_LOCATION to location,
                ARG_PACKAGE to packageLpa,
                ARG_SKILLS to skills,
                ARG_MATCH to matchScore,
                ARG_APPLIED to applied,
                ARG_SAVED to saved
            )
        }
    }
}
