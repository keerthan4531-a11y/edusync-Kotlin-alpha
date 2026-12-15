package com.edusync.feature.student.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AppCacheCleaner
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.student.databinding.FragmentAppSettingsBinding

class AppSettingsFragment : Fragment() {

    private var _binding: FragmentAppSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackAppSettings.visibility = View.GONE
        } else {
            binding.btnBackAppSettings.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )
        PageMotionBlueprint.attachTactileScalePress(binding.rowOpenUi)
        PageMotionBlueprint.attachTactileScalePress(binding.rowClearAppCache)
        binding.rowOpenUi.setOnClickListener {
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, UiAppearanceFragment())
                .addToBackStack("ui_appearance")
                .commit()
        }
        binding.rowClearAppCache.setOnClickListener {
            val ctx = requireContext()
            AppCacheCleaner.clearTemporaryCachesNow(ctx) { freedBytes ->
                if (_binding != null && isAdded) {
                    val kb = freedBytes / 1024
                    GlassToast.show(ctx, "Cleared ${kb} KB disk & memory caches")
                    updateSummary()
                }
            }
        }
        updateSummary()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) updateSummary()
    }

    private fun updateSummary() {
        val ctx = requireContext()
        val style = ThemeManager.getUiStyle(ctx).title
        val font = ThemeManager.getFontChoice(ctx).label
        val scale = ThemeManager.getFontScale(ctx).label
        binding.tvCurrentUiSummary.text = "$style • $font • $scale"
        val cacheKb = AppCacheCleaner.measureTemporaryCacheBytes(ctx) / 1024
        binding.tvCacheSizeMeta.text = "Temp disk cache: ${cacheKb} KB • Tap to purge RAM & disk caches"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
