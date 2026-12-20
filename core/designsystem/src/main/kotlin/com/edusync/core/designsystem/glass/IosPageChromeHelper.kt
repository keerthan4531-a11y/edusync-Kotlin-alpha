package com.edusync.core.designsystem.glass

import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.PerformanceTier

/**
 * Whole-App iOS 26 Luxury Page Chrome & Dynamic Material Engine.
 *
 * Automatically applied to EVERY Fragment across all 12 modules (Student, Stage 1–4, Faculty, HOD)
 * from MainActivity's FragmentLifecycleCallbacks:
 *  1. Detects primary scroll surface & drives smooth scroll-reactive Top Bar glass morphing + collapsing title.
 *  2. Upgrades legacy text "← Back" / "← ..." pills across all inner pages into sleek iOS 26 chevron capsules.
 *  3. Elevates legacy 20–23sp headings to tight-tracked display titles & ensures floating-chrome safe padding.
 *  4. Recursively unclips parent ViewGroups so Ceramic Light & Obsidian Dark Neumorphism 2.0 Gaussian shadows never clip.
 *  5. Attaches lightweight dynamic hierarchy observers to LinearLayout containers so cards/pills added dynamically
 *     at runtime (StateFlow updates, removeAllViews() + addView()) automatically receive full 2026 Neumorphism/Liquid Glass!
 *  6. Applies crisp, subtle iOS entrance elevation motion (respecting Reduce Motion accessibility).
 */
object IosPageChromeHelper {

    fun interface ScrollChromeCallback {
        fun onScrollFractionChanged(fraction: Float, inferredTitle: String?)
    }

    fun enhanceFragmentView(
        root: View,
        fallbackTitle: String?,
        hideInlineBackButtons: Boolean = false,
        scrollCallback: ScrollChromeCallback
    ) {
        val primaryTitleView = findPrimaryScreenTitleView(root)
        val inferredTitle = primaryTitleView?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackTitle
        scrollCallback.onScrollFractionChanged(0f, inferredTitle)

        polishLegacyBackButtons(root, hideInlineBackButtons)
        polishEditorialHierarchy(root, primaryTitleView)
        ensureShadowBleed(root)
        attachDynamicMaterialObservers(root, depth = 0)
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
            val entryName = if (view.id != View.NO_ID) {
                runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
            } else {
                null
            }
            val text = view.text?.toString()?.trim().orEmpty()
            val isGreeting = entryName == "tvHomeGreeting" ||
                text.startsWith("Good morning", ignoreCase = true) ||
                text.startsWith("Good afternoon", ignoreCase = true) ||
                text.startsWith("Good evening", ignoreCase = true)
            if (!isGreeting) {
                val sp = view.textSize / (view.resources.displayMetrics.density * view.resources.configuration.fontScale.coerceAtLeast(0.5f))
                val isLarge = sp >= 19.5f
                val isKnownHeader = sp >= 17f &&
                    entryName in setOf("tvTitle", "tvHodGreeting", "tvClassName", "tvDetailTitle")
                if (text.length in 2..36 && (isLarge || isKnownHeader) && !text.startsWith("←") && !text.startsWith("‹")) {
                    return view
                }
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
     * Handles legacy inline "← Back" / "← Stage ..." pills across all feature modules:
     * - When MainActivity's top-bar back button is already active ([hideInlineBackButtons]),
     *   hides redundant inline page back buttons cleanly so users never see double back buttons.
     * - Preserves directional controls like "← W" or flashcard prev arrows ("←").
     */
    private fun polishLegacyBackButtons(view: View, hideInlineBackButtons: Boolean) {
        if (view is TextView) {
            val raw = view.text?.toString()?.trim().orEmpty()
            val isPageBackPill = raw == "← Back" ||
                raw.startsWith("← Stage") ||
                raw == "‹  Back" ||
                raw.startsWith("‹  Stage")
            if (isPageBackPill) {
                if (hideInlineBackButtons) {
                    view.visibility = View.GONE
                    val parent = view.parent as? LinearLayout
                    if (parent != null && parent.orientation == LinearLayout.HORIZONTAL) {
                        val idx = parent.indexOfChild(view)
                        if (idx == 0 && parent.childCount > 1) {
                            val next = parent.getChildAt(1)
                            val lp = next?.layoutParams as? ViewGroup.MarginLayoutParams
                            if (lp != null && lp.marginStart > 0 && next is TextView) {
                                lp.marginStart = 0
                                next.layoutParams = lp
                            }
                        }
                    }
                } else if (raw.startsWith("←")) {
                    val label = raw.removePrefix("←").trim().ifEmpty { "Back" }
                    val density = view.resources.displayMetrics.density
                    view.text = "‹  $label"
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
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                polishLegacyBackButtons(view.getChildAt(i), hideInlineBackButtons)
            }
        }
    }

    /**
     * Whole-app editorial polish:
     * - Elevates legacy 20–23.5sp headings to crisp iOS 26 tight-tracked display titles.
     * - Ensures comfortable 18dp horizontal gutters and safe floating-chrome clearance (104dp top / 114dp bottom)
     *   for legacy inner screens (e.g. older Stage 1–3 practice screens with 84dp top / 96dp bottom).
     */
    private fun polishEditorialHierarchy(root: View, primaryTitleView: TextView?) {
        val dm = root.resources.displayMetrics
        if (primaryTitleView != null) {
            val sp = primaryTitleView.textSize / (dm.density * root.resources.configuration.fontScale.coerceAtLeast(0.5f))
            val rowParent = (primaryTitleView.parent as? View)?.parent as? LinearLayout
            val inCompactActionRow = rowParent != null &&
                rowParent.orientation == LinearLayout.HORIZONTAL &&
                rowParent.childCount > 1
            if (sp in 20f..23.5f && !inCompactActionRow) {
                primaryTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24.5f)
                primaryTitleView.letterSpacing = -0.03f
            }
        }

        val targetPadH = (18 * dm.density).toInt()
        val minFloatingTop = (102 * dm.density).toInt()
        val legacyTopLow = (72 * dm.density).toInt()
        val targetBottom = (114 * dm.density).toInt()
        val legacyBottomLow = (80 * dm.density).toInt()

        val targetSurface = findFirstScrollContainer(root) ?: root
        if (targetSurface is ScrollView || targetSurface is NestedScrollView || targetSurface === root) {
            val left = if (targetSurface.paddingLeft in 1 until targetPadH) targetPadH else targetSurface.paddingLeft
            val right = if (targetSurface.paddingRight in 1 until targetPadH) targetPadH else targetSurface.paddingRight
            val top = if (targetSurface.paddingTop in legacyTopLow until minFloatingTop) {
                (104 * dm.density).toInt()
            } else {
                targetSurface.paddingTop
            }
            val bottom = if (targetSurface.paddingBottom in legacyBottomLow until targetBottom) {
                targetBottom
            } else {
                targetSurface.paddingBottom
            }
            if (left != targetSurface.paddingLeft || right != targetSurface.paddingRight ||
                top != targetSurface.paddingTop || bottom != targetSurface.paddingBottom
            ) {
                targetSurface.updatePadding(left = left, top = top, right = right, bottom = bottom)
            }
        }
    }

    /**
     * Recursively attaches lightweight hierarchy listeners to LinearLayout containers so ANY view
     * dynamically inserted after onViewCreated (StateFlow lists, practice drills, chat bubbles,
     * dynamic filter pills) automatically receives Ceramic Light / Obsidian Dark Neumorphism 2.0
     * or iOS 26 Liquid Glass rims + unclipped shadow bleed.
     */
    private fun attachDynamicMaterialObservers(view: View, depth: Int) {
        if (depth > 3 || view !is ViewGroup || view is RecyclerView) return
        if (view is LinearLayout &&
            view.background == null &&
            view.getTag(R.id.tag_dynamic_material_observer) != true
        ) {
            view.setTag(R.id.tag_dynamic_material_observer, true)
            val pendingChildren = ArrayList<View>(4)
            var restylePosted = false
            val isNeu = ThemeManager.isAnyNeumorphism(view.context)
            val restylePending = Runnable {
                restylePosted = false
                if (!view.isAttachedToWindow) {
                    pendingChildren.clear()
                    return@Runnable
                }
                for (i in 0 until pendingChildren.size) {
                    val child = pendingChildren[i]
                    if (child.parent === view) {
                        ThemeManager.applyAppearanceToTree(child)
                        GlassRimHelper.applyToTree(child)
                        if (isNeu) unclipRecursive(child, depth = 0)
                    }
                }
                pendingChildren.clear()
                if (isNeu) {
                    ThemeManager.canUnclipForShadowBleed(view).let { allowed ->
                        if (allowed) {
                            view.clipChildren = false
                            view.clipToPadding = false
                        }
                    }
                }
            }
            view.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View?, child: View?) {
                    if (child == null) return
                    pendingChildren.add(child)
                    if (!restylePosted) {
                        restylePosted = true
                        view.post(restylePending)
                    }
                }

                override fun onChildViewRemoved(parent: View?, child: View?) {
                    if (child != null) pendingChildren.remove(child)
                }
            })
        }
        for (i in 0 until view.childCount) {
            attachDynamicMaterialObservers(view.getChildAt(i), depth + 1)
        }
    }

    /**
     * Recursively disables child clipping on non-RecyclerView ViewGroups in Neumorphism 2.0 modes
     * so Gaussian extruded dual-shadows render softly without hard box cutoff on any page.
     */
    private fun ensureShadowBleed(view: View) {
        if (!ThemeManager.isAnyNeumorphism(view.context)) {
            return
        }
        unclipRecursive(view, depth = 0)
    }

    private fun unclipRecursive(view: View, depth: Int) {
        if (depth > 8 || view !is ViewGroup || view is RecyclerView) return
        if (ThemeManager.canUnclipForShadowBleed(view)) {
            view.clipChildren = false
            view.clipToPadding = false
        }
        for (i in 0 until view.childCount) {
            unclipRecursive(view.getChildAt(i), depth + 1)
        }
    }

    private fun animateSubtleEntrance(root: View) {
        if (root.getTag(R.id.tag_stagger_animated) == true) return
        val tier = AdaptiveUiEngine.getActiveTier(root.context)
        if (tier == PerformanceTier.LITE || tier == PerformanceTier.ULTRA_LITE) return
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
            // Subtle translation glide without snapping alpha to 0f (prevents 1-frame blink after post{})
            child.translationY = 8f * density
            child.animate()
                .translationY(0f)
                .setStartDelay(i * 22L)
                .setDuration(220L)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
        }
    }
}
