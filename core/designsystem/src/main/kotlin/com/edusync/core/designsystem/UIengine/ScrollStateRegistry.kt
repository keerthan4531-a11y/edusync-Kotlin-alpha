package com.edusync.core.designsystem.UIengine

import android.os.Parcelable
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.view.doOnPreDraw
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import java.util.LinkedHashMap

/**
 * Lightweight app-wide scroll position registry for pure Kotlin + XML Views.
 *
 * Saves and restores exact `ScrollView` / `NestedScrollView` / `HorizontalScrollView` offsets
 * and `RecyclerView.LayoutManager` Parcelable states keyed by Fragment/screen key so returning via
 * `<` Back, system Back, or bottom-nav tab switches lands at the exact previous position.
 *
 * Call [clearAll] on sign-out / account switch so a new user never inherits prior scroll offsets.
 */
object ScrollStateRegistry {

    const val NO_RESTORE_TAG = "no_scroll_restore"
    private const val MAX_ENTRIES = 64

    private data class SavedScrollEntry(
        val verticalOffsets: MutableMap<String, Int> = LinkedHashMap(),
        val horizontalOffsets: MutableMap<String, Int> = LinkedHashMap(),
        val recyclerStates: MutableMap<String, Parcelable> = LinkedHashMap()
    ) {
        fun hasMeaningfulState(): Boolean {
            return verticalOffsets.values.any { it > 0 } ||
                horizontalOffsets.values.any { it > 0 } ||
                recyclerStates.isNotEmpty()
        }
    }

    private val entries = object : LinkedHashMap<String, SavedScrollEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SavedScrollEntry>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Synchronized
    fun hasSavedState(screenKey: String): Boolean {
        return entries[screenKey]?.hasMeaningfulState() == true
    }

    @Synchronized
    fun saveTree(screenKey: String, root: View?) {
        if (screenKey.isBlank() || root == null) return
        val entry = SavedScrollEntry()
        collectScrollState(root, path = "r", entry = entry)
        if (entry.hasMeaningfulState()) {
            entries[screenKey] = entry
        } else {
            entries.remove(screenKey)
        }
    }

    @Synchronized
    fun restoreTree(screenKey: String, root: View?) {
        if (screenKey.isBlank() || root == null) return
        val snapshot = entries[screenKey] ?: return
        if (!snapshot.hasMeaningfulState()) return

        val copy = SavedScrollEntry(
            verticalOffsets = LinkedHashMap(snapshot.verticalOffsets),
            horizontalOffsets = LinkedHashMap(snapshot.horizontalOffsets),
            recyclerStates = LinkedHashMap(snapshot.recyclerStates)
        )

        root.doOnPreDraw {
            applyScrollState(root, path = "r", entry = copy, attempt = 0)
        }
    }

    /**
     * Restores a single scrollable container directly after async or deferred content populates.
     */
    @Synchronized
    fun restoreViewById(screenKey: String, root: View?, targetId: Int) {
        if (screenKey.isBlank() || root == null) return
        val snapshot = entries[screenKey] ?: return
        val target = root.findViewById<View>(targetId) ?: return
        val idKey = safeViewKey(target, "id")
        target.doOnPreDraw {
            when (target) {
                is RecyclerView -> {
                    val state = snapshot.recyclerStates[idKey]
                        ?: snapshot.recyclerStates.entries.firstOrNull { it.key.endsWith(":$idKey") }?.value
                    if (state != null && (target.adapter?.itemCount ?: 0) > 0) {
                        target.layoutManager?.onRestoreInstanceState(state)
                    }
                }
                is ScrollView -> {
                    val y = snapshot.verticalOffsets[idKey]
                        ?: snapshot.verticalOffsets.entries.firstOrNull { it.key.endsWith(":$idKey") }?.value
                    if (y != null && y > 0) target.scrollTo(target.scrollX, y)
                }
                is NestedScrollView -> {
                    val y = snapshot.verticalOffsets[idKey]
                        ?: snapshot.verticalOffsets.entries.firstOrNull { it.key.endsWith(":$idKey") }?.value
                    if (y != null && y > 0) target.scrollTo(target.scrollX, y)
                }
            }
        }
    }

    @Synchronized
    fun clearKey(screenKey: String) {
        entries.remove(screenKey)
    }

    @Synchronized
    fun clearPrefix(prefix: String) {
        val iter = entries.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next().startsWith(prefix)) iter.remove()
        }
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
    }

    private fun collectScrollState(view: View, path: String, entry: SavedScrollEntry) {
        if (view.tag == NO_RESTORE_TAG) return
        val key = safeViewKey(view, path)
        when (view) {
            is RecyclerView -> {
                val state = view.layoutManager?.onSaveInstanceState()
                if (state != null && (view.adapter?.itemCount ?: 0) > 0) {
                    entry.recyclerStates[key] = state
                }
            }
            is ScrollView -> {
                if (view.scrollY > 0) {
                    entry.verticalOffsets[key] = view.scrollY
                }
            }
            is NestedScrollView -> {
                if (view.scrollY > 0) {
                    entry.verticalOffsets[key] = view.scrollY
                }
            }
            is HorizontalScrollView -> {
                if (view.scrollX > 0) {
                    entry.horizontalOffsets[key] = view.scrollX
                }
            }
        }
        if (view is ViewGroup && view !is RecyclerView) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                collectScrollState(child, "$path/$i", entry)
            }
        }
    }

    private fun applyScrollState(view: View, path: String, entry: SavedScrollEntry, attempt: Int) {
        if (view.tag == NO_RESTORE_TAG || !view.isAttachedToWindow) return
        val key = safeViewKey(view, path)
        when (view) {
            is RecyclerView -> {
                val state = entry.recyclerStates[key]
                if (state != null) {
                    val count = view.adapter?.itemCount ?: 0
                    if (count > 0) {
                        view.layoutManager?.onRestoreInstanceState(state)
                    } else if (attempt < 5) {
                        view.postDelayed({
                            applyScrollState(view, path, entry, attempt + 1)
                        }, 80L)
                    }
                }
            }
            is ScrollView -> {
                val y = entry.verticalOffsets[key]
                if (y != null && y > 0) {
                    if (view.canScrollVertically(1) || view.childCount > 0) {
                        val contentH = view.getChildAt(0)?.height ?: 0
                        if (contentH > view.height || attempt >= 5) {
                            view.scrollTo(view.scrollX, y)
                        } else {
                            view.postDelayed({
                                applyScrollState(view, path, entry, attempt + 1)
                            }, 80L)
                        }
                    }
                }
            }
            is NestedScrollView -> {
                val y = entry.verticalOffsets[key]
                if (y != null && y > 0) {
                    val contentH = view.getChildAt(0)?.height ?: 0
                    if (contentH > view.height || attempt >= 5) {
                        view.scrollTo(view.scrollX, y)
                    } else if (attempt < 5) {
                        view.postDelayed({
                            applyScrollState(view, path, entry, attempt + 1)
                        }, 80L)
                    }
                }
            }
            is HorizontalScrollView -> {
                val x = entry.horizontalOffsets[key]
                if (x != null && x > 0) {
                    view.scrollTo(x, view.scrollY)
                }
            }
        }
        if (view is ViewGroup && view !is RecyclerView) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                applyScrollState(child, "$path/$i", entry, attempt)
            }
        }
    }

    private fun safeViewKey(view: View, path: String): String {
        val entryName = if (view.id != View.NO_ID) {
            runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
        } else null
        return if (!entryName.isNullOrBlank()) "$path:$entryName" else path
    }
}
