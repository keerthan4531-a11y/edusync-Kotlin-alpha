package com.edusync.core.designsystem.UIengine

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.edusync.core.designsystem.glass.Haptics

/**
 * Pure Kotlin + AGSL iOS 26 Liquid Glass Optical Shader Kit (Zero Jetpack Compose).
 *
 * Implements Apple iOS 26 optical mechanics researched for Android XML Views:
 * 1. [REFRACTION_V2_AGSL]: Rounded-rect SDF convex lens magnification + Snell's-law edge bend
 *    + fast 3-channel RGB chromatic dispersion + subtle inner Fresnel luminance.
 * 2. [DUAL_RIM_SPECULAR_AGSL]: Dual-angle Fresnel specular rim (45° studio catchlight +
 *    225° internal bounce reflection) + live touch-position specular gloss hotspot.
 * 3. [CRYSTAL_SURFACE_AGSL]: Self-contained crystal glass body for in-page hero cards
 *    (zero RenderNode self-recursion, smooth 60fps).
 * 4. [attachGelPressAndSpecular]: Tactile gel-press squash/release + finger specular tracker
 *    that automatically degrades cleanly on 2GB RAM [PerformanceTier.ULTRA_LITE] phones.
 */
object LiquidGlassShaderKit {

    private val settleInterp = DecelerateInterpolator(1.8f)

    private const val SDF_LIB =
        "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
            "    float2 q = abs(coord) - (halfSize - float2(radius));\n" +
            "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;\n" +
            "}\n" +
            "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
            "    float2 q = abs(coord) - (halfSize - float2(radius));\n" +
            "    if (q.x >= 0.0 || q.y >= 0.0) {\n" +
            "        return sign(coord) * normalize(max(q, 0.0) + float2(1e-5));\n" +
            "    }\n" +
            "    float gx = step(q.y, q.x);\n" +
            "    return sign(coord) * float2(gx, 1.0 - gx);\n" +
            "}\n"

    /**
     * Upgraded iOS 26 Liquid Lens AGSL shader:
     * - Gentle 1.028x convex magnification in the center for authentic liquid volume.
     * - Strong rounded-edge Snell refraction profile along the bevel band.
     * - Fast 3-channel RGB chromatic dispersion (57% fewer texture taps than 7-band = 60/120fps).
     * - Subtle inner Fresnel edge lift so frosted glass looks crystal-clear instead of muddy.
     */
    const val REFRACTION_V2_AGSL =
        "uniform shader content;\n" +
            "uniform float2 size;\n" +
            "uniform float radius;\n" +
            "uniform float refractionHeight;\n" +
            "uniform float refractionAmount;\n" +
            "uniform float depthEffect;\n" +
            "uniform float chromaticAberration;\n" +
            SDF_LIB +
            "float domeProfile(float x) {\n" +
            "    float c = clamp(x, 0.0, 1.0);\n" +
            "    return 1.0 - sqrt(max(1.0 - c * c, 0.0));\n" +
            "}\n" +
            "half4 main(float2 coord) {\n" +
            "    float2 halfSize = size * 0.5;\n" +
            "    float2 centered = coord - halfSize;\n" +
            "    float sd = sdRoundedRect(centered, halfSize, radius);\n" +
            "    // Gentle convex lens magnification across the interior\n" +
            "    float2 magCoord = halfSize + centered * 0.974;\n" +
            "    if (-sd >= refractionHeight) {\n" +
            "        half4 baseCol = content.eval(magCoord);\n" +
            "        return half4(baseCol.rgb * 1.04, baseCol.a);\n" +
            "    }\n" +
            "    float clampedSd = min(sd, 0.0);\n" +
            "    float edgeT = 1.0 - (-clampedSd / max(refractionHeight, 1.0));\n" +
            "    float d = domeProfile(edgeT) * refractionAmount;\n" +
            "    float gradR = min(radius * 1.45, min(halfSize.x, halfSize.y));\n" +
            "    float2 radialDir = centered / max(length(centered), 1.0);\n" +
            "    float2 grad = normalize(gradSdRoundedRect(centered, halfSize, gradR) + depthEffect * 0.65 * radialDir);\n" +
            "    float2 refracted = magCoord + d * grad;\n" +
            "    float dispFactor = chromaticAberration * (0.28 + 0.72 * edgeT);\n" +
            "    float2 dispOffset = grad * (d * 0.14 * dispFactor);\n" +
            "    half4 sR = content.eval(refracted + dispOffset);\n" +
            "    half4 sG = content.eval(refracted);\n" +
            "    half4 sB = content.eval(refracted - dispOffset);\n" +
            "    float fresnel = pow(clamp(edgeT, 0.0, 1.0), 2.4) * 0.16;\n" +
            "    half3 rgb = half3(sR.r, sG.g, sB.b) + half3(fresnel);\n" +
            "    return half4(rgb, sG.a);\n" +
            "}\n"

    /**
     * Dual-Angle iOS 26 Specular Fresnel Rim AGSL Shader:
     * - Primary 45° top-left bright studio catchlight.
     * - Secondary 225° bottom-right internal refraction bounce light.
     * - Live touch-position specular gloss hotspot when user presses/drags the glass surface.
     */
    const val DUAL_RIM_SPECULAR_AGSL =
        "uniform float2 size;\n" +
            "uniform float radius;\n" +
            "layout(color) uniform half4 color;\n" +
            "uniform float angle;\n" +
            "uniform float falloff;\n" +
            "uniform float2 touchPos;\n" +
            "uniform float touchStrength;\n" +
            SDF_LIB +
            "half4 main(float2 coord) {\n" +
            "    float2 halfSize = size * 0.5;\n" +
            "    float2 centered = coord - halfSize;\n" +
            "    float gradR = min(radius * 1.45, min(halfSize.x, halfSize.y));\n" +
            "    float2 grad = gradSdRoundedRect(centered, halfSize, gradR);\n" +
            "    float2 lightDir = float2(cos(angle), sin(angle));\n" +
            "    float dPrimary = max(dot(grad, -lightDir), 0.0);\n" +
            "    float dBounce = max(dot(grad, lightDir), 0.0);\n" +
            "    float rim = pow(dPrimary, falloff) * 1.05 + pow(dBounce, falloff * 1.45) * 0.48 + 0.14;\n" +
            "    float distTouch = length(coord - touchPos) / max(min(size.x, size.y), 1.0);\n" +
            "    float touchGloss = exp(-distTouch * distTouch * 3.8) * touchStrength * 0.85;\n" +
            "    float intensity = clamp(rim + touchGloss, 0.0, 1.35);\n" +
            "    return color * intensity;\n" +
            "}\n"

    /**
     * Self-contained iOS 26 Crystal Glass Body AGSL Shader for in-page Hero Cards (no RenderNode
     * recursion). Paints subtle liquid caustic sheen, Fresnel edge luminance & live touch gloss.
     */
    const val CRYSTAL_SURFACE_AGSL =
        "uniform float2 size;\n" +
            "uniform float radius;\n" +
            "uniform float2 touchPos;\n" +
            "uniform float touchStrength;\n" +
            SDF_LIB +
            "half4 main(float2 coord) {\n" +
            "    float2 halfSize = size * 0.5;\n" +
            "    float2 centered = coord - halfSize;\n" +
            "    float sd = sdRoundedRect(centered, halfSize, radius);\n" +
            "    float edgeDist = clamp(-sd / 34.0, 0.0, 1.0);\n" +
            "    float innerFresnel = pow(1.0 - edgeDist, 2.8) * 0.14;\n" +
            "    float2 uv = coord / max(size, float2(1.0));\n" +
            "    float diagSheen = pow(clamp(1.0 - (uv.x * 0.65 + uv.y * 0.85), 0.0, 1.0), 2.2) * 0.12;\n" +
            "    float bottomCaustic = pow(clamp(uv.x * 0.55 + uv.y * 0.75 - 0.35, 0.0, 1.0), 2.5) * 0.08;\n" +
            "    float distTouch = length(coord - touchPos) / max(min(size.x, size.y), 1.0);\n" +
            "    float touchPool = exp(-distTouch * distTouch * 3.2) * touchStrength * 0.22;\n" +
            "    half3 tint = half3(0.58, 0.78, 1.0) * (diagSheen + innerFresnel + touchPool)\n" +
            "        + half3(0.22, 0.84, 0.96) * bottomCaustic;\n" +
            "    float alpha = clamp(innerFresnel + diagSheen + bottomCaustic + touchPool, 0.0, 0.42);\n" +
            "    return half4(tint, alpha);\n" +
            "}\n"

    /**
     * Attaches iOS 26 tactile gel-press micro-squash + live touch-position specular callback.
     * Automatically skips shader updates on [PerformanceTier.ULTRA_LITE] while keeping crisp press feedback.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachGelPressAndSpecular(
        view: View,
        onTouchSpecular: ((x: Float, y: Float, strength: Float) -> Unit)? = null
    ) {
        view.setTag(com.edusync.core.designsystem.R.id.tag_tactile_press_attached, true)
        view.setOnTouchListener { v, ev ->
            val tier = AdaptiveUiEngine.getActiveTier(v.context)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (tier != PerformanceTier.ULTRA_LITE) {
                        Haptics.nav(v, dragging = false)
                    }
                    v.animate()
                        .scaleX(0.982f)
                        .scaleY(0.982f)
                        .setDuration(110L)
                        .setInterpolator(settleInterp)
                        .start()
                    if (tier == PerformanceTier.ULTRA || tier == PerformanceTier.BALANCED) {
                        onTouchSpecular?.invoke(ev.x, ev.y, 1f)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (tier == PerformanceTier.ULTRA || tier == PerformanceTier.BALANCED) {
                        onTouchSpecular?.invoke(ev.x, ev.y, 1f)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220L)
                        .setInterpolator(settleInterp)
                        .start()
                    if (tier == PerformanceTier.ULTRA || tier == PerformanceTier.BALANCED) {
                        onTouchSpecular?.invoke(ev.x, ev.y, 0f)
                    }
                }
            }
            false // Preserve click listeners & child interactions
        }
    }
}
