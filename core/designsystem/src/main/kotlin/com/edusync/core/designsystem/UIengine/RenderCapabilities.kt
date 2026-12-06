package com.edusync.core.designsystem.UIengine

import android.os.Build

/**
 * Immutable rendering capability budget for a resolved [PerformanceTier].
 * Every glass view, neumorphic drawable, glow, ring, waveform, and transition reads from this
 * object so visual richness scales gracefully without frame drops on Android 10/11 hardware.
 */
data class RenderCapabilities(
    val tier: PerformanceTier,
    val enableLiveBackdropBlur: Boolean,
    val enableAgslRefraction: Boolean,
    val enableTiltSpecular: Boolean,
    val enableGlassNoise: Boolean,
    val enableSaveLayerFade: Boolean,
    val enableNeumorphicBlurShadow: Boolean,
    val neumorphicBlurScale: Float,
    val enableConcaveInnerBlur: Boolean,
    val enableLuminousGlowBlur: Boolean,
    val enableXpRingGlow: Boolean,
    val enableXpRingGrooveBlur: Boolean,
    val enableFrostTransitionBlur: Boolean,
    val enableTactileSprings: Boolean,
    val waveformFrameIntervalMs: Long,
    val waveformBarCount: Int,
    val animationDurationScale: Float
) {
    companion object {
        fun forTier(
            tier: PerformanceTier,
            apiLevel: Int = Build.VERSION.SDK_INT,
            reduceMotion: Boolean = false
        ): RenderCapabilities {
            val supportsRenderEffect = apiLevel >= Build.VERSION_CODES.S
            val supportsAgsl = apiLevel >= Build.VERSION_CODES.TIRAMISU

            return when (tier) {
                PerformanceTier.ULTRA -> RenderCapabilities(
                    tier = PerformanceTier.ULTRA,
                    enableLiveBackdropBlur = supportsRenderEffect,
                    enableAgslRefraction = supportsAgsl,
                    enableTiltSpecular = supportsAgsl && !reduceMotion,
                    enableGlassNoise = true,
                    enableSaveLayerFade = supportsRenderEffect,
                    enableNeumorphicBlurShadow = true,
                    neumorphicBlurScale = 1.0f,
                    enableConcaveInnerBlur = true,
                    enableLuminousGlowBlur = true,
                    enableXpRingGlow = true,
                    enableXpRingGrooveBlur = true,
                    enableFrostTransitionBlur = supportsRenderEffect && !reduceMotion,
                    enableTactileSprings = !reduceMotion,
                    waveformFrameIntervalMs = 16L,
                    waveformBarCount = 28,
                    animationDurationScale = if (reduceMotion) 0.5f else 1.0f
                )

                PerformanceTier.BALANCED -> RenderCapabilities(
                    tier = PerformanceTier.BALANCED,
                    enableLiveBackdropBlur = supportsRenderEffect,
                    enableAgslRefraction = false,
                    enableTiltSpecular = false,
                    enableGlassNoise = false,
                    enableSaveLayerFade = false,
                    enableNeumorphicBlurShadow = true,
                    neumorphicBlurScale = 0.56f,
                    enableConcaveInnerBlur = false,
                    enableLuminousGlowBlur = false,
                    enableXpRingGlow = true,
                    enableXpRingGrooveBlur = false,
                    enableFrostTransitionBlur = false,
                    enableTactileSprings = !reduceMotion,
                    waveformFrameIntervalMs = 33L,
                    waveformBarCount = 22,
                    animationDurationScale = if (reduceMotion) 0.5f else 0.85f
                )

                PerformanceTier.LITE -> RenderCapabilities(
                    tier = PerformanceTier.LITE,
                    enableLiveBackdropBlur = false,
                    enableAgslRefraction = false,
                    enableTiltSpecular = false,
                    enableGlassNoise = false,
                    enableSaveLayerFade = false,
                    enableNeumorphicBlurShadow = false,
                    neumorphicBlurScale = 0f,
                    enableConcaveInnerBlur = false,
                    enableLuminousGlowBlur = false,
                    enableXpRingGlow = false,
                    enableXpRingGrooveBlur = false,
                    enableFrostTransitionBlur = false,
                    enableTactileSprings = false,
                    waveformFrameIntervalMs = 55L,
                    waveformBarCount = 18,
                    animationDurationScale = if (reduceMotion) 0.4f else 0.65f
                )

                PerformanceTier.ULTRA_LITE -> RenderCapabilities(
                    tier = PerformanceTier.ULTRA_LITE,
                    enableLiveBackdropBlur = false,
                    enableAgslRefraction = false,
                    enableTiltSpecular = false,
                    enableGlassNoise = false,
                    enableSaveLayerFade = false,
                    enableNeumorphicBlurShadow = false,
                    neumorphicBlurScale = 0f,
                    enableConcaveInnerBlur = false,
                    enableLuminousGlowBlur = false,
                    enableXpRingGlow = false,
                    enableXpRingGrooveBlur = false,
                    enableFrostTransitionBlur = false,
                    enableTactileSprings = false,
                    waveformFrameIntervalMs = 66L,
                    waveformBarCount = 14,
                    animationDurationScale = if (reduceMotion) 0.35f else 0.55f
                )
            }
        }
    }
}
