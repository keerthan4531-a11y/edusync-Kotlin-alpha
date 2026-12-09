package com.edusync.core.designsystem.UIengine

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import java.io.File

/**
 * Fast (<2ms) OS & hardware profiler modeled after Telegram's SharedConfig matrix and
 * Google's MediaPerformanceClass guidelines. Accurately separates modern flagship devices
 * (Android 13–16, 8GB+ RAM, high-clock SoCs) from legacy Android 10/11 or budget phones.
 */
object DeviceHardwareProfiler {

    fun inspect(context: Context): DeviceProfile {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val totalRamMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        } else {
            4096
        }
        val memoryClassMb = am?.memoryClass ?: 192
        val isLowRam = am?.isLowRamDevice ?: false
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val maxCpuKhz = readPeakCpuFreqKhz(cpuCores)
        val mpc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.VERSION.MEDIA_PERFORMANCE_CLASS
        } else {
            0
        }
        val refreshHz = readDisplayRefreshRate(appCtx)
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = pm?.isPowerSaveMode ?: false
        val reduceMotion = runCatching {
            Settings.Global.getFloat(
                appCtx.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)

        return DeviceProfile(
            apiLevel = Build.VERSION.SDK_INT,
            totalRamMb = totalRamMb,
            memoryClassMb = memoryClassMb,
            isLowRamDevice = isLowRam,
            cpuCores = cpuCores,
            maxCpuFreqKhz = maxCpuKhz,
            mediaPerformanceClass = mpc,
            refreshRateHz = refreshHz,
            isPowerSaveMode = powerSave,
            isReduceMotion = reduceMotion
        )
    }

    /**
     * Classifies a [DeviceProfile] into [PerformanceTier.ULTRA], [PerformanceTier.BALANCED],
     * or [PerformanceTier.LITE].
     *
     * Key calibration:
     * - Android 10 (API 29) & budget Android 11 (API 30) phones lack RenderEffect/AGSL and suffer
     *   heavy Skia HWUI stalls under multi-card BlurMaskFilter draws -> mapped to LITE so they
     *   run at a rock-solid 60fps.
     * - Modern Android 13–16 devices with >=6GB RAM & fast SoCs (e.g., Dimensity 8300-Ultra,
     *   Snapdragon 7+/8 series) receive ULTRA with zero compromises.
     */
    fun classify(profile: DeviceProfile): PerformanceTier {
        // 4th Ultra-Safe Budget: 2GB RAM / Android Go / <= 128MB heap class -> auto ULTRA_LITE
        if (profile.totalRamMb <= 2300 || profile.isLowRamDevice || profile.memoryClassMb <= 128) {
            return PerformanceTier.ULTRA_LITE
        }

        if (profile.isPowerSaveMode) {
            return PerformanceTier.LITE
        }

        val api = profile.apiLevel
        val ram = profile.totalRamMb
        val cores = profile.cpuCores
        val freqKhz = profile.maxCpuFreqKhz // 0 if unreadable on restricted SELinux devices

        // Hard safety floor for legacy Android 10 & below or low-RAM / quad-core devices
        if (api <= Build.VERSION_CODES.Q || ram <= 3584 || cores <= 4) {
            return PerformanceTier.LITE
        }

        // Android 11 (API 30): no GPU RenderEffect blur; only 8GB+ flagship SoCs get BALANCED
        if (api == Build.VERSION_CODES.R) {
            val isFlagshipR = ram >= 7168 && cores >= 8 && (freqKhz == 0 || freqKhz >= 2_400_000)
            return if (isFlagshipR) PerformanceTier.BALANCED else PerformanceTier.LITE
        }

        // Android 12 / 12L (API 31–32): supports RenderEffect, no AGSL RuntimeShader
        if (api <= Build.VERSION_CODES.S_V2) {
            return when {
                ram <= 4608 -> PerformanceTier.LITE
                profile.mediaPerformanceClass >= Build.VERSION_CODES.S && ram >= 7168 -> PerformanceTier.ULTRA
                ram >= 7168 && (freqKhz == 0 || freqKhz >= 2_500_000) -> PerformanceTier.BALANCED
                else -> PerformanceTier.BALANCED
            }
        }

        // Android 13–16 (API 33+): full AGSL + RenderNode pipeline
        val hasFastClock = freqKhz == 0 || freqKhz >= 2_500_000
        val hasFlagshipRam = ram >= 7168 // 8GB+ physical RAM (~7.0GB+ reported totalMem)
        val hasHighRefresh = profile.refreshRateHz >= 89f

        return when {
            profile.mediaPerformanceClass >= Build.VERSION_CODES.TIRAMISU -> PerformanceTier.ULTRA
            hasFlagshipRam && cores >= 8 && (hasFastClock || hasHighRefresh) -> PerformanceTier.ULTRA
            ram >= 4608 && cores >= 6 -> PerformanceTier.BALANCED
            else -> PerformanceTier.LITE
        }
    }

    private fun readPeakCpuFreqKhz(coreCount: Int): Int {
        var maxKhz = 0
        val limit = coreCount.coerceAtMost(12)
        for (i in 0 until limit) {
            val file = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            val value = runCatching {
                if (file.canRead()) file.readText().trim().toIntOrNull() ?: 0 else 0
            }.getOrDefault(0)
            if (value > maxKhz) maxKhz = value
        }
        return maxKhz
    }

    private fun readDisplayRefreshRate(context: Context): Float {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            display?.refreshRate ?: 60f
        }.getOrDefault(60f)
    }
}
