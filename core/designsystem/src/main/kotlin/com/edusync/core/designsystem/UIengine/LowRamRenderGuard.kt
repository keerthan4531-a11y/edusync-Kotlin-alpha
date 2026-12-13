package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/**
 * Dedicated 2GB RAM & Low-End GPU Guard inside EduSync's UIengine.
 *
 * Eliminates hidden memory & HWUI bottlenecks on budget Android 10/11 (2GB–3GB RAM) devices
 * while preserving 100% full visual fidelity on mid-range and flagship phones:
 * 1. Gates [GlassView.rim] BlurMaskFilter & foreground LayerDrawable wrapping.
 * 2. Prevents offscreen GPU FBO texture allocations (`LAYER_TYPE_HARDWARE` + `SCREEN` blend)
 *    on LITE / 2GB RAM devices.
 * 3. Tunes nested RecyclerView view-caches & overdraw settings for heavy scrollable dashboards.
 */
object LowRamRenderGuard {

    /**
     * Returns true for 2GB RAM / Android Go / low-memory-class devices (`<= 2300 MB` RAM)
     * or when the active [AdaptiveUiEngine] tier is [PerformanceTier.ULTRA_LITE].
     */
    fun isUltraLowRam(context: Context): Boolean {
        if (AdaptiveUiEngine.getActiveTier(context) == PerformanceTier.ULTRA_LITE) return true
        val profile = AdaptiveUiEngine.getDeviceProfile(context) ?: return false
        return profile.isLowRamDevice || profile.totalRamMb <= 2300 || profile.memoryClassMb <= 128
    }

    /**
     * Per-card `BlurMaskFilter` on 15–25 foreground rims causes Skia HWUI stalls during scroll;
     * crisp gradient rims require zero blur pass while preserving the 1dp specular edge highlight.
     */
    fun shouldUseRimBlur(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false

    /**
     * Skips attaching per-card `LayerDrawable` foreground rims on LITE / ULTRA_LITE / 2GB RAM
     * devices to keep draw passes and heap allocations ultra-lean.
     */
    fun shouldAttachGlassRim(context: Context): Boolean {
        if (isUltraLowRam(context)) return false
        val tier = AdaptiveUiEngine.getActiveTier(context)
        return tier != PerformanceTier.LITE && tier != PerformanceTier.ULTRA_LITE
    }

    /**
     * Gates offscreen `LAYER_TYPE_HARDWARE` blend buffers (`PorterDuff.Mode.SCREEN` on hero icons)
     * so 2GB RAM / LITE / ULTRA_LITE GPUs never allocate extra offscreen FBO textures during scroll.
     */
    fun shouldUseHardwareBlend(context: Context): Boolean {
        if (isUltraLowRam(context)) return false
        val tier = AdaptiveUiEngine.getActiveTier(context)
        return tier != PerformanceTier.LITE && tier != PerformanceTier.ULTRA_LITE
    }

    /**
     * Safely applies hardware screen-blend on capable GPUs, falling back cleanly to
     * `LAYER_TYPE_NONE` on LITE / ULTRA_LITE / 2GB RAM phones with zero offscreen VRAM cost.
     */
    fun applySafeScreenBlend(view: View, screenPaint: Paint) {
        if (shouldUseHardwareBlend(view.context)) {
            view.setLayerType(View.LAYER_TYPE_HARDWARE, screenPaint)
        } else {
            view.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    }

    /**
     * Optimizes deep ScrollView / RecyclerView trees (like Student Home & Dashboards)
     * on low-RAM / LITE / ULTRA_LITE devices without removing any UI elements or features.
     */
    fun optimizeScrollTree(root: View) {
        val ultraLow = isUltraLowRam(root.context)
        val tier = AdaptiveUiEngine.getActiveTier(root.context)
        val isLite = tier == PerformanceTier.LITE || tier == PerformanceTier.ULTRA_LITE
        if (!ultraLow && !isLite) return
        optimizeRecursive(root, ultraLow, depth = 0)
    }

    private fun optimizeRecursive(view: View, ultraLow: Boolean, depth: Int) {
        if (depth > 8) return
        if (view is RecyclerView) {
            view.setItemViewCacheSize(if (ultraLow) 1 else 2)
            view.recycledViewPool.setMaxRecycledViews(0, if (ultraLow) 4 else 6)
            view.itemAnimator = null
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                optimizeRecursive(view.getChildAt(i), ultraLow, depth + 1)
            }
        }
    }
}
