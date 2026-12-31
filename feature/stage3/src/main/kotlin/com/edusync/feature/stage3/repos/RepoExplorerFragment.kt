package com.edusync.feature.stage3.repos

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ProjectFileItem
import com.edusync.core.model.ProjectItem
import com.edusync.feature.stage3.R
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentRepoExplorerBinding
import com.edusync.feature.stage3.databinding.ItemRepoCardBinding
import com.edusync.feature.stage3.projects.NewProjectBottomSheet
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "Repo Explorer" screen reusing Projects / Problems tokens.
 *
 * - Single top bar (`< Repo Explorer` + dynamic `tvReposCountPill`, hidden when loading/0).
 * - Removed redundant `OPEN SOURCE HUB`, duplicate `Repositories Explorer` heading, 2-line subtitle,
 *   static blank `GIT STARTER TEMPLATES` card, and orphan static `main ▾` pill.
 * - Live search + dynamic filter chips (real statuses & languages only), hidden when total repos == 0.
 * - Strictly mutually exclusive `Loading | Error | Empty All | Empty Filtered | List | Inspector`.
 * - Preserves real project file Inspector (Edit, Save, Run, History) with zero fake repos/stars/branches.
 */
class RepoExplorerFragment : Fragment() {

    private var _binding: FragmentRepoExplorerBinding? = null
    private val binding get() = _binding!!

    private var selectedFilter: String = FILTER_ALL
    private var searchQuery: String = ""
    private var inspectProjectId: String? = null
    private var selectedFileId: String? = null
    private var showHistory: Boolean = false
    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var savedScrollY: Int = 0
    private var searchWatcher: TextWatcher? = null
    private var hasAnimatedOnce: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRepoExplorerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackRepos,
            minTopDp = 104,
            minBottomDp = 148
        )

        setupSearch()
        binding.btnEmptyCreateRepo.setOnClickListener {
            Haptics.nav(it, dragging = false)
            NewProjectBottomSheet.newInstance().show(parentFragmentManager, "new_project_from_repos")
        }
        binding.btnClearRepoFilters.setOnClickListener { resetFilters() }
        binding.btnRetryRepos.setOnClickListener { syncRepos(showSkeleton = true) }
        binding.ptrRepos.setOnRefreshListener {
            syncRepos(showSkeleton = Stage3Repository.projects.value.isEmpty(), finishPtr = true)
        }

        val cached = Stage3Repository.projects.value
        if (cached.isNotEmpty()) {
            renderState(cached, Stage3Repository.files.value, animateCards = !hasAnimatedOnce)
            hasAnimatedOnce = true
            syncRepos(showSkeleton = false)
        } else {
            syncRepos(showSkeleton = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage3Repository.projects,
                    Stage3Repository.files
                ) { projects, files -> projects to files }.collect { (projects, files) ->
                    if (_binding == null) return@collect
                    if (!isColdLoading || projects.isNotEmpty()) {
                        renderState(projects, files, animateCards = false)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollRepoExplorer?.post {
                _binding?.scrollRepoExplorer?.scrollTo(0, restoreY)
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
                    _binding?.btnClearRepoSearch?.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        searchWatcher = watcher
        binding.etSearchRepos.setText(searchQuery)
        binding.btnClearRepoSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        binding.etSearchRepos.addTextChangedListener(watcher)
        binding.btnClearRepoSearch.setOnClickListener {
            binding.etSearchRepos.setText("")
        }
    }

    private fun resetFilters() {
        selectedFilter = FILTER_ALL
        searchQuery = ""
        binding.etSearchRepos.setText("")
        binding.btnClearRepoSearch.visibility = View.GONE
        renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
    }

    private fun syncRepos(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage3Repository.syncFromBackendResult()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrRepos.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                renderState(list, Stage3Repository.files.value, animateCards = false)
            }.onFailure {
                hasColdError = Stage3Repository.projects.value.isEmpty()
                renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
            }
        }
    }

    private fun deriveFilterOptions(
        projects: List<ProjectItem>,
        filesByProj: Map<String, List<ProjectFileItem>>
    ): List<String> {
        val statuses = LinkedHashSet<String>()
        val langs = LinkedHashSet<String>()
        projects.forEach { proj ->
            statuses.add(formatStatus(proj.status))
            filesByProj[proj.id].orEmpty().forEach { f ->
                val lang = formatLang(f.language)
                if (lang.isNotEmpty()) langs.add(lang)
            }
        }
        return buildList {
            add(FILTER_ALL)
            addAll(statuses)
            addAll(langs)
        }
    }

    private fun buildFilterChips(options: List<String>) {
        val b = _binding ?: return
        val container = b.repoFilterChipsContainer
        container.removeAllViews()

        if (options.size <= 1) {
            b.scrollRepoFilterChips.visibility = View.GONE
            return
        }
        b.scrollRepoFilterChips.visibility = View.VISIBLE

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
                        renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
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

    private fun renderState(
        projects: List<ProjectItem>,
        allFiles: List<ProjectFileItem>,
        animateCards: Boolean
    ) {
        val b = _binding ?: return
        val filesByProj = allFiles.groupBy { it.projectId }

        val activeInspect = inspectProjectId?.let { id -> projects.find { it.id == id } }
        if (inspectProjectId != null && activeInspect == null) {
            inspectProjectId = null
        }

        val showLoading = isColdLoading && projects.isEmpty()
        val showError = !showLoading && hasColdError && projects.isEmpty()
        val showInspector = !showLoading && !showError && activeInspect != null
        val showEmptyAll = !showLoading && !showError && !showInspector && projects.isEmpty()

        val filterOptions = if (projects.isNotEmpty()) deriveFilterOptions(projects, filesByProj) else emptyList()
        if (selectedFilter != FILTER_ALL && selectedFilter !in filterOptions) {
            selectedFilter = FILTER_ALL
        }

        val q = searchQuery.lowercase()
        val filtered = if (projects.isEmpty() || showInspector) {
            emptyList()
        } else {
            projects.filter { proj ->
                val projFiles = filesByProj[proj.id].orEmpty()
                val statusLabel = formatStatus(proj.status)
                val langLabels = projFiles.map { formatLang(it.language) }.filter { it.isNotEmpty() }
                val matchesChip = selectedFilter == FILTER_ALL ||
                    statusLabel.equals(selectedFilter, ignoreCase = true) ||
                    langLabels.any { it.equals(selectedFilter, ignoreCase = true) }
                val matchesQuery = q.isEmpty() ||
                    proj.name.lowercase().contains(q) ||
                    proj.description.lowercase().contains(q) ||
                    statusLabel.lowercase().contains(q) ||
                    langLabels.any { it.lowercase().contains(q) }
                matchesChip && matchesQuery
            }
        }

        val showEmptyFiltered = !showLoading && !showError && !showInspector && !showEmptyAll && filtered.isEmpty()
        val showList = !showLoading && !showError && !showInspector && !showEmptyAll && filtered.isNotEmpty()

        // Dynamic top-bar count pill (omitted while loading, inspecting, or when 0)
        if (showLoading || showInspector || filtered.isEmpty()) {
            b.tvReposCountPill.visibility = View.GONE
        } else {
            val count = filtered.size
            b.tvReposCountPill.text = if (count == 1) "1 repo" else "$count repos"
            b.tvReposCountPill.visibility = View.VISIBLE
        }

        // Hide search & chips when total repos == 0 or while inspecting a repo
        b.reposControlsGroup.visibility = if (!showLoading && !showError && !showInspector && projects.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (b.reposControlsGroup.visibility == View.VISIBLE) {
            buildFilterChips(filterOptions)
        }

        b.reposSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.reposErrorWrapper.visibility = if (showError) View.VISIBLE else View.GONE
        b.reposEmptyAllWrapper.visibility = if (showEmptyAll) View.VISIBLE else View.GONE
        b.reposEmptyFilteredWrapper.visibility = if (showEmptyFiltered) View.VISIBLE else View.GONE
        b.reposContainer.visibility = if (showList) View.VISIBLE else View.GONE
        b.repoInspectorContainer.visibility = if (showInspector) View.VISIBLE else View.GONE

        if (showList) {
            renderRepoCards(filtered, filesByProj, animateCards)
        } else if (showInspector && activeInspect != null) {
            renderInspector(activeInspect, filesByProj[activeInspect.id].orEmpty())
        }
    }

    private fun renderRepoCards(
        repos: List<ProjectItem>,
        filesByProj: Map<String, List<ProjectFileItem>>,
        animateCards: Boolean
    ) {
        val b = _binding ?: return
        val container = b.reposContainer
        Stage3MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        repos.forEach { proj ->
            val card = ItemRepoCardBinding.inflate(inflater, container, false)
            val projFiles = filesByProj[proj.id].orEmpty()
            val fileCount = projFiles.size
            val statusLabel = formatStatus(proj.status)
            val isSubmitted = proj.status.uppercase().startsWith("SUBMITTED") || proj.status.uppercase().startsWith("VERIFIED")
            val primaryLang = projFiles.firstOrNull { it.language.isNotBlank() }?.let { formatLang(it.language) }.orEmpty()

            card.tvRepoName.text = cleanDots(proj.name)
            card.tvRepoFileCount.text = when (fileCount) {
                0 -> "No files"
                1 -> "1 file"
                else -> "$fileCount files"
            }

            card.tvRepoStatusPill.text = statusLabel
            if (isSubmitted) {
                card.tvRepoStatusPill.setBackgroundResource(R.drawable.bg_brief_pill_verified)
                card.tvRepoStatusPill.setTextColor(Color.parseColor("#22C55E"))
            } else {
                card.tvRepoStatusPill.setBackgroundResource(R.drawable.bg_brief_pill_source)
                card.tvRepoStatusPill.setTextColor(Color.parseColor("#38BDF8"))
            }

            if (primaryLang.isNotEmpty()) {
                card.tvRepoLangPill.text = primaryLang
                card.tvRepoLangPill.visibility = View.VISIBLE
            } else {
                card.tvRepoLangPill.visibility = View.GONE
            }

            val cleanDesc = cleanDots(proj.description).trimEnd('.')
            if (cleanDesc.isNotEmpty()) {
                card.tvRepoDesc.text = cleanDesc
                card.tvRepoDesc.visibility = View.VISIBLE
            } else {
                card.tvRepoDesc.visibility = View.GONE
            }

            val metaParts = mutableListOf<String>()
            val memberCount = proj.members.size
            if (memberCount > 0) {
                metaParts += if (memberCount == 1) "1 member" else "$memberCount members"
            }
            val updated = cleanDots(proj.updatedAt).trimEnd('.')
            if (updated.isNotEmpty()) {
                metaParts += "Updated $updated"
            }
            card.tvRepoMeta.text = metaParts.joinToString("  |  ")

            val openInspector = View.OnClickListener {
                Haptics.nav(it, dragging = false)
                inspectProjectId = proj.id
                selectedFileId = projFiles.firstOrNull()?.id
                showHistory = false
                savedScrollY = _binding?.scrollRepoExplorer?.scrollY ?: 0
                renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
                _binding?.scrollRepoExplorer?.scrollTo(0, 0)
            }
            card.root.setOnClickListener(openInspector)
            card.tvInspectRepo.setOnClickListener(openInspector)
            container.addView(card.root)
        }

        if (animateCards) {
            Stage3MotionHelper.animateCardsStaggered(container)
        }
    }

    private fun renderInspector(proj: ProjectItem, projFiles: List<ProjectFileItem>) {
        val b = _binding ?: return
        val container = b.repoInspectorContainer
        container.removeAllViews()

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)

        // Back to list pill + Repo Title
        container.addView(TextView(ctx).apply {
            text = "‹  All repositories"
            textSize = 13f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            setBackgroundResource(R.drawable.bg_brief_chip_unselected)
            gravity = Gravity.CENTER
            setPadding((14 * density).toInt(), 0, (14 * density).toInt(), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (38 * density).toInt()
            ).apply { bottomMargin = (14 * density).toInt() }
            setOnClickListener {
                Haptics.nav(this, dragging = false)
                inspectProjectId = null
                selectedFileId = null
                showHistory = false
                renderState(Stage3Repository.projects.value, Stage3Repository.files.value, animateCards = false)
            }
        })

        container.addView(TextView(ctx).apply {
            text = cleanDots(proj.name)
            textSize = 20f
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        })

        if (projFiles.isEmpty()) {
            container.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setBackgroundResource(R.drawable.bg_brief_card)
                setPadding((20 * density).toInt(), (24 * density).toInt(), (20 * density).toInt(), (24 * density).toInt())
                addView(TextView(ctx).apply {
                    text = "No files in this repository yet"
                    textSize = 15f
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                })
                addView(TextView(ctx).apply {
                    text = "Open this project in Workspace to add source files"
                    textSize = 13f
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    gravity = Gravity.CENTER
                    setPadding(0, (6 * density).toInt(), 0, 0)
                })
            })
            return
        }

        if (selectedFileId == null || projFiles.none { it.id == selectedFileId }) {
            selectedFileId = projFiles.first().id
        }

        // File selector chips
        val fileScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        val fileRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        projFiles.forEachIndexed { idx, file ->
            val selected = file.id == selectedFileId
            fileRow.addView(TextView(ctx).apply {
                text = file.path
                textSize = 12.5f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (selected) Color.WHITE else Color.parseColor("#CBD5E1"))
                setBackgroundResource(
                    if (selected) R.drawable.bg_brief_chip_selected
                    else R.drawable.bg_brief_chip_unselected
                )
                gravity = Gravity.CENTER
                setPadding((14 * density).toInt(), 0, (14 * density).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (36 * density).toInt()
                ).apply {
                    if (idx < projFiles.lastIndex) marginEnd = (8 * density).toInt()
                }
                setOnClickListener {
                    selectedFileId = file.id
                    renderInspector(proj, projFiles)
                }
            })
        }
        fileScroll.addView(fileRow)
        container.addView(fileScroll)

        val activeFile = projFiles.find { it.id == selectedFileId } ?: return
        val etCode = EditText(ctx).apply {
            setText(activeFile.content)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            gravity = Gravity.TOP or Gravity.START
            setBackgroundResource(R.drawable.bg_brief_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            minHeight = (180 * density).toInt()
        }
        container.addView(etCode)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (12 * density).toInt(), 0, (12 * density).toInt())
        }
        fun actionPill(label: String, primary: Boolean, marginEndDp: Int, onClick: () -> Unit) = TextView(ctx).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = displayFont ?: Typeface.DEFAULT_BOLD
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (primary) Color.parseColor("#090D16") else Color.WHITE)
            setBackgroundResource(
                if (primary) R.drawable.bg_brief_cta_white
                else R.drawable.bg_brief_chip_unselected
            )
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f).apply {
                marginEnd = (marginEndDp * density).toInt()
            }
            setOnClickListener { onClick() }
        }
        btnRow.addView(actionPill("Save", primary = false, marginEndDp = 8) {
            Stage3Repository.saveFileContent(activeFile.id, etCode.text?.toString().orEmpty())
            GlassToast.show(ctx, "Saved ${activeFile.path}")
            renderInspector(proj, Stage3Repository.files.value.filter { it.projectId == proj.id })
        })
        btnRow.addView(actionPill("Run", primary = true, marginEndDp = 8) {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub(activeFile.language, etCode.text?.toString().orEmpty())
                GlassToast.show(ctx, res.statusText)
            }
        })
        btnRow.addView(actionPill(if (showHistory) "Hide Log" else "History", primary = false, marginEndDp = 0) {
            showHistory = !showHistory
            renderInspector(proj, projFiles)
        })
        container.addView(btnRow)

        if (showHistory) {
            val versions = Stage3Repository.versions.value
            if (versions.isEmpty()) {
                container.addView(TextView(ctx).apply {
                    text = "No saved versions yet"
                    textSize = 13f
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    setPadding((4 * density).toInt(), (4 * density).toInt(), 0, 0)
                })
            } else {
                versions.forEach { ver ->
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(R.drawable.bg_brief_card)
                        setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (8 * density).toInt() }
                    }
                    card.addView(TextView(ctx).apply {
                        text = ver.filePath
                        textSize = 13.5f
                        typeface = displayFont ?: Typeface.DEFAULT_BOLD
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                    })
                    card.addView(TextView(ctx).apply {
                        text = "${ver.updatedBy}  |  ${ver.timestamp}"
                        textSize = 12f
                        typeface = bodyFont ?: Typeface.DEFAULT
                        setTextColor(Color.parseColor("#94A3B8"))
                        setPadding(0, (2 * density).toInt(), 0, 0)
                    })
                    container.addView(card)
                }
            }
        }
    }

    private fun formatStatus(raw: String): String {
        val s = raw.uppercase()
        return when {
            s.startsWith("VERIFIED") -> "Verified"
            s.startsWith("SUBMITTED") -> "Submitted"
            else -> "Active"
        }
    }

    private fun formatLang(raw: String): String = when (raw.lowercase().trim()) {
        "py", "python" -> "Python"
        "kt", "kotlin" -> "Kotlin"
        "js", "javascript" -> "JavaScript"
        "ts", "typescript" -> "TypeScript"
        "md", "markdown" -> "Markdown"
        "plaintext", "text", "" -> ""
        else -> raw.trim().replaceFirstChar { it.uppercase() }
    }

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollRepoExplorer?.scrollY ?: savedScrollY
        searchWatcher?.let { _binding?.etSearchRepos?.removeTextChangedListener(it) }
        searchWatcher = null
        Stage3MotionHelper.cancelContainerAnimations(_binding?.reposContainer)
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "All"
    }
}
