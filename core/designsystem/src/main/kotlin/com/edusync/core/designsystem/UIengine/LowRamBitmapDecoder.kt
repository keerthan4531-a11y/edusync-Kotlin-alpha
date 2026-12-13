package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.Executors

/**
 * Pure Kotlin **Async Sampled Bitmap Decoder** across all [PerformanceTier]s.
 *
 * - Eliminates synchronous UI-thread PNG decoding during RecyclerView flings on ALL phones.
 * - Uses [Bitmap.Config.RGB_565] (50% RAM) on LITE / ULTRA_LITE opaque banners and crisp
 *   [Bitmap.Config.ARGB_8888] on BALANCED / ULTRA, downsampled cleanly via `inSampleSize`.
 * - Caches decoded bitmaps in an 8 MB [LruCache] and tracks active per-[ImageView] keys via
 *   [WeakHashMap] so recycled RecyclerView rows never show stale artwork.
 */
object LowRamBitmapDecoder {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingLock = Any()
    private val activeKeys = WeakHashMap<ImageView, String>()

    private val decodeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "EduSync-BitmapDecode").apply { isDaemon = true }
    }

    private val cache = object : LruCache<String, Bitmap>(8 * 1024) { // Dynamically resized per tier
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun calibrateForTier(tier: PerformanceTier) {
        val targetKb = when (tier) {
            PerformanceTier.ULTRA_LITE -> 2 * 1024
            PerformanceTier.LITE -> 3 * 1024
            PerformanceTier.BALANCED -> 6 * 1024
            PerformanceTier.ULTRA -> 8 * 1024
        }
        cache.resize(targetKb)
    }

    fun trimToSize(maxKb: Int) {
        cache.trimToSize(maxKb.coerceAtLeast(0))
    }

    /**
     * Loads [resId] into [imageView] from the in-memory [LruCache] immediately on hit,
     * or decodes off the UI thread on miss without dropping scroll frames.
     */
    fun loadInto(
        imageView: ImageView,
        @DrawableRes resId: Int,
        reqWidthDp: Int = 340,
        reqHeightDp: Int = 180,
        opaque: Boolean = true
    ) {
        val ctx = imageView.context.applicationContext
        val tier = AdaptiveUiEngine.getActiveTier(ctx)
        calibrateForTier(tier)
        val useRgb565 = opaque && (tier == PerformanceTier.ULTRA_LITE || tier == PerformanceTier.LITE)

        val density = ctx.resources.displayMetrics.density
        val targetW = (reqWidthDp * density).toInt().coerceAtLeast(64)
        val targetH = (reqHeightDp * density).toInt().coerceAtLeast(64)
        val cacheKey = "$resId:${targetW}x${targetH}:$useRgb565"

        synchronized(pendingLock) {
            activeKeys[imageView] = cacheKey
        }

        cache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) {
                imageView.setImageBitmap(cached)
                return
            }
        }

        val viewRef = WeakReference(imageView)
        decodeExecutor.execute {
            val decoded = cache.get(cacheKey)?.takeIf { !it.isRecycled }
                ?: decodeSampled(ctx, resId, targetW, targetH, useRgb565)?.also { bmp ->
                    cache.put(cacheKey, bmp)
                }
            mainHandler.post {
                val targetView = viewRef.get() ?: return@post
                val matches = synchronized(pendingLock) { activeKeys[targetView] == cacheKey }
                if (!matches) return@post
                if (decoded != null && !decoded.isRecycled) {
                    targetView.setImageBitmap(decoded)
                } else {
                    targetView.setImageResource(resId)
                }
            }
        }
    }

    private fun decodeSampled(
        context: Context,
        @DrawableRes resId: Int,
        reqWidth: Int,
        reqHeight: Int,
        useRgb565: Boolean
    ): Bitmap? = runCatching {
        val res = context.resources
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(res, resId, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = if (useRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            inDither = useRgb565
        }
        BitmapFactory.decodeResource(res, resId, opts)
    }.getOrNull()

    private fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var sample = 1
        if (srcH > reqH || srcW > reqW) {
            val halfH = srcH / 2
            val halfW = srcW / 2
            while ((halfH / sample) >= reqH && (halfW / sample) >= reqW) {
                sample *= 2
            }
        }
        return sample.coerceAtLeast(1)
    }

    fun clearCache() {
        cache.evictAll()
    }
}
