package com.edusync.mobile

import android.graphics.Outline
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.mobile.databinding.BottomSheetQuickControlBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Luxury iOS 26 Quick Control Center Sheet:
 * Cleanly styled translucent glass sheet offering 1-tap switching across all 3 material engines
 * and Sign Out (Campus Mail now lives in the Top Bar next to the Profile orb).
 */
class QuickControlBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetQuickControlBinding? = null
    private val binding get() = _binding!!

    override fun onStart() {
        super.onStart()
        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundResource(android.R.color.transparent)
    }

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

        // Round the 3 swatch previews cleanly
        val swatchRadius = 10f * resources.displayMetrics.density
        val swatchClip = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, swatchRadius)
            }
        }
        listOf(
            binding.swatchLiquidGlass,
            binding.swatchLiquidGlassBlack,
            binding.swatchNeu2Dark,
            binding.swatchCeramicLight,
            binding.swatchObsidianDark
        ).forEach {
            it.outlineProvider = swatchClip
            it.clipToOutline = true
        }

        val session = SessionRepository.session.value
        if (session != null) {
            binding.tvSheetName.text = session.name
            binding.tvSheetMeta.text = "${session.role.displayName} • ${session.email}"
            binding.tvSheetInitials.text = initialsFor(session.name)
            binding.btnQuickSignOut.visibility = View.VISIBLE
            binding.btnQuickNotifications.visibility = View.VISIBLE
            val unread = MailAndNotifRepository.notifications.value.count { it.isNew }
            binding.tvQuickNotifMeta.text = if (unread > 0) "$unread unread updates" else "All caught up"
            binding.tvQuickNotifBadge.visibility = if (unread > 0) View.VISIBLE else View.GONE
            binding.tvQuickNotifBadge.text = if (unread > 99) "99+" else unread.toString()
        } else {
            binding.tvSheetName.text = "EduSync Preview"
            binding.tvSheetMeta.text = "Choose your visual material engine"
            binding.tvSheetInitials.text = "ES"
            binding.btnQuickSignOut.visibility = View.GONE
            binding.btnQuickNotifications.visibility = View.GONE
        }

        binding.btnQuickNotifications.setOnClickListener {
            dismiss()
            (activity as? MainActivity)?.openNotifications()
        }

        val currentStyle = ThemeManager.getUiStyle(requireContext())
        binding.checkLiquidGlass.visibility = if (currentStyle == ThemeManager.UiStyle.LIQUID_GLASS) View.VISIBLE else View.GONE
        binding.checkLiquidGlassBlack.visibility = if (currentStyle == ThemeManager.UiStyle.LIQUID_GLASS_BLACK) View.VISIBLE else View.GONE
        binding.checkNeu2Dark.visibility = if (currentStyle == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) View.VISIBLE else View.GONE
        binding.checkCeramicLight.visibility = if (currentStyle == ThemeManager.UiStyle.NEUMORPHISM_LIGHT) View.VISIBLE else View.GONE
        binding.checkObsidianDark.visibility = if (currentStyle == ThemeManager.UiStyle.NEUMORPHISM_DARK) View.VISIBLE else View.GONE

        binding.optLiquidGlass.setOnClickListener { switchStyle(ThemeManager.UiStyle.LIQUID_GLASS) }
        binding.optLiquidGlassBlack.setOnClickListener { switchStyle(ThemeManager.UiStyle.LIQUID_GLASS_BLACK) }
        binding.optNeu2Dark.setOnClickListener { switchStyle(ThemeManager.UiStyle.NEUMORPHISM_2_DARK) }
        binding.optCeramicLight.setOnClickListener { switchStyle(ThemeManager.UiStyle.NEUMORPHISM_LIGHT) }
        binding.optObsidianDark.setOnClickListener { switchStyle(ThemeManager.UiStyle.NEUMORPHISM_DARK) }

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
