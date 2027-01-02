package com.edusync.feature.stage4.portfolio

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.ProfilePortfolioRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassFormBottomSheet
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.StudentProjectItem
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.common.Stage4MotionHelper
import com.edusync.feature.stage4.databinding.FragmentLivePortfolioBinding
import com.edusync.feature.stage4.databinding.ItemPortfolioBuildBinding
import com.edusync.feature.stage4.linkedin.LinkedInChecklistFragment
import com.edusync.feature.stage4.portfolio.PortfolioDetailBottomSheet.BuildKind
import com.edusync.feature.stage4.resume.ResumeBuilderFragment
import kotlinx.coroutines.launch

/**
 * Dedicated Stage 4 "Live Portfolio" screen backed by `/api/portfolio/projects`.
 *
 * - Replaces legacy shared `fragment_stage4_list.xml` (removing duplicate heading, yellow
 *   `STAGE 4 • PLACEMENT HUB`, copy-pasted `Curated opportunities & verified insights`,
 *   yellow `Live Feed` pill, giant blank void, and fake `edusync.dev` URL).
 * - Top bar shows `< | Live Portfolio | {count} live` (count pill hidden when loading or 0 live).
 * - Search bar, `+ Add` pill, and dynamic filter chips appear ONLY when total builds > 0.
 * - Mutually exclusive `Loading | Error | Empty All (+ BUILD & SHARE tiles) | Empty Filtered | List`.
 * - Untinted transparent `ic_stage4_3d_live_portfolio`, `ic_stage4_3d_resume_builder`, `ic_stage4_3d_linkedin`.
 * - Real `Add Project`, `Open Link`, `Copy`, `Share`, and `Remove` actions with zero fake data.
 */
class PortfolioFragment : Fragment() {

    private var _binding: FragmentLivePortfolioBinding? = null
    private val binding get() = _binding!!

    private var portfolioItems: List<StudentProjectItem> = emptyList()
    private var selectedFilter: String = FILTER_ALL
    private var searchQuery: String = ""
    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var coldErrorMessage: String = ""
    private var savedScrollY: Int = 0
    private var searchWatcher: TextWatcher? = null
    private var hasAnimatedOnce: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLivePortfolioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackPortfolio,
            minTopDp = 104,
            minBottomDp = 148
        )

        setupSearch()
        binding.btnAddPortfolioEmpty.setOnClickListener { openAddProjectSheet() }
        binding.btnAddPortfolioTop.setOnClickListener { openAddProjectSheet() }
        binding.btnRetryPortfolio.setOnClickListener { loadProjects(showSkeleton = true) }
        binding.btnClearPortfolioFilters.setOnClickListener { resetFilters() }
        binding.tileBuildResume.setOnClickListener { openRoute(ResumeBuilderFragment()) }
        binding.tileBuildLinkedIn.setOnClickListener { openRoute(LinkedInChecklistFragment()) }
        binding.ptrLivePortfolio.setOnRefreshListener {
            loadProjects(showSkeleton = portfolioItems.isEmpty(), finishPtr = true)
        }

        val currentUserId = SessionRepository.session.value?.id
        if (currentUserId != cachedUserId) {
            cachedUserId = currentUserId
            cachedItems = null
        }

        val cached = cachedItems
        if (cached != null) {
            portfolioItems = cached
            renderState(animateCards = !hasAnimatedOnce)
            hasAnimatedOnce = true
            loadProjects(showSkeleton = false)
        } else if (EduSyncApiClient.hasToken()) {
            loadProjects(showSkeleton = true)
        } else {
            portfolioItems = emptyList()
            isColdLoading = false
            hasColdError = false
            renderState(animateCards = false)
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollLivePortfolio?.post { _binding?.scrollLivePortfolio?.scrollTo(0, restoreY) }
        }
    }

    private fun setupSearch() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                if (q != searchQuery) {
                    searchQuery = q
                    _binding?.btnClearPortfolioSearch?.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    renderState(animateCards = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        searchWatcher = watcher
        binding.etSearchPortfolio.setText(searchQuery)
        binding.btnClearPortfolioSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        binding.etSearchPortfolio.addTextChangedListener(watcher)
        binding.btnClearPortfolioSearch.setOnClickListener {
            binding.etSearchPortfolio.setText("")
        }
    }

    private fun resetFilters() {
        selectedFilter = FILTER_ALL
        searchQuery = ""
        binding.etSearchPortfolio.setText("")
        binding.btnClearPortfolioSearch.visibility = View.GONE
        renderState(animateCards = false)
    }

    private fun loadProjects(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (!EduSyncApiClient.hasToken()) {
            isColdLoading = false
            hasColdError = false
            if (finishPtr) binding.ptrLivePortfolio.finishRefreshing()
            renderState(animateCards = false)
            return
        }
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            coldErrorMessage = ""
            renderState(animateCards = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = ProfilePortfolioRemoteApi.fetchProjects()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrLivePortfolio.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                coldErrorMessage = ""
                portfolioItems = list
                cachedUserId = SessionRepository.session.value?.id
                cachedItems = list
                renderState(animateCards = !hasAnimatedOnce)
                hasAnimatedOnce = true
            }.onFailure { err ->
                if (portfolioItems.isEmpty()) {
                    hasColdError = true
                    coldErrorMessage = PortfolioDetailBottomSheet.cleanDots(
                        err.message ?: "Check your connection and retry"
                    ).ifEmpty { "Check your connection and retry" }
                }
                renderState(animateCards = false)
            }
        }
    }

    private fun openAddProjectSheet() {
        val ctx = context ?: return
        if (!EduSyncApiClient.hasToken()) {
            GlassToast.show(ctx, "Sign in to add portfolio builds")
            return
        }
        GlassFormBottomSheet.newInstance(
            title = "Add Project",
            subtitle = "Add a live build or GitHub repository to your portfolio",
            fields = listOf(
                GlassFormBottomSheet.FieldSpec("title", "Project title"),
                GlassFormBottomSheet.FieldSpec("tech", "Tech stack (comma separated)"),
                GlassFormBottomSheet.FieldSpec("summary", "Short summary (optional)"),
                GlassFormBottomSheet.FieldSpec("url", "Demo or repo URL (https://)")
            ),
            primaryLabel = "Save Build"
        ).apply {
            onSubmit = { values ->
                val title = values["title"].orEmpty().trim()
                val tech = values["tech"].orEmpty().trim()
                val summary = values["summary"].orEmpty().trim()
                val url = values["url"].orEmpty().trim()
                when {
                    title.isEmpty() -> {
                        GlassToast.show(ctx, "Project title is required")
                        false
                    }
                    url.isNotEmpty() && !PortfolioDetailBottomSheet.isValidHttpUrl(url) -> {
                        GlassToast.show(ctx, "Enter a valid https:// URL")
                        false
                    }
                    else -> {
                        viewLifecycleOwner.lifecycleScope.launch {
                            ProfilePortfolioRemoteApi.createProject(title, tech, summary, url)
                                .onSuccess {
                                    if (!isAdded) return@onSuccess
                                    GlassToast.show(ctx, "Build added")
                                    loadProjects(showSkeleton = false)
                                }
                                .onFailure { err ->
                                    if (!isAdded) return@onFailure
                                    val msg = PortfolioDetailBottomSheet.cleanDots(
                                        err.message ?: "Unable to save build"
                                    ).ifEmpty { "Unable to save build" }
                                    GlassToast.show(ctx, msg)
                                }
                        }
                        true
                    }
                }
            }
        }.show(parentFragmentManager, "add_live_portfolio_build")
    }

    private fun deleteBuild(id: String) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            ProfilePortfolioRemoteApi.deleteProject(id)
                .onSuccess {
                    if (_binding == null || !isAdded) return@onSuccess
                    portfolioItems = portfolioItems.filterNot { it.id == id }
                    cachedItems = portfolioItems
                    GlassToast.show(ctx, "Build removed")
                    renderState(animateCards = false)
                }
                .onFailure { err ->
                    if (!isAdded) return@onFailure
                    val msg = PortfolioDetailBottomSheet.cleanDots(
                        err.message ?: "Unable to remove build"
                    ).ifEmpty { "Unable to remove build" }
                    GlassToast.show(ctx, msg)
                }
        }
    }

    private fun deriveFilterOptions(items: List<StudentProjectItem>): List<String> {
        if (items.isEmpty()) return emptyList()
        val options = mutableListOf(FILTER_ALL)
        val kinds = items.map { PortfolioDetailBottomSheet.classifyUrl(it.projectUrl) }
        if (kinds.any { it == BuildKind.LIVE }) options += FILTER_LIVE
        if (kinds.any { it == BuildKind.GITHUB }) options += FILTER_GITHUB
        if (kinds.any { it == BuildKind.DRAFT }) options += FILTER_DRAFT

        val tagCounts = LinkedHashMap<String, Pair<String, Int>>()
        items.forEach { item ->
            PortfolioDetailBottomSheet.parseStackTags(item.techStack).forEach { tag ->
                val key = tag.lowercase()
                val current = tagCounts[key]
                tagCounts[key] = if (current == null) tag to 1 else current.first to (current.second + 1)
            }
        }
        tagCounts.values
            .sortedByDescending { it.second }
            .take(MAX_STACK_FILTER_CHIPS)
            .forEach { (display, count) ->
                if (count > 0 && options.none { it.equals(display, ignoreCase = true) }) {
                    options += display
                }
            }
        return options
    }

    private fun buildFilterChips(options: List<String>) {
        val b = _binding ?: return
        val container = b.portfolioFilterChipsContainer
        container.removeAllViews()

        if (options.size <= 1) {
            b.scrollPortfolioFilterChips.visibility = View.GONE
            return
        }
        b.scrollPortfolioFilterChips.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val gapPx = (8 * density).toInt()
        val hPad = (14 * density).toInt()
        val vHeight = (36 * density).toInt()
        val touchHeight = (48 * density).toInt()

        options.forEachIndexed { idx, label ->
            val isSelected = label.equals(selectedFilter, ignoreCase = true)
            val touchWrap = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    touchHeight
                ).apply {
                    if (idx < options.lastIndex) marginEnd = gapPx
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!selectedFilter.equals(label, ignoreCase = true)) {
                        Haptics.nav(this, dragging = false)
                        selectedFilter = label
                        renderState(animateCards = false)
                    }
                }
            }
            val pill = TextView(ctx).apply {
                text = label
                textSize = 12.5f
                maxLines = 1
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#CBD5E1"))
                setBackgroundResource(
                    if (isSelected) R.drawable.bg_s4_chip_selected
                    else R.drawable.bg_s4_chip_unselected
                )
                setPadding(hPad, 0, hPad, 0)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    vHeight,
                    Gravity.CENTER
                )
            }
            touchWrap.addView(pill)
            container.addView(touchWrap)
        }
    }

    private fun renderState(animateCards: Boolean) {
        val b = _binding ?: return
        val allItems = portfolioItems
        val showLoading = isColdLoading && allItems.isEmpty()
        val showError = !showLoading && hasColdError && allItems.isEmpty()
        val showEmptyAll = !showLoading && !showError && allItems.isEmpty()

        val filterOptions = deriveFilterOptions(allItems)
        if (filterOptions.isNotEmpty() && filterOptions.none { it.equals(selectedFilter, ignoreCase = true) }) {
            selectedFilter = FILTER_ALL
        }

        val q = searchQuery.lowercase()
        val filtered = if (allItems.isEmpty()) {
            emptyList()
        } else {
            allItems.filter { item ->
                val kind = PortfolioDetailBottomSheet.classifyUrl(item.projectUrl)
                val tags = PortfolioDetailBottomSheet.parseStackTags(item.techStack)
                val matchesChip = when {
                    selectedFilter.equals(FILTER_ALL, ignoreCase = true) -> true
                    selectedFilter.equals(FILTER_LIVE, ignoreCase = true) -> kind == BuildKind.LIVE
                    selectedFilter.equals(FILTER_GITHUB, ignoreCase = true) -> kind == BuildKind.GITHUB
                    selectedFilter.equals(FILTER_DRAFT, ignoreCase = true) -> kind == BuildKind.DRAFT
                    else -> tags.any { it.equals(selectedFilter, ignoreCase = true) }
                }
                val matchesQuery = q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.summary.lowercase().contains(q) ||
                    item.techStack.lowercase().contains(q)
                matchesChip && matchesQuery
            }
        }

        val showEmptyFiltered = !showLoading && !showError && !showEmptyAll && filtered.isEmpty()
        val showList = !showLoading && !showError && !showEmptyAll && filtered.isNotEmpty()

        // Dynamic top-bar count pill (ONLY real published/live builds > 0)
        val liveCount = allItems.count { PortfolioDetailBottomSheet.classifyUrl(it.projectUrl) == BuildKind.LIVE }
        if (showLoading || liveCount <= 0) {
            b.tvPortfolioCountPill.visibility = View.GONE
        } else {
            b.tvPortfolioCountPill.text = "$liveCount live"
            b.tvPortfolioCountPill.visibility = View.VISIBLE
        }

        b.portfolioControlsGroup.visibility = if (!showLoading && !showError && allItems.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (b.portfolioControlsGroup.visibility == View.VISIBLE) {
            buildFilterChips(filterOptions)
        }

        if (showError && coldErrorMessage.isNotEmpty()) {
            b.tvPortfolioErrorMsg.text = coldErrorMessage
        }

        b.portfolioSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.portfolioErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.portfolioEmptyAllGroup.visibility = if (showEmptyAll) View.VISIBLE else View.GONE
        b.portfolioEmptyFilteredCard.visibility = if (showEmptyFiltered) View.VISIBLE else View.GONE
        b.portfolioListContainer.visibility = if (showList) View.VISIBLE else View.GONE

        if (!showList) return

        val container = b.portfolioListContainer
        Stage4MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        val displayFont = ResourcesCompat.getFont(requireContext(), DesignR.font.edusync_display)
        val density = resources.displayMetrics.density
        val tagHPad = (10 * density).toInt()
        val tagVPad = (4 * density).toInt()
        val tagGap = (6 * density).toInt()

        filtered.forEach { item ->
            val card = ItemPortfolioBuildBinding.inflate(inflater, container, false)
            val cleanTitle = PortfolioDetailBottomSheet.cleanDots(item.title)
            val cleanSummary = PortfolioDetailBottomSheet.cleanDots(item.summary)
            val cleanUrl = item.projectUrl.trim()
            val kind = PortfolioDetailBottomSheet.classifyUrl(cleanUrl)
            val tags = PortfolioDetailBottomSheet.parseStackTags(item.techStack)

            card.tvBuildTitle.text = cleanTitle

            when (kind) {
                BuildKind.LIVE -> {
                    card.tvBuildStatusPill.text = "Live"
                    card.tvBuildStatusPill.setTextColor(Color.parseColor("#22C55E"))
                    card.tvBuildStatusPill.setBackgroundResource(R.drawable.bg_s4_pill_applied)
                    card.tvBuildStatusPill.visibility = View.VISIBLE
                }
                BuildKind.GITHUB -> {
                    card.tvBuildStatusPill.text = "GitHub"
                    card.tvBuildStatusPill.setTextColor(Color.parseColor("#38BDF8"))
                    card.tvBuildStatusPill.setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                    card.tvBuildStatusPill.visibility = View.VISIBLE
                }
                BuildKind.DRAFT -> {
                    card.tvBuildStatusPill.text = "Draft"
                    card.tvBuildStatusPill.setTextColor(Color.parseColor("#94A3B8"))
                    card.tvBuildStatusPill.setBackgroundResource(R.drawable.bg_s4_pill_muted)
                    card.tvBuildStatusPill.visibility = View.VISIBLE
                }
            }

            if (tags.isNotEmpty()) {
                card.buildTagsContainer.removeAllViews()
                tags.forEachIndexed { idx, tag ->
                    val pill = TextView(requireContext()).apply {
                        text = tag
                        textSize = 11.5f
                        maxLines = 1
                        gravity = Gravity.CENTER
                        typeface = displayFont ?: Typeface.DEFAULT_BOLD
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.parseColor("#38BDF8"))
                        setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                        setPadding(tagHPad, tagVPad, tagHPad, tagVPad)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (idx < tags.lastIndex) marginEnd = tagGap
                        }
                    }
                    card.buildTagsContainer.addView(pill)
                }
                card.scrollBuildTags.visibility = View.VISIBLE
            } else {
                card.scrollBuildTags.visibility = View.GONE
            }

            if (cleanSummary.isNotEmpty()) {
                card.tvBuildSummary.text = cleanSummary
                card.tvBuildSummary.visibility = View.VISIBLE
            } else {
                card.tvBuildSummary.visibility = View.GONE
            }

            val openDetail = View.OnClickListener {
                Haptics.nav(it, dragging = false)
                PortfolioDetailBottomSheet.newInstance(
                    id = item.id,
                    title = cleanTitle,
                    techStack = item.techStack,
                    summary = cleanSummary,
                    projectUrl = cleanUrl
                ).apply {
                    onDeleteConfirmed = { targetId -> deleteBuild(targetId) }
                }.show(parentFragmentManager, "portfolio_detail")
            }

            when (kind) {
                BuildKind.LIVE -> {
                    card.tvBuildSecondaryAction.text = "Share"
                    card.tvBuildSecondaryAction.visibility = View.VISIBLE
                    card.tvBuildSecondaryAction.setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        PortfolioDetailBottomSheet.shareUrl(requireContext(), cleanTitle, cleanUrl)
                    }
                    card.tvBuildPrimaryAction.text = "Live Demo  ›"
                    card.tvBuildPrimaryAction.setOnClickListener {
                        Haptics.confirm(it)
                        PortfolioDetailBottomSheet.openExternalUrl(requireContext(), cleanUrl)
                    }
                }
                BuildKind.GITHUB -> {
                    card.tvBuildSecondaryAction.text = "GitHub"
                    card.tvBuildSecondaryAction.visibility = View.VISIBLE
                    card.tvBuildSecondaryAction.setOnClickListener {
                        Haptics.confirm(it)
                        PortfolioDetailBottomSheet.openExternalUrl(requireContext(), cleanUrl)
                    }
                    card.tvBuildPrimaryAction.text = "Open  ›"
                    card.tvBuildPrimaryAction.setOnClickListener(openDetail)
                }
                BuildKind.DRAFT -> {
                    card.tvBuildSecondaryAction.visibility = View.GONE
                    card.tvBuildPrimaryAction.text = "Details  ›"
                    card.tvBuildPrimaryAction.setOnClickListener(openDetail)
                }
            }

            card.root.setOnClickListener(openDetail)
            container.addView(card.root)
        }

        if (animateCards) {
            Stage4MotionHelper.animateCardsStaggered(container)
        }
    }

    private fun openRoute(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollLivePortfolio?.scrollY ?: savedScrollY
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollLivePortfolio?.scrollY ?: savedScrollY
        searchWatcher?.let { _binding?.etSearchPortfolio?.removeTextChangedListener(it) }
        searchWatcher = null
        Stage4MotionHelper.cancelContainerAnimations(_binding?.portfolioListContainer)
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "All"
        private const val FILTER_LIVE = "Live"
        private const val FILTER_GITHUB = "GitHub"
        private const val FILTER_DRAFT = "Draft"
        private const val MAX_STACK_FILTER_CHIPS = 6

        private var cachedUserId: String? = null
        private var cachedItems: List<StudentProjectItem>? = null
    }
}
