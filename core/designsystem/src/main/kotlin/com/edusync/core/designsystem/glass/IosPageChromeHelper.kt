package com.edusync.core.designsystem.glass

import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.ThemeManager

/**
 * Whole-App iOS 26 Luxury Page Chrome Engine.
 *
 * Automatically applied to EVERY Fragment across all modules (Student, Stage 1–4, Faculty, HOD, AI Admin)
 * from MainActivity's FragmentLifecycleCallbacks:
 *  1. Detects primary scroll surface & drives smooth scroll-reactive Top Bar glass morphing + collapsing title.
 *  2. Upgrades legacy text "← Back" pills across all inner pages into sleek, refined iOS floating back pills.
 *  3. Gently elevates primary page titles & horizontal breathing room for cohesive flagship iOS 26 editorial rhythm.
 *  4. Recursively unclips parent ViewGroups so Ceramic Light & Obsidian Dark Neumorphism 2.0 Gaussian shadows never clip.
 *  5. Applies crisp, subtle iOS entrance elevation motion (respecting Reduce Motion accessibility).
 */
object IosPageChromeHelper {

    fun interface ScrollChromeCallback {
        fun onScrollFractionChanged(fraction: Float, inferredTitle: String?)
    }

    fun enhanceFragmentView(
        root: View,
        fallbackTitle: String?,
        scrollCallback: ScrollChromeCallback
    ) {
        val primaryTitleView = findPrimaryScreenTitleView(root)
        val inferredTitle = primaryTitleView?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackTitle
        scrollCallback.onScrollFractionChanged(0f, inferredTitle)

        polishLegacyBackButtons(root)
        polishEditorialHierarchy(root, primaryTitleView)
        ensureShadowBleed(root)
        attachScrollObserver(root, inferredTitle, scrollCallback)
        animateSubtleEntrance(root)
    }

    private fun attachScrollObserver(
        root: View,
        inferredTitle: String?,
        callback: ScrollChromeCallback
    ) {
        val density = root.resources.displayMetrics.density
        val thresholdPx = 42f * density

        val scrollView = findFirstScrollContainer(root)
        when (scrollView) {
            is ScrollView -> {
                scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                    val frac = (scrollY / thresholdPx).coerceIn(0f, 1f)
                    callback.onScrollFractionChanged(frac, inferredTitle)
                }
            }
            is NestedScrollView -> {
                scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                    val frac = (scrollY / thresholdPx).coerceIn(0f, 1f)
                    callback.onScrollFractionChanged(frac, inferredTitle)
                }
            }
            is RecyclerView -> {
                var accumY = 0
                scrollView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                        accumY = (accumY + dy).coerceAtLeast(0)
                        val frac = (accumY / thresholdPx).coerceIn(0f, 1f)
                        callback.onScrollFractionChanged(frac, inferredTitle)
                    }
                })
            }
        }
    }

    private fun findFirstScrollContainer(view: View): View? {
        if (view is ScrollView || view is NestedScrollView) return view
        if (view is RecyclerView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findFirstScrollContainer(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun findPrimaryScreenTitleView(view: View): TextView? {
        if (view is TextView) {
            val text = view.text?.toString()?.trim().orEmpty()
            val sp = view.textSize / view.resources.displayMetrics.scaledDensity
            if (text.length in 2..36 && sp >= 19.5f && !text.startsWith("←") && !text.startsWith("‹")) {
                return view
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findPrimaryScreenTitleView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    /**
     * Automatically refines legacy "← Back" pills across all feature modules into sleek
     * iOS 26 compact chevron-back capsules ("‹ Back") with tighter optical balance.
     */
    private fun polishLegacyBackButtons(view: View) {
        if (view is TextView) {
            val raw = view.text?.toString()?.trim().orEmpty()
            if (raw.equals("← Back", ignoreCase = true) || raw == "←") {
                val density = view.resources.displayMetrics.density
                view.text = "‹  Back"
                view.letterSpacing = -0.015f
                view.gravity = Gravity.CENTER
                view.minHeight = (36 * density).toInt()
                view.setPadding(
                    (13 * density).toInt(),
                    0,
                    (15 * density).toInt(),
                    0
                )
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                polishLegacyBackButtons(view.getChildAt(i))
            }
        }
    }

    /**
     * Whole-app editorial polish: elevates legacy 20–23sp headings to crisp iOS 26 tight-tracked
     * display titles and ensures comfortable 18dp horizontal gutters on root scroll surfaces.
     */
    private fun polishEditorialHierarchy(root: View, primaryTitleView: TextView?) {
        val dm = root.resources.displayMetrics
        if (primaryTitleView != null) {
            val sp = primaryTitleView.textSize / dm.scaledDensity
            if (sp in 20f..23.5f) {
                primaryTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24.5f)
                primaryTitleView.letterSpacing = -0.03f
            }
        }

        val targetPadH = (18 * dm.density).toInt()
        val scroll = findFirstScrollContainer(root)
        if (scroll is ScrollView || scroll is NestedScrollView) {
            if (scroll.paddingLeft in 1 until targetPadH && scroll.paddingRight in 1 until targetPadH) {
                scroll.updatePadding(left = targetPadH, right = targetPadH)
            }
        }
    }

    /**
     * Recursively disables child clipping on non-RecyclerView ViewGroups in Neumorphism 2.0 modes
     * so Gaussian extruded dual-shadows render softly without hard box cutoff on any page.
     */
    private fun ensureShadowBleed(view: View) {
        if (!ThemeManager.isLightNeumorphism(view.context) && !ThemeManager.isDarkNeumorphism(view.context)) {
            return
        }
        unclipRecursive(view, depth = 0)
    }

    private fun unclipRecursive(view: View, depth: Int) {
        if (depth > 8 || view !is ViewGroup || view is RecyclerView) return
        view.clipChildren = false
        if (view !is HorizontalScrollView) {
            view.clipToPadding = false
        }
        for (i in 0 until view.childCount) {
            unclipRecursive(view.getChildAt(i), depth + 1)
        }
    }

    private fun animateSubtleEntrance(root: View) {
        val reduceMotion = runCatching {
            Settings.Global.getFloat(
                root.context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
        if (reduceMotion) return

        val scrollChild = when (val sc = findFirstScrollContainer(root)) {
            is ScrollView -> sc.getChildAt(0) as? ViewGroup
            is NestedScrollView -> sc.getChildAt(0) as? ViewGroup
            else -> root as? ViewGroup
        } ?: return

        val density = root.resources.displayMetrics.density
        val count = minOf(scrollChild.childCount, 5)
        for (i in 0 until count) {
            val child = scrollChild.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE) continue
            child.alpha = 0f
            child.translationY = 12f * density
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(i * 28L)
                .setDuration(260L)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
        }
    }
}
