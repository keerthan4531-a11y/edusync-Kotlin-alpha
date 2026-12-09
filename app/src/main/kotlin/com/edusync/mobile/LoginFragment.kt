package com.edusync.mobile

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.graphics.Outline
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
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
        val squircleProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, logoRadius)
            }
        }
        binding.ivLoginLogo.outlineProvider = squircleProvider
        binding.ivLoginLogo.clipToOutline = true
        binding.ivIntroLogo.outlineProvider = squircleProvider
        binding.ivIntroLogo.clipToOutline = true

        setupSwipeUpIntro()
        PageMotionBlueprint.animateLoginFloatAndSlide(binding.ivIntroLogo, binding.btnSwipeUpCue)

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
        binding.tvSignInHeading.alpha = 0.65f
        binding.tvSignInHeading.animate().alpha(1f).setDuration(160L).start()
    }

    private fun defaultEmailFor(role: UserRole): String = when (role) {
        UserRole.STUDENT -> "student@edusync.edu"
        UserRole.FACULTY -> "faculty@edusync.edu"
        UserRole.HOD -> "hod@edusync.edu"
        UserRole.AI_ADMIN -> "admin@edusync.edu"
    }

    private var chevronAnim: ObjectAnimator? = null
    private var introEntered = false

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipeUpIntro() {
        val density = resources.displayMetrics.density
        val scroll = binding.loginScrollView
        val veil = binding.introVeil

        scroll.scaleX = 0.94f
        scroll.scaleY = 0.94f
        scroll.alpha = 0.35f
        scroll.translationY = 48f * density

        chevronAnim = ObjectAnimator.ofFloat(binding.ivSwipeChevron, View.TRANSLATION_Y, 0f, -6f * density, 0f).apply {
            duration = 1400L
            repeatCount = ObjectAnimator.INFINITE
            start()
        }

        binding.btnSwipeUpCue.setOnClickListener { enterSignIn(0f) }

        var downY = 0f
        var velocityTracker: VelocityTracker? = null
        veil.setOnTouchListener { _, ev ->
            if (introEntered) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(ev)
                    val dy = ev.rawY - downY
                    if (dy <= 0f) {
                        val h = veil.height.coerceAtLeast(1).toFloat()
                        val progress = (-dy / (h * 0.45f)).coerceIn(0f, 1f)
                        veil.translationY = dy
                        veil.scaleX = 1f - (progress * 0.04f)
                        veil.scaleY = 1f - (progress * 0.04f)
                        veil.alpha = 1f - (progress * 0.7f)

                        scroll.scaleX = 0.94f + (0.06f * progress)
                        scroll.scaleY = 0.94f + (0.06f * progress)
                        scroll.alpha = 0.35f + (0.65f * progress)
                        scroll.translationY = (48f * density) * (1f - progress)
                    } else {
                        // Tactile rubber-band downward resistance
                        veil.translationY = dy * 0.22f
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vy = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    val dy = ev.rawY - downY
                    if (dy < -110f * density || vy < -650f) {
                        enterSignIn(vy)
                    } else {
                        springBackIntro()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun springBackIntro() {
        val density = resources.displayMetrics.density
        val spring = SpringForce(0f).apply {
            stiffness = SpringForce.STIFFNESS_MEDIUM
            dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        }
        SpringAnimation(binding.introVeil, DynamicAnimation.TRANSLATION_Y).apply { this.spring = spring }.start()
        binding.introVeil.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240L).start()
        binding.loginScrollView.animate()
            .scaleX(0.94f)
            .scaleY(0.94f)
            .alpha(0.35f)
            .translationY(48f * density)
            .setDuration(260L)
            .start()
    }

    private fun enterSignIn(velocityY: Float) {
        if (introEntered || _binding == null) return
        introEntered = true
        chevronAnim?.cancel()
        Haptics.confirm(binding.root)

        val targetY = -binding.introVeil.height.coerceAtLeast(1000).toFloat()
        SpringAnimation(binding.introVeil, DynamicAnimation.TRANSLATION_Y, targetY).apply {
            setStartVelocity(velocityY)
            spring.stiffness = SpringForce.STIFFNESS_LOW
            spring.dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
            addEndListener { _, _, _, _ ->
                _binding?.introVeil?.visibility = View.GONE
            }
        }.start()
        binding.introVeil.animate().alpha(0f).setDuration(260L).start()

        val settleSpring = SpringForce(1f).apply {
            stiffness = 400f
            dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
        }
        SpringAnimation(binding.loginScrollView, DynamicAnimation.SCALE_X).apply { spring = settleSpring }.start()
        SpringAnimation(binding.loginScrollView, DynamicAnimation.SCALE_Y).apply { spring = settleSpring }.start()
        SpringAnimation(binding.loginScrollView, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring = SpringForce(0f).apply {
                stiffness = 400f
                dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            }
        }.start()
        binding.loginScrollView.animate().alpha(1f).setDuration(240L).start()
    }

    override fun onResume() {
        super.onResume()
        if (!introEntered && chevronAnim?.isPaused == true) {
            chevronAnim?.resume()
        }
    }

    override fun onPause() {
        chevronAnim?.pause()
        super.onPause()
    }

    override fun onDestroyView() {
        chevronAnim?.cancel()
        chevronAnim = null
        super.onDestroyView()
        _binding = null
    }
}
