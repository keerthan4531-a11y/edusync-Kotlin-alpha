package com.edusync.feature.stage2.quest

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.CodeQuestCatalog
import com.edusync.core.model.CodeQuestMission
import com.edusync.feature.stage2.databinding.FragmentCodeQuestBinding
import com.edusync.feature.stage2.databinding.ItemCodeQuestLevelBinding
import kotlinx.coroutines.launch

/**
 * Clean Hub-first Code Quest campaign screen.
 *
 * Displays overall mission progress and vertically stacked level/mission cards with strictly
 * mutually exclusive Loading | Empty | Error | Success states. Never auto-opens an editor.
 */
class CodeQuestFragment : Fragment() {

    private var _binding: FragmentCodeQuestBinding? = null
    private val binding get() = _binding!!
    private var isInitialLoadInFlight = false
    private var hasLoadError = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeQuestBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackQuest,
            minBottomDp = 144
        )

        binding.questHubEmptyState.configure(
            badge = "",
            title = "No missions yet",
            subtitle = "Pull down to check for new Code Quest worlds."
        )

        binding.ptrCodeQuest.setOnRefreshListener {
            loadCatalog(forceSkeleton = false, fromPull = true)
        }

        binding.btnRetryQuestHub.setOnClickListener {
            Haptics.nav(it, dragging = false)
            loadCatalog(forceSkeleton = true, fromPull = false)
        }

        val hasCached = Stage2Repository.codeQuestCatalog.value.missions.isNotEmpty()
        if (hasCached) {
            renderCatalog(Stage2Repository.codeQuestCatalog.value)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.codeQuestCatalog.collect { catalog ->
                    if (!isInitialLoadInFlight || catalog.missions.isNotEmpty()) {
                        renderCatalog(catalog)
                    }
                }
            }
        }

        loadCatalog(forceSkeleton = !hasCached, fromPull = false)
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            renderCatalog(Stage2Repository.codeQuestCatalog.value)
        }
    }

    private fun loadCatalog(forceSkeleton: Boolean, fromPull: Boolean) {
        if (!isAdded || _binding == null) return
        val shouldShowSkeleton = forceSkeleton && Stage2Repository.codeQuestCatalog.value.missions.isEmpty()
        if (shouldShowSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            applyUiState(ScreenUiState.Loading)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncCodeQuestCatalog()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            binding.ptrCodeQuest.finishRefreshing()
            res.onSuccess { cat ->
                hasLoadError = false
                renderCatalog(cat)
                if (fromPull) GlassToast.show(requireContext(), "Quests updated")
            }.onFailure {
                val hasItems = Stage2Repository.codeQuestCatalog.value.missions.isNotEmpty()
                hasLoadError = !hasItems
                renderCatalog(Stage2Repository.codeQuestCatalog.value)
                if (fromPull) GlassToast.show(requireContext(), "Could not refresh quests")
            }
        }
    }

    private fun applyUiState(state: ScreenUiState<*>) {
        val b = _binding ?: return
        val showOverlay = state is ScreenUiState.Empty || state is ScreenUiState.Error
        b.questHubStateContainer.visibility = if (showOverlay) View.VISIBLE else View.GONE
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.questHubSkeleton.root,
            emptyView = b.questHubEmptyState,
            errorView = b.questHubErrorCard,
            contentView = b.questHubContent
        )
    }

    private fun renderCatalog(catalog: CodeQuestCatalog) {
        val b = _binding ?: return
        val ctx = context ?: return

        val missions = catalog.missions
        val state = when {
            isInitialLoadInFlight && missions.isEmpty() -> ScreenUiState.Loading
            hasLoadError && missions.isEmpty() -> ScreenUiState.Error("Couldn't load Code Quest missions.")
            missions.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(catalog)
        }
        applyUiState(state)
        if (state !is ScreenUiState.Success) return

        val total = catalog.totalCount.coerceAtLeast(1)
        val done = catalog.completedCount
        val pct = (done * 100) / total
        b.tvQuestProgressLabel.text = "$done / ${catalog.totalCount} Missions Cleared"
        b.tvQuestProgressPct.text = "$pct%"
        b.viewQuestProgressFill.post {
            val parentW = (b.viewQuestProgressFill.parent as? View)?.width ?: return@post
            val lp = b.viewQuestProgressFill.layoutParams
            lp.width = if (done == 0) 0 else (parentW * pct / 100).coerceAtLeast((8 * resources.displayMetrics.density).toInt())
            b.viewQuestProgressFill.layoutParams = lp
        }

        val greenColor = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(greenColor, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        val container = b.questMissionsContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        missions.forEach { mission ->
            val card = ItemCodeQuestLevelBinding.inflate(inflater, container, false)
            card.tvQuestLevelTag.text = "LV ${mission.levelNumber}"
            card.tvQuestXpPill.text = "+${mission.xpReward} XP"
            card.tvQuestWorldTitle.text = mission.worldName
            card.tvQuestMissionSubtitle.text = mission.title

            when {
                mission.completed -> {
                    card.questStatusBadge.background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                        cornerRadius = 999f
                        setColor(greenTint)
                    }
                    card.ivQuestLock.visibility = View.GONE
                    card.tvQuestStatusText.text = "Completed ✓"
                    card.tvQuestStatusText.setTextColor(greenColor)
                    card.root.alpha = 1f
                }
                mission.unlocked -> {
                    val hasDraft = !mission.lastDraft.isNullOrBlank() &&
                        mission.lastDraft!!.trim() != mission.starterCode.trim()
                    card.questStatusBadge.setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
                    card.ivQuestLock.visibility = View.GONE
                    card.tvQuestStatusText.text = if (hasDraft) "Resume  ›" else "Start  ›"
                    card.tvQuestStatusText.setTextColor(accent)
                    card.root.alpha = 1f
                }
                else -> {
                    card.questStatusBadge.setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    card.ivQuestLock.visibility = View.VISIBLE
                    card.tvQuestStatusText.text = "Clear Lv ${mission.levelNumber - 1}"
                    card.tvQuestStatusText.setTextColor(secondary)
                    card.root.alpha = 0.72f
                }
            }

            card.root.setOnClickListener {
                Haptics.nav(it, dragging = false)
                onMissionTapped(mission)
            }
            container.addView(card.root)
        }
        container.post {
            if (_binding != null && isAdded) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    private fun onMissionTapped(mission: CodeQuestMission) {
        if (!mission.unlocked && !mission.completed) {
            GlassToast.show(
                requireContext(),
                "Clear Lv ${mission.levelNumber - 1} first to unlock ${mission.worldName}."
            )
            return
        }
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, CodeQuestBriefingFragment.newInstance(mission.missionId, mission.levelNumber, mission.worldName))
            .addToBackStack("code_quest_briefing_${mission.missionId}")
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
