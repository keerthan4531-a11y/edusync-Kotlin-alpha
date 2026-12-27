package com.edusync.feature.student.profile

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
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentEditProfileBinding
import kotlinx.coroutines.launch

class EditProfileFragment : Fragment() {

    private var _binding: FragmentEditProfileBinding? = null
    private val binding get() = _binding!!
    private var isSaving = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val user = SessionRepository.session.value
        val acad = SessionRepository.academicProfile.value

        binding.etName.setText(user?.name.orEmpty())
        binding.etRegisterNumber.setText(acad.registerNumber.ifBlank { acad.studentId })
        binding.etYear.setText(acad.year)
        binding.etDepartment.setText(acad.department.ifBlank { user?.departmentName.orEmpty() })
        binding.etPhone.setText(acad.phone)
        binding.etEmail.setText(user?.email.orEmpty())
        binding.etBio.setText(acad.bio)
        binding.etSkills.setText(acad.skills)
        binding.etGithub.setText(acad.github)
        binding.etLinkedin.setText(acad.linkedin)

        fun updateSkillsCounter(raw: String) {
            val count = parseSkillsList(raw).size
            binding.tvSkillsCount.text = "$count / 25"
        }
        updateSkillsCounter(acad.skills)
        binding.etSkills.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding != null) updateSkillsCounter(s?.toString().orEmpty())
            }
        })

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackProfile.visibility = View.GONE
        } else {
            binding.btnBackProfile.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )

        binding.btnSaveProfile.setOnClickListener {
            if (isSaving) return@setOnClickListener
            val name = binding.etName.text?.toString()?.trim().orEmpty()
            val regNo = binding.etRegisterNumber.text?.toString()?.trim()?.uppercase().orEmpty()
            val year = binding.etYear.text?.toString()?.trim().orEmpty()
            val dept = binding.etDepartment.text?.toString()?.trim().orEmpty()
            val phone = binding.etPhone.text?.toString()?.trim().orEmpty()
            val email = binding.etEmail.text?.toString()?.trim()?.lowercase().orEmpty()
            val bio = binding.etBio.text?.toString()?.trim().orEmpty()
            val rawSkills = binding.etSkills.text?.toString()?.trim().orEmpty()
            val skillsList = parseSkillsList(rawSkills)
            val github = binding.etGithub.text?.toString()?.trim().orEmpty()
            val linkedin = binding.etLinkedin.text?.toString()?.trim().orEmpty()

            when {
                !StudentUiLogic.isValidName(name) -> {
                    GlassToast.show(requireContext(), "Enter your full name (at least 2 characters)")
                }
                regNo.isNotEmpty() && (regNo.length < 3 || regNo.length > 32 || !regNo.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '/' }) -> {
                    GlassToast.show(requireContext(), "Enter a valid register number (3–32 chars)")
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
                    binding.btnSaveProfile.isEnabled = false
                    binding.btnSaveProfile.text = "Saving..."
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = SessionRepository.updateProfileRemote(
                            name = name,
                            email = email,
                            registerNumber = regNo,
                            year = year,
                            department = dept,
                            phone = phone,
                            bio = bio,
                            skills = skillsList,
                            github = github,
                            linkedin = linkedin
                        )
                        if (_binding == null) return@launch
                        isSaving = false
                        binding.btnSaveProfile.isEnabled = true
                        binding.btnSaveProfile.text = "Save Changes"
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
