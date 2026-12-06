package com.edusync.core.designsystem.UIengine

import android.view.View
import android.view.ViewStub
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper

/**
 * Deferred [ViewStub] Lazy Inflation Engine for heavy XML dashboards (e.g. Student Home).
 *
 * Keeps initial frame-1 inflation ultra-fast on 2GB RAM phones by letting above-the-fold
 * hero content draw first, then lazily inflating below-the-fold sections (Badges, Podium,
 * Leaderboard) right after the first frame and applying full EduSync material theming +
 * low-RAM scroll optimizations automatically.
 */
object LazySectionInflator {

    fun inflateAfterFirstFrame(
        hostRoot: View,
        stub: ViewStub,
        onInflated: (View) -> Unit
    ) {
        hostRoot.post {
            if (!hostRoot.isAttachedToWindow) return@post
            val inflated = runCatching { stub.inflate() }.getOrNull() ?: return@post
            ThemeManager.applyAppearanceToTree(inflated)
            GlassRimHelper.applyToTree(inflated)
            LowRamRenderGuard.optimizeScrollTree(inflated)
            onInflated(inflated)
        }
    }
}
