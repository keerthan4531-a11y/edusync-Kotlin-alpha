package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Window
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Central Adaptive UI Performance Engine for EduSync.
 *
 * Automatically detects the host device's Android OS version, RAM, CPU topology,
 * MediaPerformanceClass, refresh rate, and power state on startup — plus monitors real-time
 * frame pacing via [FrameJankWatchdog] — to deliver 100% full Liquid Glass + Neumorphism 2.0
 * fidelity on flagship devices (e.g. Android 13–16) and buttery-smooth 60fps performance on
 * older Android 10/11 phones with zero manual setup.
 */
object AdaptiveUiEngine {

    fun interface TierChangeListener {
        fun onCapabilitiesChanged(capabilities: RenderCapabilities)
    }

    private const val PREFS = "edusync_ui_engine"
    private const val KEY_PREFERENCE = "engine_preference"

    @Volatile
    private var initialized = false

    @Volatile
    private var deviceProfile: DeviceProfile? = null

    @Volatile
    private var autoDetectedTier: PerformanceTier = PerformanceTier.BALANCED

    @Volatile
    private var runtimeJankDowngradedTier: PerformanceTier? = null

    @Volatile
    private var preference: EnginePreference = EnginePreference.AUTO

    @Volatile
    private var cachedCapabilities: RenderCapabilities = RenderCapabilities.forTier(
        tier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PerformanceTier.ULTRA
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PerformanceTier.BALANCED
        } else {
            PerformanceTier.LITE
        }
    )

    private val listeners = CopyOnWriteArraySet<TierChangeListener>()
    private val watchdog = FrameJankWatchdog { handleRuntimeJank() }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedPref = prefs.getString(KEY_PREFERENCE, EnginePreference.AUTO.name)
        preference = runCatching { EnginePreference.valueOf(savedPref ?: EnginePreference.AUTO.name) }
            .getOrDefault(EnginePreference.AUTO)

        val profile = DeviceHardwareProfiler.inspect(appCtx)
        deviceProfile = profile
        autoDetectedTier = DeviceHardwareProfiler.classify(profile)
        initialized = true
        recomputeCapabilities(notify = false)
    }

    fun ensureInitialized(context: Context) {
        if (!initialized) {
            init(context)
        }
    }

    fun capabilities(context: Context? = null): RenderCapabilities {
        if (!initialized && context != null) {
            init(context)
        }
        return cachedCapabilities
    }

    fun getActiveTier(context: Context? = null): PerformanceTier = capabilities(context).tier

    fun getAutoDetectedTier(context: Context? = null): PerformanceTier {
        if (!initialized && context != null) init(context)
        return autoDetectedTier
    }

    fun getPreference(context: Context? = null): EnginePreference {
        if (!initialized && context != null) init(context)
        return preference
    }

    fun setPreference(context: Context, newPreference: EnginePreference) {
        ensureInitialized(context)
        preference = newPreference
        runtimeJankDowngradedTier = null
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFERENCE, newPreference.name)
            .apply()
        recomputeCapabilities(notify = true)
    }

    fun getDeviceProfile(context: Context? = null): DeviceProfile? {
        if (!initialized && context != null) init(context)
        return deviceProfile
    }

    /**
     * Refreshes dynamic power-saver state on activity resume so enabling Battery Saver
     * immediately drops rendering overhead in [EnginePreference.AUTO] mode.
     */
    fun refreshPowerState(context: Context) {
        ensureInitialized(context)
        val profile = deviceProfile ?: return
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = pm?.isPowerSaveMode ?: false
        if (isPowerSave != profile.isPowerSaveMode) {
            val updated = profile.copy(isPowerSaveMode = isPowerSave)
            deviceProfile = updated
            autoDetectedTier = DeviceHardwareProfiler.classify(updated)
            recomputeCapabilities(notify = true)
        }
    }

    fun attachWindow(window: Window, context: Context) {
        ensureInitialized(context)
        refreshPowerState(context)
        val active = getActiveTier(context)
        if (preference == EnginePreference.AUTO && active != PerformanceTier.ULTRA_LITE) {
            val hz = deviceProfile?.refreshRateHz ?: 60f
            watchdog.attach(window, hz)
        } else {
            watchdog.detach()
        }
    }

    fun detachWindow() {
        watchdog.detach()
    }

    fun addListener(listener: TierChangeListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: TierChangeListener) {
        listeners.remove(listener)
    }

    /**
     * Concise user-facing summary for Profile & UI Engine settings (e.g., "Auto · Ultra · Android 16 · 12GB RAM").
     */
    fun getStatusSummary(context: Context): String {
        ensureInitialized(context)
        val active = getActiveTier(context)
        val profile = deviceProfile
        val modePrefix = if (preference == EnginePreference.AUTO) "Auto · ${active.title}" else "Manual · ${active.title}"
        return if (profile != null) {
            "$modePrefix · ${profile.androidVersionLabel} · ${profile.ramGbLabel}"
        } else {
            modePrefix
        }
    }

    private fun handleRuntimeJank() {
        if (preference != EnginePreference.AUTO) return
        val current = cachedCapabilities.tier
        val next = current.stepDown()
        if (next != current) {
            runtimeJankDowngradedTier = next
            AppCacheCleaner.trimForTier(next)
            recomputeCapabilities(notify = true)
            if (next == PerformanceTier.ULTRA_LITE) {
                watchdog.detach()
            }
        }
    }

    private fun recomputeCapabilities(notify: Boolean) {
        val resolvedTier = when (preference) {
            EnginePreference.AUTO -> runtimeJankDowngradedTier ?: autoDetectedTier
            EnginePreference.ULTRA -> PerformanceTier.ULTRA
            EnginePreference.BALANCED -> PerformanceTier.BALANCED
            EnginePreference.LITE -> PerformanceTier.LITE
            EnginePreference.ULTRA_LITE -> PerformanceTier.ULTRA_LITE
        }
        val profile = deviceProfile
        val nextCaps = RenderCapabilities.forTier(
            tier = resolvedTier,
            apiLevel = profile?.apiLevel ?: Build.VERSION.SDK_INT,
            reduceMotion = profile?.isReduceMotion ?: false
        )
        val changed = nextCaps != cachedCapabilities
        cachedCapabilities = nextCaps
        if (notify && changed) {
            for (listener in listeners) {
                listener.onCapabilitiesChanged(nextCaps)
            }
        }
    }
}
