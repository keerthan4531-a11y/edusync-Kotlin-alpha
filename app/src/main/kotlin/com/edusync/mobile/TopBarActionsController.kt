package com.edusync.mobile

import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.R as DesignR

/**
 * Lifts each non-Home Fragment's live action buttons (e.g., `+ Create`, Search, `+ Compose`,
 * `Mark all read`, `Clear All`, `+ Join Code`, `My Path ›`) directly into the global top bar
 * alongside its page heading — eliminating stacked duplicate headers across all 12 modules.
 *
 * Reparents the live View instances so Fragment ViewBinding references, dynamic `.text`,
 * `.visibility`, `.isEnabled`, and click listeners continue working automatically.
 * Clears container references in [onFragmentViewDestroyed] to prevent leaks on 2GB RAM devices.
 */
object TopBarActionsController {

    private var activeOwnerId: Int = 0

    private val ACTION_IDS = listOf(
        "btnAction",
        "btnSearch",
        "btnComposeMail",
        "btnSearchMail",
        "btnMarkAllRead",
        "btnClearAllNotifs",
        "btnClearChat",
        "tvTopPromptDiffPill",
        "btnJoinClass",
        "btnOpenLearningPath",
        "btnQuestReset",
        "btnQuestHint",
        "btnBugReset",
        "btnBugHint",
        "btnBossReset",
        "btnBossHint",
        "btnArenaLang",
        "btnArenaReset",
        "btnArenaHint",
        "btnCoachReset",
        "btnDevPathReset",
        "btnDevPathHint",
        "btnPuzzleReset",
        "btnPuzzleHint",
        "tvPredictStreak",
        "tvPlaygroundRuns",
        "tvStage3Pill",
        "tvProblemsCountPill",
        "tvReposCountPill",
        "tvSquadsCountPill",
        "tvSquadChannelPill",
        "tvJobsCountPill",
        "tvPortfolioCountPill",
        "tvResumeCountPill",
        "tvScorerScorePill",
        "tvMatcherCountPill",
        "tvAptitudeCountPill",
        "tvLinkedInCountPill",
        "tvHiringCountPill",
        "tvAlumniCountPill",
        "tvInterviewCountPill",
        "btnNewProject",
        "tvShopCoins",
        "tvBattleTimer"
    )

    private val DUPLICATE_TITLE_IDS = setOf("tvTitle", "tvSubtitle")

    fun clear(container: LinearLayout) {
        container.removeAllViews()
        container.visibility = View.GONE
        activeOwnerId = 0
    }

    fun onFragmentViewDestroyed(fragment: Fragment, container: LinearLayout) {
        if (System.identityHashCode(fragment) == activeOwnerId) {
            clear(container)
        }
    }

    fun attach(
        fragment: Fragment,
        fragmentRoot: View,
        container: LinearLayout,
        safeTopPadPx: Int
    ) {
        val header = TopBarTitleResolver.resolve(fragment)
        if (header.isHome) {
            clear(container)
            return
        }

        // Prevent duplicate resume calls from clearing actions already lifted for this fragment
        val ownerId = System.identityHashCode(fragment)
        if (ownerId == activeOwnerId && container.childCount > 0) {
            container.visibility = View.VISIBLE
            return
        }

        clear(container)
        activeOwnerId = ownerId

        val ctx = container.context
        val res = ctx.resources
        val density = res.displayMetrics.density
        val size36 = (36f * density + 0.5f).toInt()
        val gap8 = (8f * density + 0.5f).toInt()

        var hidAnyHeaderRow = false
        val rowsToCheckHide = LinkedHashSet<ViewGroup>()

        // 1. Hide redundant inline subtitles & titles in shared Faculty / HOD / AI Admin headers
        for (idName in DUPLICATE_TITLE_IDS) {
            val v = findViewByName(fragmentRoot, res, ctx.packageName, idName) ?: continue
            v.visibility = View.GONE
            if (idName == "tvTitle") {
                val p = v.parent as? ViewGroup
                val gp = p?.parent as? ViewGroup
                if (gp != null && gp != fragmentRoot && gp.id == View.NO_ID) {
                    rowsToCheckHide.add(gp)
                } else if (p != null && p != fragmentRoot) {
                    rowsToCheckHide.add(p)
                }
            }
        }

        // 2. Lift live action views into the global top bar
        val isNotifications = fragment::class.java.simpleName == "NotificationsFragment"
        for (idName in ACTION_IDS) {
            val v = findViewByName(fragmentRoot, res, ctx.packageName, idName) ?: continue
            val parentRow = v.parent as? ViewGroup
            parentRow?.removeView(v)

            // Compact Notifications top-bar buttons to crisp 36dp circular icon pills
            if (isNotifications && (idName == "btnMarkAllRead" || idName == "btnClearAllNotifs")) {
                compactToIconPill(v, size36)
            }
            if (idName == "btnClearChat" || idName == "tvTopPromptDiffPill" ||
                idName == "btnQuestReset" || idName == "btnQuestHint" ||
                idName == "tvShopCoins" || idName == "tvPredictStreak" || idName == "tvPlaygroundRuns" || idName == "tvStage3Pill" || idName == "btnNewProject") {
                v.visibility = View.VISIBLE
            }

            val isSquareIcon = v is ImageView ||
                (isNotifications && (idName == "btnMarkAllRead" || idName == "btnClearAllNotifs")) ||
                idName == "btnClearChat"
            val isBadge = idName == "tvTopPromptDiffPill" || idName == "tvBattleTimer" || idName == "tvShopCoins" || idName == "tvPredictStreak" || idName == "tvPlaygroundRuns" || idName == "tvStage3Pill" || idName == "tvProblemsCountPill" || idName == "tvReposCountPill" || idName == "tvSquadsCountPill" || idName == "tvSquadChannelPill" || idName == "tvJobsCountPill" || idName == "tvPortfolioCountPill" || idName == "tvResumeCountPill" || idName == "tvScorerScorePill" || idName == "tvMatcherCountPill" || idName == "tvAptitudeCountPill" || idName == "tvLinkedInCountPill" || idName == "tvHiringCountPill" || idName == "tvAlumniCountPill" || idName == "tvInterviewCountPill"
            val lp = LinearLayout.LayoutParams(
                if (isSquareIcon) size36 else ViewGroup.LayoutParams.WRAP_CONTENT,
                if (isBadge) (30f * density + 0.5f).toInt() else size36
            ).apply {
                if (container.childCount > 0) {
                    marginStart = gap8
                }
                marginEnd = 0
            }
            v.layoutParams = lp
            if (v is TextView) {
                v.minHeight = if (isBadge) (30f * density + 0.5f).toInt() else size36
                v.maxLines = 1
                if (isBadge) {
                    v.gravity = android.view.Gravity.CENTER
                    val hPad = (13f * density + 0.5f).toInt()
                    v.setPadding(hPad, 0, hPad, 0)
                }
            }
            container.addView(v)

            if (parentRow != null && parentRow != fragmentRoot) {
                if (idName == "btnAction" || idName == "btnSearch" || idName == "btnMarkAllRead" || idName == "btnClearAllNotifs") {
                    rowsToCheckHide.add(parentRow)
                }
            }
        }

        // 3. Hide now-empty inline header rows so content sits right beneath the single top bar
        for (row in rowsToCheckHide) {
            val hasVisibleContent = (0 until row.childCount).any { idx ->
                val child = row.getChildAt(idx)
                child.visibility == View.VISIBLE &&
                    !(child is ViewGroup && child.childCount > 0 && (0 until child.childCount).all { c ->
                        child.getChildAt(c).visibility != View.VISIBLE
                    })
            }
            if (!hasVisibleContent) {
                row.visibility = View.GONE
                hidAnyHeaderRow = true
            }
        }

        // 4. Preserve exact safe top clearance beneath the floating top bar when header row was hidden
        if (hidAnyHeaderRow && fragmentRoot.paddingTop < safeTopPadPx) {
            fragmentRoot.updatePadding(top = safeTopPadPx)
        }

        container.visibility = if (container.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun compactToIconPill(view: View, sizePx: Int) {
        view.setPadding(0, 0, 0, 0)
        view.setBackgroundResource(DesignR.drawable.bg_glass_pill)
        if (view is LinearLayout) {
            view.gravity = android.view.Gravity.CENTER
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                when (child) {
                    is TextView -> child.visibility = View.GONE
                    is ImageView -> {
                        val iconSize = (sizePx * 0.48f).toInt()
                        child.layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                    }
                }
            }
        }
    }

    private fun findViewByName(
        root: View,
        res: Resources,
        pkg: String,
        idName: String
    ): View? {
        val id = res.getIdentifier(idName, "id", pkg)
        if (id == 0) return null
        return root.findViewById(id)
    }
}
