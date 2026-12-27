package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.student.databinding.FragmentAboutAppBinding

class AboutFragment : Fragment() {

    private var _binding: FragmentAboutAppBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAboutAppBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )
        val versionName = runCatching {
            val info = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0)
            info.versionName.orEmpty().ifBlank { "1.0" }
        }.getOrDefault("1.0")
        binding.tvAboutVersion.text = "Version $versionName"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
