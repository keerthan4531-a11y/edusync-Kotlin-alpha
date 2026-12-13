package com.edusync.core.designsystem.UIengine.neumorphism2

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.PerformanceTier
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin **Pre-Baked Soft Gaussian Dual-Shadow & Concave Inner-Shadow Engine**
 * inspired by `fornewid/neumorphism`'s `BlurProvider` / `FlatShape` / `PressedShape` architecture.
 *
 * Performance architecture:
 * - Gated by [AdaptiveUiEngine]: returns `null` immediately on `LITE` and `ULTRA_LITE` so
 *   low-end / 2GB RAM phones allocate zero shadow bitmaps and use crisp GPU fallback shadows.
 * - On `ULTRA` / `BALANCED`, quantizes bitmap dimensions to 16px buckets for high cache reuse,
 *   downscales aggressively (`0.26x` ULTRA / `0.20x` BALANCED), and bakes cache misses
 *   asynchronously on a single low-priority background thread so the UI thread NEVER stalls!
 */
object Neumorph2SoftBlurEngine {

    private const val SCALE_ULTRA = 0.34f
    private const val SCALE_BALANCED = 0.28f
    private const val MAX_DIM_ULTRA = 256
    private const val MAX_DIM_BALANCED = 208
    private const val CACHE_MAX_BYTES = 4 * 1024 * 1024 // 4 MB budget (zero thrashing across 40+ cards)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val inFlightLock = Any()
    private val inFlightCallbacks = HashMap<String, MutableList<(Bitmap) -> Unit>>()

    private val bakeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "EduSync-Neu2Blur").apply { isDaemon = true }
    }

    private val bitmapCache = object : LruCache<String, Bitmap>(CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private fun activeScaleAndLimit(): Pair<Float, Int>? {
        return when (AdaptiveUiEngine.capabilities().tier) {
            PerformanceTier.ULTRA -> SCALE_ULTRA to MAX_DIM_ULTRA
            PerformanceTier.BALANCED -> SCALE_BALANCED to MAX_DIM_BALANCED
            PerformanceTier.LITE, PerformanceTier.ULTRA_LITE -> null
        }
    }

    private fun quantizeDim(rawPx: Float, maxDim: Int): Int {
        val raw = ceil(rawPx.toDouble()).toInt().coerceIn(16, maxDim)
        val bucket = ((raw + 8) / 16) * 16
        return bucket.coerceIn(16, maxDim)
    }

    private fun getCachedOrBakeAsync(
        key: String,
        onReady: (Bitmap) -> Unit,
        bake: () -> Bitmap?
    ): Bitmap? {
        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val shouldSubmit: Boolean
        synchronized(inFlightLock) {
            bitmapCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return cached
            }
            val existing = inFlightCallbacks[key]
            if (existing != null) {
                existing.add(onReady)
                shouldSubmit = false
            } else {
                inFlightCallbacks[key] = mutableListOf(onReady)
                shouldSubmit = true
            }
        }
        if (shouldSubmit) {
            bakeExecutor.execute {
                val bmp = runCatching { bake() }.getOrNull()
                if (bmp != null && !bmp.isRecycled) {
                    bitmapCache.put(key, bmp)
                }
                val callbacks = synchronized(inFlightLock) {
                    inFlightCallbacks.remove(key)
                }
                if (bmp != null && !bmp.isRecycled && !callbacks.isNullOrEmpty()) {
                    mainHandler.post {
                        if (!bmp.isRecycled) {
                            for (i in 0 until callbacks.size) {
                                callbacks[i](bmp)
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Non-blocking async extruded dual-shadow lookup: returns cached [Bitmap] immediately on hit,
     * or returns `null` immediately and bakes on a background thread before invoking [onReady] on UI thread.
     */
    fun getOrBakeExtrudedShadowAsync(
        widthPx: Int,
        heightPx: Int,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        offsetPx: Float,
        blurRadiusPx: Float,
        lightColor: Int,
        darkColor: Int,
        onReady: (Bitmap) -> Unit
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qInset = (faceInsetPx * s).roundToInt()
        val qRadius = (cornerRadiusPx * s).roundToInt()
        val qOff = (offsetPx * s).roundToInt()
        val qBlur = (blurRadiusPx * s).roundToInt().coerceAtLeast(2)
        val key = "EX_${bw}x${bh}_i${qInset}_r${qRadius}_o${qOff}_b${qBlur}_${lightColor}_${darkColor}"

        return getCachedOrBakeAsync(key, onReady) {
            bakeExtrudedBitmap(bw, bh, sx, sy, s, faceInsetPx, cornerRadiusPx, offsetPx, blurRadiusPx, lightColor, darkColor)
        }
    }

    /**
     * Synchronous fallback retained for custom canvas views (e.g. radial gauges) that bake once.
     */
    fun getOrBakeExtrudedShadow(
        widthPx: Int,
        heightPx: Int,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        offsetPx: Float,
        blurRadiusPx: Float,
        lightColor: Int,
        darkColor: Int
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qInset = (faceInsetPx * s).roundToInt()
        val qRadius = (cornerRadiusPx * s).roundToInt()
        val qOff = (offsetPx * s).roundToInt()
        val qBlur = (blurRadiusPx * s).roundToInt().coerceAtLeast(2)
        val key = "EX_${bw}x${bh}_i${qInset}_r${qRadius}_o${qOff}_b${qBlur}_${lightColor}_${darkColor}"

        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val bmp = bakeExtrudedBitmap(bw, bh, sx, sy, s, faceInsetPx, cornerRadiusPx, offsetPx, blurRadiusPx, lightColor, darkColor)
        if (bmp != null) bitmapCache.put(key, bmp)
        return bmp
    }

    private fun bakeExtrudedBitmap(
        bw: Int,
        bh: Int,
        sx: Float,
        sy: Float,
        s: Float,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        offsetPx: Float,
        blurRadiusPx: Float,
        lightColor: Int,
        darkColor: Int
    ): Bitmap? {
        val bmp = runCatching {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null

        val canvas = Canvas(bmp)
        val insetX = faceInsetPx * sx
        val insetY = faceInsetPx * sy
        val face = RectF(insetX, insetY, bw - insetX, bh - insetY)
        if (face.width() <= 2f || face.height() <= 2f) {
            bmp.recycle()
            return null
        }

        val r = min(cornerRadiusPx * s, min(face.width(), face.height()) * 0.5f)
        val offX = offsetPx * sx
        val offY = offsetPx * sy
        val blur = max(1.6f, blurRadiusPx * s)

        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = darkColor
            maskFilter = BlurMaskFilter(blur * 1.08f, BlurMaskFilter.Blur.NORMAL)
        }
        val darkRect = RectF(face)
        darkRect.offset(offX, offY)
        canvas.drawRoundRect(darkRect, r, r, darkPaint)

        val contactPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = darkColor
            alpha = 235
            maskFilter = BlurMaskFilter(max(1.0f, blur * 0.45f), BlurMaskFilter.Blur.NORMAL)
        }
        val contactRect = RectF(face)
        contactRect.offset(offX * 0.52f, offY * 0.52f)
        canvas.drawRoundRect(contactRect, r, r, contactPaint)

        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = lightColor
            maskFilter = BlurMaskFilter(blur * 0.96f, BlurMaskFilter.Blur.NORMAL)
        }
        val lightRect = RectF(face)
        lightRect.offset(-offX * 0.88f, -offY * 0.88f)
        canvas.drawRoundRect(lightRect, r, r, lightPaint)

        return bmp
    }

    /**
     * Non-blocking async concave well lookup.
     */
    fun getOrBakeConcaveWellAsync(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        depthPx: Float,
        blurRadiusPx: Float,
        wellTopColor: Int,
        wellBottomColor: Int,
        innerDarkColor: Int,
        innerLightColor: Int,
        onReady: (Bitmap) -> Unit
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qRadius = (cornerRadiusPx * s).roundToInt()
        val qDepth = (depthPx * s).roundToInt()
        val qBlur = (blurRadiusPx * s).roundToInt().coerceAtLeast(2)
        val key = "IN_${bw}x${bh}_r${qRadius}_d${qDepth}_b${qBlur}_${wellTopColor}_${innerDarkColor}"

        return getCachedOrBakeAsync(key, onReady) {
            bakeConcaveBitmap(bw, bh, s, cornerRadiusPx, depthPx, blurRadiusPx, wellTopColor, wellBottomColor, innerDarkColor, innerLightColor)
        }
    }

    fun getOrBakeConcaveWell(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        depthPx: Float,
        blurRadiusPx: Float,
        wellTopColor: Int,
        wellBottomColor: Int,
        innerDarkColor: Int,
        innerLightColor: Int
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qRadius = (cornerRadiusPx * s).roundToInt()
        val qDepth = (depthPx * s).roundToInt()
        val qBlur = (blurRadiusPx * s).roundToInt().coerceAtLeast(2)
        val key = "IN_${bw}x${bh}_r${qRadius}_d${qDepth}_b${qBlur}_${wellTopColor}_${innerDarkColor}"

        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val bmp = bakeConcaveBitmap(bw, bh, s, cornerRadiusPx, depthPx, blurRadiusPx, wellTopColor, wellBottomColor, innerDarkColor, innerLightColor)
        if (bmp != null) bitmapCache.put(key, bmp)
        return bmp
    }

    private fun bakeConcaveBitmap(
        bw: Int,
        bh: Int,
        s: Float,
        cornerRadiusPx: Float,
        depthPx: Float,
        blurRadiusPx: Float,
        wellTopColor: Int,
        wellBottomColor: Int,
        innerDarkColor: Int,
        innerLightColor: Int
    ): Bitmap? {
        val bmp = runCatching {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null

        val canvas = Canvas(bmp)
        val bounds = RectF(0f, 0f, bw.toFloat(), bh.toFloat())
        val r = min(cornerRadiusPx * s, min(bounds.width(), bounds.height()) * 0.5f)
        val depth = max(1.5f, depthPx * s)
        val blur = max(1.5f, blurRadiusPx * s)

        val clipPath = Path().apply {
            addRoundRect(bounds, r, r, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        val floorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 0f, bw.toFloat(), bh.toFloat(),
                wellTopColor, wellBottomColor,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(bounds, r, r, floorPaint)

        val innerDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = depth * 2.15f
            color = innerDarkColor
            maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        val darkStrokeRect = RectF(
            bounds.left - depth * 0.55f,
            bounds.top - depth * 0.55f,
            bounds.right + depth * 1.85f,
            bounds.bottom + depth * 1.85f
        )
        canvas.drawRoundRect(darkStrokeRect, r + depth * 0.4f, r + depth * 0.4f, innerDarkPaint)

        val innerLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = depth * 1.65f
            color = innerLightColor
            maskFilter = BlurMaskFilter(blur * 0.9f, BlurMaskFilter.Blur.NORMAL)
        }
        val lightStrokeRect = RectF(
            bounds.left - depth * 1.85f,
            bounds.top - depth * 1.85f,
            bounds.right + depth * 0.55f,
            bounds.bottom + depth * 0.55f
        )
        canvas.drawRoundRect(lightStrokeRect, r + depth * 0.4f, r + depth * 0.4f, innerLightPaint)

        canvas.restore()

        val rimStroke = max(0.8f, 1.1f * s)
        val halfRim = rimStroke * 0.5f
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = rimStroke
            shader = LinearGradient(
                0f, 0f, bw.toFloat(), bh.toFloat(),
                intArrayOf(innerDarkColor, Color.TRANSPARENT, innerLightColor),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(halfRim, halfRim, bw - halfRim, bh - halfRim),
            max(1f, r - halfRim),
            max(1f, r - halfRim),
            rimPaint
        )

        return bmp
    }

    /**
     * Non-blocking async luminous drop-glow lookup.
     */
    fun getOrBakeNeonGlowAsync(
        widthPx: Int,
        heightPx: Int,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        glowColor: Int,
        darkShadowColor: Int,
        onReady: (Bitmap) -> Unit
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qInset = (faceInsetPx * s).roundToInt()
        val qRadius = (cornerRadiusPx * s).roundToInt()
        val key = "GL_${bw}x${bh}_i${qInset}_r${qRadius}_${glowColor}_${darkShadowColor}"

        return getCachedOrBakeAsync(key, onReady) {
            bakeNeonGlowBitmap(bw, bh, sx, sy, s, faceInsetPx, cornerRadiusPx, glowColor, darkShadowColor)
        }
    }

    fun getOrBakeNeonGlow(
        widthPx: Int,
        heightPx: Int,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        glowColor: Int,
        darkShadowColor: Int
    ): Bitmap? {
        if (widthPx <= 8 || heightPx <= 8) return null
        val (scale, maxDim) = activeScaleAndLimit() ?: return null
        val bw = quantizeDim(widthPx * scale, maxDim)
        val bh = quantizeDim(heightPx * scale, maxDim)
        val sx = bw.toFloat() / widthPx.toFloat()
        val sy = bh.toFloat() / heightPx.toFloat()
        val s = min(sx, sy)

        val qInset = (faceInsetPx * s).roundToInt()
        val qRadius = (cornerRadiusPx * s).roundToInt()
        val key = "GL_${bw}x${bh}_i${qInset}_r${qRadius}_${glowColor}_${darkShadowColor}"

        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val bmp = bakeNeonGlowBitmap(bw, bh, sx, sy, s, faceInsetPx, cornerRadiusPx, glowColor, darkShadowColor)
        if (bmp != null) bitmapCache.put(key, bmp)
        return bmp
    }

    private fun bakeNeonGlowBitmap(
        bw: Int,
        bh: Int,
        sx: Float,
        sy: Float,
        s: Float,
        faceInsetPx: Float,
        cornerRadiusPx: Float,
        glowColor: Int,
        darkShadowColor: Int
    ): Bitmap? {
        val bmp = runCatching {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null

        val canvas = Canvas(bmp)
        val insetX = faceInsetPx * sx
        val insetY = faceInsetPx * sy
        val face = RectF(insetX, insetY, bw - insetX, bh - insetY)
        if (face.width() <= 2f || face.height() <= 2f) {
            bmp.recycle()
            return null
        }
        val r = min(cornerRadiusPx * s, min(face.width(), face.height()) * 0.5f)
        val blur = max(1.8f, faceInsetPx * 0.78f * s)

        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = darkShadowColor
            maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        val darkRect = RectF(face)
        darkRect.offset(faceInsetPx * 0.48f * sx, faceInsetPx * 0.62f * sy)
        canvas.drawRoundRect(darkRect, r, r, darkPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = glowColor
            maskFilter = BlurMaskFilter(blur * 1.05f, BlurMaskFilter.Blur.NORMAL)
        }
        val glowRect = RectF(face)
        glowRect.offset(0f, faceInsetPx * 0.28f * sy)
        canvas.drawRoundRect(glowRect, r, r, glowPaint)

        return bmp
    }

    fun trimToSize(maxBytes: Int) {
        bitmapCache.trimToSize(maxBytes.coerceAtLeast(0))
    }

    fun clearCache() {
        bitmapCache.evictAll()
    }
}
