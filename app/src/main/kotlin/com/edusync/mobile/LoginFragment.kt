package com.edusync.mobile

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.StudentRepository
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.FragmentLoginBinding
import kotlinx.coroutines.launch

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
    private var isPasswordVisible: Boolean = false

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
            val typedPassword = binding.etPassword.text?.toString().orEmpty()
            if (typedEmail.isEmpty()) {
                GlassToast.show(requireContext(), "Enter your institutional email")
                return@setOnClickListener
            }
            if (!SessionRepository.isValidLoginEmail(typedEmail)) {
                GlassToast.show(requireContext(), "Enter a valid institutional email address")
                return@setOnClickListener
            }
            if (typedPassword.isEmpty()) {
                GlassToast.show(requireContext(), "Enter your password to sign in")
                return@setOnClickListener
            }

            binding.btnSignIn.isEnabled = false
            binding.btnSignIn.text = "Signing in..."
            viewLifecycleOwner.lifecycleScope.launch {
                val result = SessionRepository.signInWithBackend(
                    typedEmail,
                    typedPassword,
                    expectedRole = selectedRole
                )
                if (!isAdded || _binding == null) return@launch
                binding.btnSignIn.isEnabled = true
                bindSelectedRoleCopy(selectedRole)
                result.onSuccess { user ->
                    EduSyncApp.attachE2eeKeysForUser(requireContext(), user.id)
                    com.edusync.core.data.remote.E2eeCrypto.publicKeyBase64()?.let { pub ->
                        viewLifecycleOwner.lifecycleScope.launch {
                            com.edusync.core.data.remote.EduSyncApiClient.registerPublicKey(pub)
                        }
                    }
                    LiveSyncCoordinator.startIfAuthenticated(forceRestartWs = true)
                    LiveSyncCoordinator.syncAllNow()
                    GlassToast.show(requireContext(), "Welcome, ${user.name} (${user.role.displayName})")
                }.onFailure { err ->
                    val msg = err.message?.substringAfter(": ")?.ifBlank { "Sign in failed" } ?: "Sign in failed"
                    GlassToast.show(requireContext(), msg)
                }
            }
        }

        // Show / hide password eye toggle
        binding.btnTogglePassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            val selection = binding.etPassword.selectionEnd.coerceAtLeast(0)
            val savedTypeface = binding.etPassword.typeface
            binding.etPassword.inputType = if (isPasswordVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            binding.etPassword.typeface = savedTypeface
            binding.etPassword.setSelection(selection.coerceAtMost(binding.etPassword.text?.length ?: 0))
            binding.btnTogglePassword.setImageResource(
                if (isPasswordVisible) com.edusync.core.designsystem.R.drawable.ic_eye_open
                else com.edusync.core.designsystem.R.drawable.ic_eye_off
            )
        }
    }

    private fun bindSelectedRoleCopy(role: UserRole) {
        binding.tvSignInHeading.text = "${role.displayName} Sign In"
        binding.etEmail.hint = defaultEmailFor(role)
        binding.btnSignIn.text = "Continue"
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
