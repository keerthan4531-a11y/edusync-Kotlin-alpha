package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentEditProfileBinding

class EditProfileFragment : Fragment() {

    private var _binding: FragmentEditProfileBinding? = null
    private val binding get() = _binding!!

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
        binding.etPhone.setText(acad.phone)
        binding.etBio.setText(acad.bio)
        binding.etGithub.setText(acad.github)
        binding.etLinkedin.setText(acad.linkedin)
        binding.etSkills.setText(acad.skills)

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
            minBottomPad = (108 * density).toInt()
        )

        binding.btnSaveProfile.setOnClickListener {
            val name = binding.etName.text?.toString()?.trim().orEmpty()
            val phone = binding.etPhone.text?.toString()?.trim().orEmpty()
            val bio = binding.etBio.text?.toString()?.trim().orEmpty()
            val github = binding.etGithub.text?.toString()?.trim().orEmpty()
            val linkedin = binding.etLinkedin.text?.toString()?.trim().orEmpty()
            val skills = binding.etSkills.text?.toString()?.trim().orEmpty()

            when {
                !StudentUiLogic.isValidName(name) -> {
                    GlassToast.show(requireContext(), "Enter your full name (at least 2 characters)")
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
                    SessionRepository.updateProfile(
                        name = name,
                        phone = phone,
                        bio = bio,
                        github = github,
                        linkedin = linkedin,
                        skills = skills
                    )
                    GlassToast.show(requireContext(), "Profile updated!")
                    parentFragmentManager.popBackStack()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
