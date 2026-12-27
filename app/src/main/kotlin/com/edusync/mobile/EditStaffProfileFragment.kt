package com.edusync.mobile

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.UserRole
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.mobile.databinding.FragmentEditStaffProfileBinding
import kotlinx.coroutines.launch

class EditStaffProfileFragment : Fragment() {

    private var _binding: FragmentEditStaffProfileBinding? = null
    private val binding get() = _binding!!
    private var isSaving = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditStaffProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val user = SessionRepository.session.value
        val acad = SessionRepository.academicProfile.value

        binding.tvEditStaffIdLabel.text = if (user?.role == UserRole.HOD) "EMPLOYEE ID" else "STAFF ID"
        binding.etStaffName.setText(user?.name.orEmpty())
        binding.etStaffId.setText(acad.registerNumber)
        binding.etStaffDesignation.setText(acad.year.ifBlank { user?.role?.displayName.orEmpty() })
        binding.etStaffDepartment.setText(acad.department.ifBlank { user?.departmentName.orEmpty() })
        binding.etStaffPhone.setText(acad.phone)
        binding.etStaffEmail.setText(user?.email.orEmpty())
        binding.etStaffBio.setText(acad.bio)
        binding.etStaffSkills.setText(acad.skills)
        binding.etStaffGithub.setText(acad.github)
        binding.etStaffLinkedin.setText(acad.linkedin)

        fun updateSkillsCounter(raw: String) {
            binding.tvStaffSkillsCount.text = "${parseSkillsList(raw).size} / 25"
        }
        updateSkillsCounter(acad.skills)
        binding.etStaffSkills.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding != null) updateSkillsCounter(s?.toString().orEmpty())
            }
        })

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )

        binding.btnSaveStaffProfile.setOnClickListener {
            if (isSaving) return@setOnClickListener
            val name = binding.etStaffName.text?.toString()?.trim().orEmpty()
            val staffId = binding.etStaffId.text?.toString()?.trim()?.uppercase().orEmpty()
            val designation = binding.etStaffDesignation.text?.toString()?.trim().orEmpty()
            val dept = binding.etStaffDepartment.text?.toString()?.trim().orEmpty()
            val phone = binding.etStaffPhone.text?.toString()?.trim().orEmpty()
            val email = binding.etStaffEmail.text?.toString()?.trim()?.lowercase().orEmpty()
            val bio = binding.etStaffBio.text?.toString()?.trim().orEmpty()
            val skillsList = parseSkillsList(binding.etStaffSkills.text?.toString().orEmpty())
            val github = binding.etStaffGithub.text?.toString()?.trim().orEmpty()
            val linkedin = binding.etStaffLinkedin.text?.toString()?.trim().orEmpty()

            when {
                !StudentUiLogic.isValidName(name) -> {
                    GlassToast.show(requireContext(), "Enter your full name (at least 2 characters)")
                }
                staffId.isNotEmpty() && (staffId.length < 3 || staffId.length > 32 || !staffId.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '/' }) -> {
                    GlassToast.show(requireContext(), "Enter a valid ID (3–32 chars)")
                }
                !StudentUiLogic.isValidEmail(email) -> {
                    GlassToast.show(requireContext(), "Enter a valid email address")
                }
                !StudentUiLogic.isValidOptionalPhone(phone) -> {
                    GlassToast.show(requireContext(), "Enter a valid phone number (7–15 digits)")
                }
                !StudentUiLogic.isValidOptionalHttpsUrl(github) -> {
                    GlassToast.show(requireContext(), "GitHub URL must start with https://")
                }
                !StudentUiLogic.isValidOptionalHttpsUrl(linkedin) -> {
                    GlassToast.show(requireContext(), "LinkedIn URL must start with https://")
                }
                else -> {
                    isSaving = true
                    binding.btnSaveStaffProfile.isEnabled = false
                    binding.btnSaveStaffProfile.text = "Saving..."
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = SessionRepository.updateProfileRemote(
                            name = name,
                            email = email,
                            registerNumber = staffId,
                            year = designation,
                            department = dept,
                            phone = phone,
                            bio = bio,
                            skills = skillsList,
                            github = github,
                            linkedin = linkedin
                        )
                        if (_binding == null) return@launch
                        isSaving = false
                        binding.btnSaveStaffProfile.isEnabled = true
                        binding.btnSaveStaffProfile.text = "Save Changes"
                        res.onSuccess {
                            GlassToast.show(requireContext(), "Profile updated!")
                            parentFragmentManager.popBackStack()
                        }.onFailure { err ->
                            val cleanMsg = err.message?.substringAfter(": ")?.ifBlank { null }
                                ?: "Failed to update profile"
                            GlassToast.show(requireContext(), cleanMsg)
                        }
                    }
                }
            }
        }
    }

    private fun parseSkillsList(raw: String): List<String> = raw
        .split(",", "•", "|", "\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(25)

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
