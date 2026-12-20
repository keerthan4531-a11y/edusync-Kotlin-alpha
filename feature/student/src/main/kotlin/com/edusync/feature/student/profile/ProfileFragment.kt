package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentProfileBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.settings.SettingsFragment
import com.edusync.feature.student.settings.UiAppearanceFragment
import com.edusync.feature.student.stages.LearningPathFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.NumberFormat

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private var renderedSkills: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.xpRingProfile.setStrokeWidthDp(5.5f)
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )
        binding.tvCurrentEngineMeta.text =
            "${ThemeManager.getUiStyle(ctx).title}  •  ${AdaptiveUiEngine.getActiveTier(ctx).badgeLabel}"

        val open: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        binding.btnEditProfile.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(EditProfileFragment(), "edit_profile")
        }

        binding.btnOpenNotifications.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(NotificationsFragment(), "notifications")
        }

        binding.btnOpenLearningPath.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(LearningPathFragment(), "learning_path")
        }

        binding.btnOpenAcademics.setOnClickListener {
            Haptics.nav(it, dragging = false)
            StudentAcademicsBottomSheet().show(childFragmentManager, "student_academics")
        }

        binding.btnOpenShopCerts.setOnClickListener {
            Haptics.nav(it, dragging = false)
            ShopAndCertBottomSheet().show(childFragmentManager, "shop_and_certs")
        }

        binding.btnOpenCampusExtras.setOnClickListener {
            Haptics.nav(it, dragging = false)
            CampusExtrasBottomSheet().show(childFragmentManager, "campus_extras")
        }

        binding.btnChangePassword.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showChangePasswordDialog()
        }

        binding.btnActiveSessions.setOnClickListener {
            Haptics.nav(it, dragging = false)
            ActiveSessionsBottomSheet().show(childFragmentManager, "active_sessions")
        }

        binding.btnOpenAppearance.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(UiAppearanceFragment(), "ui_appearance")
        }

        binding.btnOpenSettings.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(SettingsFragment(), "settings")
        }

        listOf(
            binding.btnEditProfile,
            binding.btnOpenNotifications,
            binding.btnOpenLearningPath,
            binding.btnOpenAcademics,
            binding.btnOpenShopCerts,
            binding.btnOpenCampusExtras,
            binding.btnChangePassword,
            binding.btnActiveSessions,
            binding.btnOpenAppearance,
            binding.btnOpenSettings
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        binding.btnSignOutProfile.setOnClickListener {
            Haptics.confirm(it)
            GlassToast.show(requireContext(), "Signed out")
            SessionRepository.signOut()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(SessionRepository.session, SessionRepository.academicProfile) { user, acad ->
                    user to acad
                }.collect { (user, acad) ->
                    if (user != null) {
                        val nf = NumberFormat.getInstance()
                        binding.tvAvatarInitial.text = user.name.firstOrNull()?.uppercase() ?: "S"
                        binding.tvProfileName.text = user.name
                        binding.tvProfileMeta.text = "${user.role.displayName}  •  ${user.departmentName}"
                        binding.tvProfileBio.text = acad.bio.ifBlank { "Focused on continuous learning & projects" }
                        UiMotionKit.animateNumberCountUp(binding.tvProfileXp, user.xp)
                        UiMotionKit.animateNumberCountUp(binding.tvProfileCoins, user.coins)
                        UiMotionKit.animateNumberCountUp(binding.tvProfileStreak, user.currentStreak, suffix = "d", useGrouping = false)

                        val progress = StudentUiLogic.computeLevelProgress(user.xp, minPercent = 6)
                        binding.tvProfileLevelLabel.text = "Level ${progress.level}"
                        binding.tvProfileNextLevel.text = "${progress.xpIntoLevel} / ${progress.xpPerLevel} XP to Lv ${progress.level + 1}"
                        PageMotionBlueprint.animateProgressFill(binding.pbProfileLevel, progress.percent)
                        binding.xpRingProfile.setProgressPercent(progress.percent, animate = true)

                        binding.tvProfileStudentId.text = acad.studentId
                        binding.tvProfileBatch.text = "${acad.batch}  •  Sem ${acad.semester}"
                        binding.tvProfileEmail.text = user.email
                        binding.tvProfilePhone.text = acad.phone
                        binding.tvProfileSkills.text = acad.skills
                        renderSkillChips(acad.skills)
                        binding.tvProfileGithub.text = acad.github
                        binding.tvProfileLinkedin.text = acad.linkedin
                    }
                }
            }
        }
    }

    private fun renderSkillChips(rawSkills: String) {
        if (renderedSkills == rawSkills) return
        renderedSkills = rawSkills
        val container = binding.skillChipsContainer
        container.removeAllViews()
        val chips = rawSkills.split(",", "•", "|")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (chips.isEmpty()) {
            binding.hsvSkillChips.visibility = View.GONE
            binding.tvProfileSkills.visibility = View.VISIBLE
            return
        }

        binding.hsvSkillChips.visibility = View.VISIBLE
        binding.tvProfileSkills.visibility = View.GONE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (6 * density).toInt()
        val marginEnd = (8 * density).toInt()

        chips.forEach { skill ->
            val chip = TextView(ctx).apply {
                text = skill
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent))
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_accent_soft_pill)
                setPadding(padH, padV, padH, padV)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, marginEnd, 0)
                }
            }
            container.addView(chip)
        }
        PageMotionBlueprint.animateSkillChipsCascade(container)
    }

    private fun showChangePasswordDialog() {
        val ctx = requireContext()
        val sheet = com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.newInstance(
            title = "Change Password",
            subtitle = "Confirm your current password and set a new one (min 6 characters).",
            fields = listOf(
                com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.FieldSpec(
                    key = "current",
                    hint = "Current Password",
                    isPassword = true
                ),
                com.edusync.core.designsystem.UIengine.GlassFormBottomSheet.FieldSpec(
                    key = "new",
                    hint = "New Password (min 6 chars)",
                    isPassword = true
                )
            ),
            primaryLabel = "Update Password"
        )
        sheet.onSubmit = { values ->
            val cur = values["current"].orEmpty()
            val nxt = values["new"].orEmpty()
            if (cur.isEmpty() || nxt.length < 6) {
                GlassToast.show(ctx, "Enter current password and 6+ char new password")
                false
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    com.edusync.core.data.remote.EduSyncApiClient.changePassword(cur, nxt)
                        .onSuccess { msg -> GlassToast.show(ctx, msg) }
                        .onFailure { GlassToast.show(ctx, it.message ?: "Password update failed") }
                }
                true
            }
        }
        sheet.show(parentFragmentManager, "change_password_sheet")
    }

    override fun onDestroyView() {
        renderedSkills = null
        super.onDestroyView()
        _binding = null
    }
}
