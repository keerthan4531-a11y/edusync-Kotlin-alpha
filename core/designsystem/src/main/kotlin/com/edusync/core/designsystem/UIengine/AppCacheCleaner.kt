package com.edusync.core.designsystem.UIengine

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Process
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SoftBlurEngine
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2TreeApplier
import com.edusync.core.designsystem.glass.GlassView
import java.io.File
import java.util.concurrent.Executors

/**
 * Centralized Memory & Disk Cache Cleaner for 2GB–4GB RAM Android 10/11 devices.
 *
 * Prunes stale temporary/export files from `cacheDir` off the main thread on startup,
 * trims bitmap/shadow caches dynamically based on [PerformanceTier] and OS `onTrimMemory`,
 * and purges unused theme bitmaps whenever the user switches rendering engines.
 */
object AppCacheCleaner {

    private const val STALE_CACHE_TTL_MS = 12L * 60L * 60L * 1000L
    private const val MAX_EXPORT_CACHE_FILES = 5

    private val diskExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "EduSync-CacheClean").apply { isDaemon = true }
    }

    fun pruneDiskCachesAsync(context: Context) {
        val appCtx = context.applicationContext
        diskExecutor.execute {
            runCatching {
                val now = System.currentTimeMillis()
                val cacheRoot = appCtx.cacheDir ?: return@execute
                pruneDirectory(File(cacheRoot, "exports"), now, MAX_EXPORT_CACHE_FILES)
                pruneDirectory(File(cacheRoot, "image_cache"), now, 8)
                cacheRoot.listFiles()?.forEach { entry ->
                    if (entry.isFile &&
                        (entry.name.endsWith(".tmp", ignoreCase = true) ||
                            now - entry.lastModified() > STALE_CACHE_TTL_MS)
                    ) {
                        entry.delete()
                    }
                }
            }
        }
    }

    fun trimForTier(tier: PerformanceTier) {
        LowRamBitmapDecoder.calibrateForTier(tier)
        if (tier == PerformanceTier.LITE || tier == PerformanceTier.ULTRA_LITE) {
            Neumorph2SoftBlurEngine.clearCache()
            GlassView.releaseNoiseCache()
        }
    }

    fun onThemeChanged(context: Context) {
        val appCtx = context.applicationContext
        if (!ThemeManager.isNeumorphism2Dark(appCtx)) {
            Neumorph2SoftBlurEngine.clearCache()
        }
        if (!ThemeManager.isLiquidGlass(appCtx) || !AdaptiveUiEngine.capabilities(appCtx).enableGlassNoise) {
            GlassView.releaseNoiseCache()
        }
        ThemeManager.clearDrawableStateCache()
        Neumorph2TreeApplier.clearStateCache()
        if (LowRamRenderGuard.isUltraLowRam(appCtx)) {
            LowRamBitmapDecoder.trimToSize(1024)
        }
    }

    @Suppress("DEPRECATION")
    fun trimMemory(context: Context, level: Int) {
        val appCtx = context.applicationContext
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                LowRamBitmapDecoder.clearCache()
                Neumorph2SoftBlurEngine.clearCache()
                GlassView.releaseNoiseCache()
                ThemeManager.clearDrawableStateCache()
                Neumorph2TreeApplier.clearStateCache()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                val targetKb = if (LowRamRenderGuard.isUltraLowRam(appCtx)) 512 else 1536
                LowRamBitmapDecoder.trimToSize(targetKb)
                Neumorph2SoftBlurEngine.trimToSize(1024 * 1024)
                if (!AdaptiveUiEngine.capabilities(appCtx).enableGlassNoise) {
                    GlassView.releaseNoiseCache()
                }
            }
        }
    }

    private fun pruneDirectory(dir: File, nowMs: Long, maxFiles: Int) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        files.filter { nowMs - it.lastModified() > STALE_CACHE_TTL_MS }.forEach { it.delete() }
        val remaining = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (remaining.size > maxFiles) {
            remaining.drop(maxFiles).forEach { it.delete() }
        }
    }
}
