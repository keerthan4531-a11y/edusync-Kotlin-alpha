package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.mail.MailFragment
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.mobile.databinding.FragmentStaffProfileBinding
import kotlinx.coroutines.launch

/**
 * Shared Profile & Account screen for Faculty, HOD, and AI Admin roles.
 * Provides account identity, workspace shortcuts, appearance switching, and Sign Out.
 */
class StaffProfileFragment : Fragment() {

    private var _binding: FragmentStaffProfileBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStaffProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (116 * density).toInt()
        )
        ThemeManager.applyAppearanceToTree(binding.root)

        binding.tvStaffEngineMeta.text =
            "${ThemeManager.getUiStyle(ctx).title}  •  ${AdaptiveUiEngine.getActiveTier(ctx).badgeLabel}"

        val openPage: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        binding.rowStaffMail.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(MailFragment.newInstance(showAlerts = false), "campus_mail")
        }

        binding.rowStaffNotifications.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(NotificationsFragment(), "notifications")
        }

        binding.rowStaffAppearance.setOnClickListener {
            Haptics.nav(it, dragging = false)
            QuickControlBottomSheet().show(parentFragmentManager, "quick_control")
        }

        listOf(
            binding.rowStaffMail,
            binding.rowStaffNotifications,
            binding.rowStaffAppearance,
            binding.btnStaffSignOut
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        binding.btnStaffSignOut.setOnClickListener {
            Haptics.nav(it, dragging = false)
            GlassOptionPickerBottomSheet.show(
                fragmentManager = parentFragmentManager,
                title = "Sign Out?",
                subtitle = "You will be returned to the login screen.",
                options = listOf("Sign Out")
            ) { _, _ ->
                if (!isAdded) return@show
                GlassToast.show(requireContext(), "Signed out")
                SessionRepository.signOut()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                SessionRepository.session.collect { user ->
                    if (user != null && _binding != null) {
                        binding.tvStaffAvatarInitial.text = initialsFor(user.name)
                        binding.tvStaffName.text = user.name
                        binding.tvStaffRoleBadge.text = "${user.role.displayName}  •  ${user.departmentName}"
                        binding.tvStaffEmailHero.text = user.email
                        binding.tvStaffRole.text = user.role.displayName
                        binding.tvStaffDepartment.text = user.departmentName
                        binding.tvStaffEmail.text = user.email
                        binding.tvStaffAccountId.text = user.id
                    }
                }
            }
        }
    }

    private fun initialsFor(name: String): String {
        val parts = name
            .replace(Regex("^(dr|prof|mr|mrs|ms)\\.?\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ES"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
