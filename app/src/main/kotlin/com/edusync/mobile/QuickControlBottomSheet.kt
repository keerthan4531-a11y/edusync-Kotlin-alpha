package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.BottomSheetQuickControlBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Luxury iOS 26 Quick Control Center Sheet:
 * Replaces cluttered top-bar Theme & Logout buttons with a calm, focused control sheet
 * offering 1-tap switching across all 3 material engines, Campus Mail access, and Sign Out.
 */
class QuickControlBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetQuickControlBinding? = null
    private val binding get() = _binding!!

    var onOpenInbox: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetQuickControlBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            ThemeManager.applyAppearanceToTree(view)
        }

        val session = SessionRepository.session.value
        if (session != null) {
            binding.tvSheetName.text = session.name
            binding.tvSheetMeta.text = "${session.role.displayName} • ${session.email}"
            binding.tvSheetInitials.text = initialsFor(session.name)
            binding.btnQuickInbox.visibility = if (session.role == UserRole.STUDENT) View.VISIBLE else View.GONE
        } else {
            binding.tvSheetName.text = "EduSync Preview"
            binding.tvSheetMeta.text = "Choose your visual material engine"
            binding.tvSheetInitials.text = "ES"
            binding.btnQuickInbox.visibility = View.GONE
            binding.btnQuickSignOut.visibility = View.GONE
        }

        val currentStyle = ThemeManager.getUiStyle(requireContext())
        binding.checkLiquidGlass.visibility = if (currentStyle == ThemeManager.UiStyle.LIQUID_GLASS) View.VISIBLE else View.GONE
        binding.checkCeramicLight.visibility = if (currentStyle == ThemeManager.UiStyle.NEUMORPHISM_LIGHT) View.VISIBLE else View.GONE
        binding.checkObsidianDark.visibility = if (currentStyle == ThemeManager.UiStyle.NEUMORPHISM_DARK) View.VISIBLE else View.GONE

        binding.optLiquidGlass.setOnClickListener { switchStyle(ThemeManager.UiStyle.LIQUID_GLASS) }
        binding.optCeramicLight.setOnClickListener { switchStyle(ThemeManager.UiStyle.NEUMORPHISM_LIGHT) }
        binding.optObsidianDark.setOnClickListener { switchStyle(ThemeManager.UiStyle.NEUMORPHISM_DARK) }

        binding.btnQuickInbox.setOnClickListener {
            dismiss()
            onOpenInbox?.invoke()
        }

        binding.btnQuickSignOut.setOnClickListener {
            dismiss()
            SessionRepository.signOut()
        }
    }

    private fun switchStyle(target: ThemeManager.UiStyle) {
        val ctx = requireContext()
        val prev = ThemeManager.getUiStyle(ctx)
        if (prev == target) {
            dismiss()
            return
        }
        val wasDark = ThemeManager.isDarkMode(ctx)
        val willBeLight = target == ThemeManager.UiStyle.NEUMORPHISM_LIGHT
        ThemeManager.setUiStyle(ctx, target)
        dismiss()
        if (wasDark && !willBeLight) {
            activity?.recreate()
        }
    }

    private fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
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
