package com.edusync.core.designsystem.UIengine

import android.os.Build

/**
 * Adaptive rendering tiers calibrated from device hardware specs, Android SDK level,
 * power state, and live frame-drop telemetry.
 */
enum class PerformanceTier(
    val title: String,
    val badgeLabel: String,
    val summary: String
) {
    ULTRA(
        title = "Ultra",
        badgeLabel = "Ultra",
        summary = "Full live blur, AGSL refraction, Gaussian dual-shadows & 60/120fps physics"
    ),
    BALANCED(
        title = "Balanced",
        badgeLabel = "Balanced",
        summary = "Lightweight GPU shadows, smooth 30–60fps effects & zero offscreen stalls"
    ),
    LITE(
        title = "Smooth Lite",
        badgeLabel = "Lite",
        summary = "Zero-blur crisp layered depth & fast animations tuned for Android 10/11"
    ),
    ULTRA_LITE(
        title = "Ultra Lite (2GB)",
        badgeLabel = "Ultra Lite",
        summary = "Zero offscreen textures, zero blur, RGB_565 bitmaps & RenderThread-only micro-motion for 2GB RAM 60fps"
    );

    fun stepDown(): PerformanceTier = when (this) {
        ULTRA -> BALANCED
        BALANCED -> LITE
        LITE -> ULTRA_LITE
        ULTRA_LITE -> ULTRA_LITE
    }
}

/**
 * User-configurable engine mode stored in preferences.
 * [AUTO] delegates tier selection to [DeviceHardwareProfiler] + [FrameJankWatchdog].
 */
enum class EnginePreference(val label: String) {
    AUTO("Auto"),
    ULTRA("Ultra"),
    BALANCED("Balanced"),
    LITE("Lite"),
    ULTRA_LITE("Ultra Lite")
}

/**
 * Snapshot of the host device's OS & hardware capabilities collected once at app startup.
 */
data class DeviceProfile(
    val apiLevel: Int,
    val totalRamMb: Int,
    val memoryClassMb: Int,
    val isLowRamDevice: Boolean,
    val cpuCores: Int,
    val maxCpuFreqKhz: Int,
    val mediaPerformanceClass: Int,
    val refreshRateHz: Float,
    val isPowerSaveMode: Boolean,
    val isReduceMotion: Boolean
) {
    val androidVersionLabel: String
        get() = when (apiLevel) {
            24 -> "Android 7"
            25 -> "Android 7.1"
            26 -> "Android 8"
            27 -> "Android 8.1"
            28 -> "Android 9"
            29 -> "Android 10"
            30 -> "Android 11"
            31 -> "Android 12"
            32 -> "Android 12L"
            33 -> "Android 13"
            34 -> "Android 14"
            35 -> "Android 15"
            36 -> "Android 16"
            else -> "Android ${Build.VERSION.RELEASE ?: apiLevel}"
        }

    val ramGbLabel: String
        get() {
            val gb = ((totalRamMb + 511) / 1024).coerceAtLeast(1)
            return "${gb}GB RAM"
        }
}
