package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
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

        binding.btnBackProfile.setOnClickListener { parentFragmentManager.popBackStack() }

        binding.btnSaveProfile.setOnClickListener {
            SessionRepository.updateProfile(
                name = binding.etName.text?.toString()?.trim().orEmpty().ifEmpty { user?.name.orEmpty() },
                phone = binding.etPhone.text?.toString()?.trim().orEmpty(),
                bio = binding.etBio.text?.toString()?.trim().orEmpty(),
                github = binding.etGithub.text?.toString()?.trim().orEmpty(),
                linkedin = binding.etLinkedin.text?.toString()?.trim().orEmpty(),
                skills = binding.etSkills.text?.toString()?.trim().orEmpty()
            )
            GlassToast.show(requireContext(), "Profile updated!")
            parentFragmentManager.popBackStack()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
