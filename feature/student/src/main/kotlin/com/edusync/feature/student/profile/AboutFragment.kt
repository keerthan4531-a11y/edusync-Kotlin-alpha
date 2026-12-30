package com.edusync.feature.student.profile

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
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

    @SuppressLint("SetJavaScriptEnabled")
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

        setupWorkflowDiagram()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWorkflowDiagram() {
        val wv = _binding?.wvAboutWorkflow ?: return
        wv.setBackgroundColor(Color.TRANSPARENT)
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = true
            allowContentAccess = false
            domStorageEnabled = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
              <style>
                html, body {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background: transparent;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  overflow: hidden;
                }
                img {
                  width: 100%;
                  height: auto;
                  max-height: 100%;
                  display: block;
                  border-radius: 12px;
                }
              </style>
            </head>
            <body>
              <img src="workflow.svg" alt="EduSync Animated Workflow"/>
            </body>
            </html>
        """.trimIndent()
        wv.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
    }

    override fun onPause() {
        _binding?.wvAboutWorkflow?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        _binding?.wvAboutWorkflow?.onResume()
    }

    override fun onDestroyView() {
        _binding?.wvAboutWorkflow?.apply {
            stopLoading()
            onPause()
            destroy()
        }
        super.onDestroyView()
        _binding = null
    }
}
