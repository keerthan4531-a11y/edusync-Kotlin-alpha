package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.FragmentLoginBinding

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnSignIn.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
                .ifEmpty { "student@edusync.edu" }
            SessionRepository.signInAs(UserRole.STUDENT, email)
        }

        binding.btnRoleStudent.setOnClickListener {
            SessionRepository.signInAs(UserRole.STUDENT)
            GlassToast.show(requireContext(), "Signed in as Student")
        }
        binding.btnRoleFaculty.setOnClickListener {
            SessionRepository.signInAs(UserRole.FACULTY)
            GlassToast.show(requireContext(), "Signed in as Faculty")
        }
        binding.btnRoleHod.setOnClickListener {
            SessionRepository.signInAs(UserRole.HOD)
            GlassToast.show(requireContext(), "Signed in as HOD")
        }
        binding.btnRoleAdmin.setOnClickListener {
            SessionRepository.signInAs(UserRole.AI_ADMIN)
            GlassToast.show(requireContext(), "Signed in as AI Admin")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
