package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes

/**
 * Pure Kotlin Low-RAM Bitmap Decoder for 2GB RAM / ULTRA_LITE Android devices.
 *
 * On [PerformanceTier.ULTRA_LITE] or low-RAM hardware (`<= 2300 MB`), promo banners and
 * opaque illustrations are decoded with [Bitmap.Config.RGB_565] (2 bytes/pixel instead of 4 =
 * 50% RAM footprint) and power-of-two `inSampleSize` downsampling, cached in a compact LruCache
 * so RecyclerView recycling never triggers repeated decode GC spikes.
 */
object LowRamBitmapDecoder {

    private val cache = object : LruCache<String, Bitmap>(6 * 1024) { // 6 MB max cap in KB
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    /**
     * Loads [resId] into [imageView], automatically using RGB_565 + downsampling on 2GB RAM /
     * ULTRA_LITE devices when [opaque] is true (e.g. promo slider artwork, stage banners).
     */
    fun loadInto(
        imageView: ImageView,
        @DrawableRes resId: Int,
        reqWidthDp: Int = 340,
        reqHeightDp: Int = 180,
        opaque: Boolean = true
    ) {
        val ctx = imageView.context
        if (!LowRamRenderGuard.isUltraLowRam(ctx)) {
            imageView.setImageResource(resId)
            return
        }

        val density = ctx.resources.displayMetrics.density
        val targetW = (reqWidthDp * density).toInt().coerceAtLeast(64)
        val targetH = (reqHeightDp * density).toInt().coerceAtLeast(64)
        val cacheKey = "$resId:${targetW}x${targetH}:$opaque"

        cache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) {
                imageView.setImageBitmap(cached)
                return
            }
        }

        val decoded = decodeSampled(ctx, resId, targetW, targetH, opaque)
        if (decoded != null) {
            cache.put(cacheKey, decoded)
            imageView.setImageBitmap(decoded)
        } else {
            imageView.setImageResource(resId)
        }
    }

    private fun decodeSampled(
        context: Context,
        @DrawableRes resId: Int,
        reqWidth: Int,
        reqHeight: Int,
        opaque: Boolean
    ): Bitmap? = runCatching {
        val res = context.resources
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(res, resId, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = if (opaque) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            inDither = opaque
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
