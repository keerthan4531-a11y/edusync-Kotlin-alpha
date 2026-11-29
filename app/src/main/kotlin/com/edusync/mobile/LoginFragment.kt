package com.edusync.mobile

import android.graphics.Outline
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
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

        // Concentric squircle clipping on brand mark inside 76dp ceramic/glass pedestal
        val logoRadius = 14f * resources.displayMetrics.density
        binding.ivLoginLogo.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, logoRadius)
            }
        }
        binding.ivLoginLogo.clipToOutline = true

        // Update live appearance preview pill label
        binding.tvLoginStyleLabel.text = when (ThemeManager.getUiStyle(requireContext())) {
            ThemeManager.UiStyle.LIQUID_GLASS -> "Liquid Glass"
            ThemeManager.UiStyle.NEUMORPHISM_LIGHT -> "Ceramic Light"
            ThemeManager.UiStyle.NEUMORPHISM_DARK -> "Obsidian Dark"
        }
        binding.btnLoginAppearance.setOnClickListener {
            QuickControlBottomSheet().show(parentFragmentManager, "login_appearance")
        }

        // Sleek segmented jelly-spring role switcher
        binding.roleChipTrack.setChips(
            labels = listOf("Student", "Faculty", "HOD", "AI Admin"),
            initialIndex = 0
        ) { index ->
            selectedRole = roles.getOrElse(index) { UserRole.STUDENT }
            bindSelectedRoleCopy(selectedRole)
        }
        bindSelectedRoleCopy(selectedRole)

        binding.btnSignIn.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
                .ifEmpty { defaultEmailFor(selectedRole) }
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
