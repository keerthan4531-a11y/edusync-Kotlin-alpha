package com.edusync.feature.stage3.problems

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
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ProblemStatementItem
import com.edusync.feature.stage3.R
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentProblemStatementsBinding
import com.edusync.feature.stage3.databinding.ItemProblemStatementBinding
import com.edusync.feature.stage3.projects.NewProjectBottomSheet
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "Problems" screen.
 *
 * - Single top bar (`< Problems` + dynamic count pill `tvProblemsCountPill`).
 * - Removed redundant `INDUSTRY CHALLENGES`, duplicate heading, 2-line subtitle, and static promo banner.
 * - Live client-side search + dynamically derived Source/Domain filter chips (zero hardcoded dead filters).
 * - Separate Source (`#38BDF8`) and Domain (`#CBD5E1`) pill tags with zero dots or trailing periods.
 * - Calmer Title-Case card footer (`Link Project` left + compact `New Project` pill right).
 * - Tap card body to open full untruncated [BriefDetailBottomSheet].
 *
 * Audit notes:
 * - "AI Mentored" was purely static promo XML text (no backend/model flag) and has been removed.
 * - "Link Existing" links a brief to an existing EduSync project via `Stage3Repository.linkProblemToProject`
 *   and is clarified as "Link Project".
 * - Available `ProblemStatementItem` fields: `id`, `title`, `description`, `domain` (parsed into source + domain).
 */
class ProblemStatementsFragment : Fragment() {

    private data class ParsedBrief(
        val item: ProblemStatementItem,
        val source: String,
        val domain: String,
        val displayTitle: String,
        val displayDesc: String
    )

    private var _binding: FragmentProblemStatementsBinding? = null
    private val binding get() = _binding!!

    private var allBriefs: List<ParsedBrief> = emptyList()
    private var selectedFilter: String = FILTER_ALL
    private var searchQuery: String = ""
    private var isLoading: Boolean = false
    private var hasError: Boolean = false
    private var savedScrollY: Int = 0
    private var searchWatcher: TextWatcher? = null
    private var hasAnimatedOnce: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProblemStatementsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackProblems,
            minTopDp = 104,
            minBottomDp = 148
        )

        val baseline = cachedBriefs.ifEmpty { Stage3Repository.problemStatements }
        allBriefs = baseline.map(::parseBrief)
        if (cachedBriefs.isEmpty() && baseline.isNotEmpty()) {
            cachedBriefs = baseline
        }

        setupSearch()
        binding.btnClearFilters.setOnClickListener { resetFilters() }
        binding.btnRetryBriefs.setOnClickListener { refreshFromBackend(showSkeleton = allBriefs.isEmpty()) }
        binding.ptrProblemStatements.setOnRefreshListener {
            refreshFromBackend(showSkeleton = allBriefs.isEmpty(), finishPtr = true)
        }

        buildFilterChips()
        renderCurrentState(animateCards = !hasAnimatedOnce)
        hasAnimatedOnce = true

        if (EduSyncApiClient.hasToken()) {
            refreshFromBackend(showSkeleton = allBriefs.isEmpty())
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollProblemStatements?.post {
                _binding?.scrollProblemStatements?.scrollTo(0, restoreY)
            }
        }
    }

    private fun setupSearch() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                if (q != searchQuery) {
                    searchQuery = q
                    _binding?.btnClearSearch?.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    renderCurrentState(animateCards = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        searchWatcher = watcher
        binding.etSearchBriefs.setText(searchQuery)
        binding.btnClearSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        binding.etSearchBriefs.addTextChangedListener(watcher)
        binding.btnClearSearch.setOnClickListener {
            binding.etSearchBriefs.setText("")
        }
    }

    private fun resetFilters() {
        selectedFilter = FILTER_ALL
        searchQuery = ""
        binding.etSearchBriefs.setText("")
        binding.btnClearSearch.visibility = View.GONE
        buildFilterChips()
        renderCurrentState(animateCards = false)
    }

    private fun refreshFromBackend(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isLoading = true
            hasError = false
            renderCurrentState(animateCards = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = StageRemoteApi.fetchProblemStatements()
            if (_binding == null || !isAdded) return@launch
            isLoading = false
            if (finishPtr) binding.ptrProblemStatements.finishRefreshing()
            res.onSuccess { remote ->
                if (remote.isNotEmpty()) {
                    cachedBriefs = remote
                    allBriefs = remote.map(::parseBrief)
                    val availableFilters = deriveFilterOptions(allBriefs)
                    if (selectedFilter != FILTER_ALL && selectedFilter !in availableFilters) {
                        selectedFilter = FILTER_ALL
                    }
                    hasError = false
                    buildFilterChips()
                }
                renderCurrentState(animateCards = false)
            }.onFailure {
                hasError = allBriefs.isEmpty()
                renderCurrentState(animateCards = false)
            }
        }
    }

    private fun deriveFilterOptions(briefs: List<ParsedBrief>): List<String> {
        val sources = LinkedHashSet<String>()
        val domains = LinkedHashSet<String>()
        briefs.forEach { b ->
            if (b.source.isNotEmpty()) sources.add(b.source)
            if (b.domain.isNotEmpty()) domains.add(b.domain)
        }
        return buildList {
            add(FILTER_ALL)
            addAll(sources)
            addAll(domains)
        }
    }

    private fun buildFilterChips() {
        val b = _binding ?: return
        val container = b.filterChipsContainer
        container.removeAllViews()

        val options = deriveFilterOptions(allBriefs)
        if (options.size <= 1) {
            b.scrollFilterChips.visibility = View.GONE
            return
        }
        b.scrollFilterChips.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val gapPx = (8 * density).toInt()
        val hPad = (14 * density).toInt()
        val vHeight = (36 * density).toInt()
        val touchHeight = (48 * density).toInt()

        options.forEachIndexed { idx, label ->
            val isSelected = label == selectedFilter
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
                    if (selectedFilter != label) {
                        Haptics.nav(this, dragging = false)
                        selectedFilter = label
                        buildFilterChips()
                        renderCurrentState(animateCards = false)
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
                    if (isSelected) R.drawable.bg_brief_chip_selected
                    else R.drawable.bg_brief_chip_unselected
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

    private fun filteredBriefs(): List<ParsedBrief> {
        val q = searchQuery.lowercase()
        return allBriefs.filter { b ->
            val matchesFilter = selectedFilter == FILTER_ALL ||
                b.source.equals(selectedFilter, ignoreCase = true) ||
                b.domain.equals(selectedFilter, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                b.displayTitle.lowercase().contains(q) ||
                b.source.lowercase().contains(q) ||
                b.domain.lowercase().contains(q) ||
                b.item.description.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    private fun renderCurrentState(animateCards: Boolean) {
        val b = _binding ?: return
        val filtered = filteredBriefs()

        // Dynamic top-bar count pill (omitted while loading or when 0)
        if (isLoading || filtered.isEmpty()) {
            b.tvProblemsCountPill.visibility = View.GONE
        } else {
            val count = filtered.size
            b.tvProblemsCountPill.text = if (count == 1) "1 brief" else "$count briefs"
            b.tvProblemsCountPill.visibility = View.VISIBLE
        }

        val showLoading = isLoading && allBriefs.isEmpty()
        val showError = !showLoading && hasError && allBriefs.isEmpty()
        val showEmpty = !showLoading && !showError && filtered.isEmpty()
        val showList = !showLoading && !showError && filtered.isNotEmpty()

        b.problemsSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.errorProblemsWrapper.visibility = if (showError) View.VISIBLE else View.GONE
        b.emptyProblemsWrapper.visibility = if (showEmpty) View.VISIBLE else View.GONE
        b.problemsContainer.visibility = if (showList) View.VISIBLE else View.GONE

        if (!showList) return

        val container = b.problemsContainer
        Stage3MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        filtered.forEach { brief ->
            val itemBinding = ItemProblemStatementBinding.inflate(inflater, container, false)

            if (brief.source.isNotEmpty()) {
                itemBinding.tvSourcePill.text = brief.source
                itemBinding.tvSourcePill.visibility = View.VISIBLE
            } else {
                itemBinding.tvSourcePill.visibility = View.GONE
            }

            if (brief.domain.isNotEmpty()) {
                itemBinding.tvDomainPill.text = brief.domain
                itemBinding.tvDomainPill.visibility = View.VISIBLE
            } else {
                itemBinding.tvDomainPill.visibility = View.GONE
            }

            itemBinding.tvBriefTitle.text = brief.displayTitle
            itemBinding.tvBriefDesc.text = brief.displayDesc

            itemBinding.root.setOnClickListener {
                Haptics.nav(it, dragging = false)
                BriefDetailBottomSheet.newInstance(
                    id = brief.item.id,
                    title = brief.displayTitle,
                    description = brief.item.description.trim(),
                    source = brief.source,
                    domain = brief.domain
                ).show(parentFragmentManager, "brief_detail")
            }

            itemBinding.btnNewProjectTouch.setOnClickListener {
                Haptics.nav(it, dragging = false)
                NewProjectBottomSheet.newInstance(brief.item.id, brief.item.title)
                    .show(parentFragmentManager, "ps_project")
            }

            itemBinding.tvLinkProject.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val ctx = requireContext()
                val projects = Stage3Repository.projects.value
                if (projects.isEmpty()) {
                    GlassToast.show(ctx, "Create a project first")
                    return@setOnClickListener
                }
                GlassOptionPickerBottomSheet.newInstance(
                    title = "Link to Project",
                    subtitle = brief.displayTitle,
                    options = projects.map { it.name }
                ).apply {
                    onOptionSelected = { idx, _ ->
                        val target = projects.getOrNull(idx)
                        if (target != null) {
                            Stage3Repository.linkProblemToProject(target.id, brief.item.id)
                            GlassToast.show(ctx, "Linked to ${target.name}")
                        }
                    }
                }.show(parentFragmentManager, "link_project_picker")
            }

            container.addView(itemBinding.root)
        }

        if (animateCards) {
            Stage3MotionHelper.animateCardsStaggered(container)
        }
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollProblemStatements?.scrollY ?: savedScrollY
        searchWatcher?.let { _binding?.etSearchBriefs?.removeTextChangedListener(it) }
        searchWatcher = null
        Stage3MotionHelper.cancelContainerAnimations(_binding?.problemsContainer)
        super.onDestroyView()
        _binding = null
    }

    private fun parseBrief(item: ProblemStatementItem): ParsedBrief {
        val parts = item.domain
            .split('•', '·', '●', '|', '/')
            .map { cleanDots(it) }
            .filter { it.isNotEmpty() }
        val source = parts.getOrNull(0).orEmpty()
        val domain = if (parts.size > 1) parts.drop(1).joinToString(" ") else ""
        val cleanTitle = cleanDots(item.title).trimEnd('.')
        val cleanDesc = cleanDots(item.description).trimEnd('.')
        return ParsedBrief(
            item = item,
            source = source,
            domain = domain,
            displayTitle = cleanTitle,
            displayDesc = cleanDesc
        )
    }

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    companion object {
        private const val FILTER_ALL = "All"
        private var cachedBriefs: List<ProblemStatementItem> = emptyList()
    }
}
