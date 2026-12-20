package com.edusync.mobile

import android.os.Bundle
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
                val result = SessionRepository.signInWithBackend(typedEmail, typedPassword)
                if (!isAdded || _binding == null) return@launch
                binding.btnSignIn.isEnabled = true
                bindSelectedRoleCopy(selectedRole)
                result.onSuccess { user ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        StudentRepository.syncFromBackend()
                        ClassroomRepository.syncFromBackend()
                        MailAndNotifRepository.syncFromBackend()
                        Stage3Repository.syncFromBackend()
                        Stage4Repository.syncFromBackend()
                        FacultyRepository.syncFromBackend()
                        HodRepository.syncFromBackend()
                        EduSyncWsClient.start { eventType ->
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                when (eventType) {
                                    "MAIL_NEW" -> MailAndNotifRepository.syncFromBackend()
                                    "ANNOUNCEMENT_NEW", "ASSIGNMENT_GRADED" -> {
                                        ClassroomRepository.syncFromBackend()
                                        SessionRepository.restoreRemoteSessionIfPresent()
                                    }
                                }
                            }
                        }
                    }
                    GlassToast.show(requireContext(), "Welcome, ${user.name} (${user.role.displayName})")
                }.onFailure { err ->
                    val msg = err.message?.substringAfter(": ")?.ifBlank { "Sign in failed" } ?: "Sign in failed"
                    GlassToast.show(requireContext(), msg)
                }
            }
        }

        // Forgot Password / Reset Token flow
        binding.btnInstantDemo.visibility = View.VISIBLE
        binding.btnInstantDemo.text = "Forgot Password?"
        binding.btnInstantDemo.setOnClickListener {
            showForgotPasswordDialog()
        }
    }

    private fun showForgotPasswordDialog() {
        val ctx = requireContext()
        val sheet = com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.newInstance(
            title = "Forgot Password",
            subtitle = "Request a password reset token or enter an existing reset token.",
            fields = listOf(
                com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.FieldSpec(
                    key = "email",
                    hint = "Enter your institutional email",
                    initialValue = binding.etEmail.text?.toString()?.trim().orEmpty(),
                    isEmail = true
                )
            ),
            primaryLabel = "Send Reset Request",
            secondaryLabel = "Have Reset Token?"
        )
        sheet.onSubmit = { values ->
            val email = values["email"]?.trim().orEmpty()
            if (email.isBlank()) {
                GlassToast.show(ctx, "Enter your email")
                false
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    com.edusync.core.data.remote.EduSyncApiClient.forgotPassword(email)
                        .onSuccess { msg -> GlassToast.show(ctx, msg) }
                        .onFailure { GlassToast.show(ctx, it.message ?: "Request failed") }
                }
                true
            }
        }
        sheet.onSecondaryAction = {
            if (isAdded) showResetWithTokenDialog()
        }
        sheet.show(parentFragmentManager, "forgot_password_sheet")
    }

    private fun showResetWithTokenDialog() {
        val ctx = requireContext()
        val sheet = com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.newInstance(
            title = "Reset Password",
            subtitle = "Enter the reset token and choose a new password (min 6 characters).",
            fields = listOf(
                com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.FieldSpec(
                    key = "token",
                    hint = "Reset Token"
                ),
                com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.FieldSpec(
                    key = "password",
                    hint = "New Password (min 6 chars)",
                    isPassword = true
                )
            ),
            primaryLabel = "Reset Password"
        )
        sheet.onSubmit = { values ->
            val tok = values["token"]?.trim().orEmpty()
            val pwd = values["password"].orEmpty()
            if (tok.isBlank() || pwd.length < 6) {
                GlassToast.show(ctx, "Enter valid token and 6+ char password")
                false
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    com.edusync.core.data.remote.EduSyncApiClient.resetPasswordWithToken(tok, pwd)
                        .onSuccess { msg -> GlassToast.show(ctx, msg) }
                        .onFailure { GlassToast.show(ctx, it.message ?: "Reset failed") }
                }
                true
            }
        }
        sheet.show(parentFragmentManager, "reset_password_sheet")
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
