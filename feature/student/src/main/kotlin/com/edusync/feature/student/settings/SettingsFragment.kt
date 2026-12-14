package com.edusync.feature.student.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.student.databinding.FragmentSettingsBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.profile.EditProfileFragment

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackSettings.visibility = View.GONE
        } else {
            binding.btnBackSettings.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        val open: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        listOf(
            binding.rowSettingsApp,
            binding.rowSettingsNotifications,
            binding.rowSettingsAccount
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }
        binding.rowSettingsApp.setOnClickListener { open(AppSettingsFragment(), "app_settings") }
        binding.rowSettingsNotifications.setOnClickListener { open(NotificationsFragment(), "notifications") }
        binding.rowSettingsAccount.setOnClickListener { open(EditProfileFragment(), "edit_profile") }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
