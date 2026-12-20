package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.databinding.ViewInixaBrandFooterBinding

/**
 * Reusable pure Kotlin + XML "from [INIXA emblem] INIXA" brand attribution footer.
 *
 * Uses the official INIXA brand artwork (orbital emblem + metallic wordmark) so the
 * lockup and letterforms match the company logo exactly instead of a font approximation:
 *  - Line 1: "from" (12sp Inter Regular, muted neutral)
 *  - Line 2: 24dp emblem + 6dp gap + official INIXA wordmark (~60.5dp wide)
 *
 * Dark mode renders the artwork untouched (exact reference metallic silver + cyan glow).
 * Light mode tints the artwork with the dark-navy token (#0F172A) so the identical shapes
 * keep full contrast on light surfaces.
 *
 * Supports explicit [isDark] override for cross-product reuse, and reserves
 * `28dp + safeBottomInset` bottom padding so it never collides with gesture bars.
 */
class InixaBrandFooter @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val binding: ViewInixaBrandFooterBinding =
        ViewInixaBrandFooterBinding.inflate(LayoutInflater.from(context), this)

    private val density: Float = resources.displayMetrics.density
    private val baseBottomPaddingPx: Int = (BOTTOM_PADDING_DP * density).toInt()
    private var safeBottomInsetPx: Int = 0

    /** Theme mode used by the footer colors. Defaults to the app's current dark/light mode. */
    var isDark: Boolean = ThemeManager.isDarkMode(context)
        set(value) {
            if (field == value) return
            field = value
            applyTheme()
        }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        applySafeBottomInset(0)
        applyTheme()
    }

    fun setDarkMode(isDark: Boolean) {
        this.isDark = isDark
    }

    fun setThemeMode(isDark: Boolean) {
        this.isDark = isDark
    }

    /**
     * Applies the system gesture/navigation bar inset below the footer content,
     * keeping a constant 28dp visual gap above it.
     */
    fun applySafeBottomInset(insetBottomPx: Int) {
        safeBottomInsetPx = insetBottomPx.coerceAtLeast(0)
        val horizontal = (HORIZONTAL_PADDING_DP * density).toInt()
        setPadding(
            horizontal,
            0,
            horizontal,
            baseBottomPaddingPx + safeBottomInsetPx
        )
    }

    private fun applyTheme() {
        val mutedColor = ContextCompat.getColor(
            context,
            if (isDark) R.color.inixa_brand_muted_dark else R.color.inixa_brand_muted_light
        )
        val wordmarkColor = ContextCompat.getColor(
            context,
            if (isDark) R.color.inixa_brand_wordmark_dark else R.color.inixa_brand_wordmark_light
        )
        binding.tvInixaFrom.setTextColor(mutedColor)
        if (isDark) {
            // Official metallic/cyan artwork untouched on dark surfaces (exact brand rendering)
            binding.ivInixaSymbol.clearColorFilter()
            binding.ivInixaWordmark.clearColorFilter()
        } else {
            // Same exact artwork shapes, recolored for crisp contrast on light surfaces
            binding.ivInixaSymbol.setColorFilter(wordmarkColor, PorterDuff.Mode.SRC_IN)
            binding.ivInixaWordmark.setColorFilter(wordmarkColor, PorterDuff.Mode.SRC_IN)
        }
    }

    private companion object {
        const val BOTTOM_PADDING_DP = 28f
        const val HORIZONTAL_PADDING_DP = 16f
    }
}
