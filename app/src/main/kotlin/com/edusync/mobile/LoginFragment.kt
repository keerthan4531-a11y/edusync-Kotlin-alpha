package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.FragmentLoginBinding

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val roles = listOf(
        UserRole.STUDENT,
        UserRole.FACULTY,
        UserRole.HOD,
        UserRole.AI_ADMIN
    )
    private var selectedRole: UserRole = UserRole.STUDENT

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

        // Update live appearance preview pill label
        binding.tvLoginStyleLabel.text = when (ThemeManager.getUiStyle(requireContext())) {
            ThemeManager.UiStyle.LIQUID_GLASS -> "Liquid Glass"
            ThemeManager.UiStyle.LIQUID_GLASS_BLACK -> "Liquid Black"
            ThemeManager.UiStyle.NEUMORPHISM_2_DARK -> "Neumorphism 2.0"
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> "Ceramic Light"
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> "Obsidian Dark"
        }
        binding.btnLoginAppearance.setOnClickListener {
            QuickControlBottomSheet().show(parentFragmentManager, "login_appearance")
        }

        // Sleek segmented role switcher
        binding.roleChipTrack.setChips(
            labels = listOf("Student", "Faculty", "HOD", "AI Admin"),
            initialIndex = 0
        ) { index ->
            selectedRole = roles.getOrElse(index) { UserRole.STUDENT }
            bindSelectedRoleCopy(selectedRole)
        }
        bindSelectedRoleCopy(selectedRole)

        binding.btnSignIn.setOnClickListener {
            val typedEmail = binding.etEmail.text?.toString()?.trim().orEmpty()
            if (typedEmail.isNotEmpty() && !SessionRepository.isValidLoginEmail(typedEmail)) {
                GlassToast.show(requireContext(), "Enter a valid institutional email address")
                return@setOnClickListener
            }
            val email = typedEmail.ifEmpty { defaultEmailFor(selectedRole) }
            SessionRepository.signInAs(selectedRole, email)
            GlassToast.show(requireContext(), "Welcome to ${selectedRole.displayName} Portal")
        }

        binding.btnInstantDemo.setOnClickListener {
            SessionRepository.signInAs(selectedRole)
            GlassToast.show(requireContext(), "Signed in as ${selectedRole.displayName}")
        }
    }

    private fun bindSelectedRoleCopy(role: UserRole) {
        binding.tvSignInHeading.text = "${role.displayName} Sign In"
        binding.etEmail.hint = defaultEmailFor(role)
        binding.btnSignIn.text = "Continue as ${role.displayName}"
        binding.tvRoleTagline.text = when (role) {
            UserRole.STUDENT -> "Master skills, track stages, and accelerate your career."
            UserRole.FACULTY -> "Command classrooms, grade submissions, and teach with AI."
            UserRole.HOD -> "Department analytics, curriculum oversight, and approvals."
            UserRole.AI_ADMIN -> "Orchestrate multi-tier models, routing, and live telemetry."
        }
    }

    private fun defaultEmailFor(role: UserRole): String = when (role) {
        UserRole.STUDENT -> "student@edusync.edu"
        UserRole.FACULTY -> "faculty@edusync.edu"
        UserRole.HOD -> "hod@edusync.edu"
        UserRole.AI_ADMIN -> "admin@edusync.edu"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
