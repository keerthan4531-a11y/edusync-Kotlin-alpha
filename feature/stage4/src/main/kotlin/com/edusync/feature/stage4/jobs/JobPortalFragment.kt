package com.edusync.feature.stage4.jobs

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.JobOpeningItem
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.common.Stage4MotionHelper
import com.edusync.feature.stage4.databinding.FragmentJobPortalBinding
import com.edusync.feature.stage4.databinding.ItemJobOpeningBinding
import com.edusync.feature.stage4.matcher.JobMatcherFragment
import com.edusync.feature.stage4.resume.ResumeBuilderFragment
import kotlinx.coroutines.launch

/**
 * Dedicated polished Stage 4 "Job Portal" screen (no longer uses shared `fragment_stage4_list.xml`).
 *
 * - Top bar shows `< | Job Portal | {count} open` (dynamic pill hidden when loading or `0`).
 * - Removed duplicate body heading, yellow `STAGE 4 • PLACEMENT HUB`, subtitle, and static `Live Feed` pill.
 * - Live search + dynamic filter chips derived strictly from real data (hidden when total jobs == 0).
 * - Mutually exclusive `Loading | Error | Empty All (+ QUICK PREP tiles) | Empty Filtered | List`.
 * - Untinted transparent `ic_stage4_3d_job_portal`, `ic_stage4_3d_resume_builder`, `ic_stage4_3d_job_matcher`.
 * - Card tap opens full [JobDetailBottomSheet] with real `Apply` handler.
 */
class JobPortalFragment : Fragment() {

    private var _binding: FragmentJobPortalBinding? = null
    private val binding get() = _binding!!

    private var selectedFilter: String = FILTER_ALL
    private var searchQuery: String = ""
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
        _binding = FragmentJobPortalBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackJobPortal,
            minTopDp = 104,
            minBottomDp = 148
        )

        setupSearch()
        binding.btnRefreshJobsEmpty.setOnClickListener { syncJobs(showSkeleton = true) }
        binding.btnRetryJobs.setOnClickListener { syncJobs(showSkeleton = true) }
        binding.btnClearJobFilters.setOnClickListener { resetFilters() }
        binding.tileQuickResumeBuilder.setOnClickListener { openRoute(ResumeBuilderFragment()) }
        binding.tileQuickJobMatcher.setOnClickListener { openRoute(JobMatcherFragment()) }
        binding.ptrJobPortal.setOnRefreshListener {
            syncJobs(showSkeleton = Stage4Repository.jobs.value.isEmpty(), finishPtr = true)
        }

        val cached = Stage4Repository.jobs.value
        if (cached.isNotEmpty()) {
            renderState(cached, animateCards = !hasAnimatedOnce)
            hasAnimatedOnce = true
            syncJobs(showSkeleton = false)
        } else {
            syncJobs(showSkeleton = EduSyncApiClient.hasToken())
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage4Repository.jobs.collect { list ->
                    if (_binding == null) return@collect
                    if (!isColdLoading || list.isNotEmpty()) {
                        renderState(list, animateCards = false)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollJobPortal?.post { _binding?.scrollJobPortal?.scrollTo(0, restoreY) }
        }
    }

    private fun setupSearch() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                if (q != searchQuery) {
                    searchQuery = q
                    _binding?.btnClearJobSearch?.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    renderState(Stage4Repository.jobs.value, animateCards = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        searchWatcher = watcher
        binding.etSearchJobs.setText(searchQuery)
        binding.btnClearJobSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        binding.etSearchJobs.addTextChangedListener(watcher)
        binding.btnClearJobSearch.setOnClickListener {
            binding.etSearchJobs.setText("")
        }
    }

    private fun resetFilters() {
        selectedFilter = FILTER_ALL
        searchQuery = ""
        binding.etSearchJobs.setText("")
        binding.btnClearJobSearch.visibility = View.GONE
        renderState(Stage4Repository.jobs.value, animateCards = false)
    }

    private fun syncJobs(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            renderState(Stage4Repository.jobs.value, animateCards = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            if (EduSyncApiClient.hasToken()) {
                val res = StageRemoteApi.fetchJobs()
                if (_binding == null || !isAdded) return@launch
                isColdLoading = false
                if (finishPtr) binding.ptrJobPortal.finishRefreshing()
                res.onSuccess {
                    hasColdError = false
                    runCatching { Stage4Repository.syncFromBackend() }
                    if (_binding != null && isAdded) {
                        renderState(Stage4Repository.jobs.value, animateCards = false)
                    }
                }.onFailure {
                    hasColdError = Stage4Repository.jobs.value.isEmpty()
                    renderState(Stage4Repository.jobs.value, animateCards = false)
                }
            } else {
                if (_binding == null || !isAdded) return@launch
                isColdLoading = false
                hasColdError = false
                if (finishPtr) binding.ptrJobPortal.finishRefreshing()
                renderState(Stage4Repository.jobs.value, animateCards = false)
            }
        }
    }

    private fun deriveFilterOptions(): List<String> = listOf(
        FILTER_ALL,
        FILTER_INTERNSHIP,
        FILTER_JOBS,
        FILTER_SAVED
    )

    private fun getSavedIds(): MutableSet<String> {
        val prefs = requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_SAVED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun setJobSaved(jobId: String, saved: Boolean) {
        val prefs = requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY_SAVED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (saved) set.add(jobId) else set.remove(jobId)
        prefs.edit().putStringSet(KEY_SAVED_IDS, set).apply()
    }

    private fun buildFilterChips(options: List<String>) {
        val b = _binding ?: return
        val container = b.jobFilterChipsContainer
        container.removeAllViews()

        if (options.size <= 1) {
            b.scrollJobFilterChips.visibility = View.GONE
            return
        }
        b.scrollJobFilterChips.visibility = View.VISIBLE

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
                        renderState(Stage4Repository.jobs.value, animateCards = false)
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

    private fun renderState(allJobs: List<JobOpeningItem>, animateCards: Boolean) {
        val b = _binding ?: return
        val showLoading = isColdLoading && allJobs.isEmpty()
        val showError = !showLoading && hasColdError && allJobs.isEmpty()
        val showEmptyAll = !showLoading && !showError && allJobs.isEmpty()

        val savedIds = getSavedIds()
        val filterOptions = deriveFilterOptions()
        if (selectedFilter !in filterOptions) {
            selectedFilter = FILTER_ALL
        }

        val q = searchQuery.lowercase()
        val filtered = if (allJobs.isEmpty()) {
            emptyList()
        } else {
            allJobs.filter { j ->
                val isIntern = j.role.contains("intern", ignoreCase = true) ||
                    j.role.contains("trainee", ignoreCase = true)
                val matchesChip = when (selectedFilter) {
                    FILTER_INTERNSHIP -> isIntern
                    FILTER_JOBS -> !isIntern
                    FILTER_SAVED -> j.id in savedIds
                    else -> true
                }
                val matchesQuery = q.isEmpty() ||
                    j.role.lowercase().contains(q) ||
                    j.company.lowercase().contains(q) ||
                    j.location.lowercase().contains(q) ||
                    j.skillsRequired.any { it.lowercase().contains(q) }
                matchesChip && matchesQuery
            }
        }

        val showEmptyFiltered = !showLoading && !showError && !showEmptyAll && filtered.isEmpty()
        val showList = !showLoading && !showError && !showEmptyAll && filtered.isNotEmpty()

        // Dynamic top-bar count pill (omitted while loading or when 0)
        val openCount = filtered.count { !it.applied }
        if (showLoading || openCount <= 0) {
            b.tvJobsCountPill.visibility = View.GONE
        } else {
            b.tvJobsCountPill.text = "$openCount open"
            b.tvJobsCountPill.visibility = View.VISIBLE
        }

        b.jobsControlsGroup.visibility = if (!showLoading && !showError && allJobs.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (b.jobsControlsGroup.visibility == View.VISIBLE) {
            buildFilterChips(filterOptions)
        }

        b.jobsSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.jobsErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.jobsEmptyAllGroup.visibility = if (showEmptyAll) View.VISIBLE else View.GONE
        b.jobsEmptyFilteredCard.visibility = if (showEmptyFiltered) View.VISIBLE else View.GONE
        b.jobsListContainer.visibility = if (showList) View.VISIBLE else View.GONE

        if (!showList) return

        val container = b.jobsListContainer
        Stage4MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        filtered.forEach { job ->
            val card = ItemJobOpeningBinding.inflate(inflater, container, false)
            card.tvJobRole.text = cleanDots(job.role)
            card.tvJobCompany.text = cleanDots(job.company)
            card.tvJobAppliedBadge.visibility = if (job.applied) View.VISIBLE else View.GONE

            if (job.matchScore > 0) {
                card.tvJobMatchPill.text = "${job.matchScore}% match"
                card.tvJobMatchPill.visibility = View.VISIBLE
            } else {
                card.tvJobMatchPill.visibility = View.GONE
            }

            val loc = cleanDots(job.location)
            if (loc.isNotEmpty()) {
                card.tvJobLocationPill.text = loc
                card.tvJobLocationPill.visibility = View.VISIBLE
            } else {
                card.tvJobLocationPill.visibility = View.GONE
            }

            card.tvJobPackage.text = cleanDots(job.packageLpa)

            val openDetail = View.OnClickListener {
                Haptics.nav(it, dragging = false)
                JobDetailBottomSheet.newInstance(
                    id = job.id,
                    role = cleanDots(job.role),
                    company = cleanDots(job.company),
                    location = loc,
                    packageLpa = cleanDots(job.packageLpa),
                    skills = job.skillsRequired.joinToString(", ") { s -> cleanDots(s) },
                    matchScore = job.matchScore,
                    applied = job.applied,
                    saved = job.id in getSavedIds()
                ).apply {
                    onSaveToggled = { jid, isSaved ->
                        setJobSaved(jid, isSaved)
                        if (_binding != null && isAdded) {
                            renderState(Stage4Repository.jobs.value, animateCards = false)
                        }
                    }
                }.show(parentFragmentManager, "job_detail")
            }
            card.root.setOnClickListener(openDetail)
            card.tvJobViewAction.setOnClickListener(openDetail)
            container.addView(card.root)
        }

        if (animateCards) {
            Stage4MotionHelper.animateCardsStaggered(container)
        }
    }

    private fun openRoute(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollJobPortal?.scrollY ?: savedScrollY
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollJobPortal?.scrollY ?: savedScrollY
        searchWatcher?.let { _binding?.etSearchJobs?.removeTextChangedListener(it) }
        searchWatcher = null
        Stage4MotionHelper.cancelContainerAnimations(_binding?.jobsListContainer)
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "All"
        private const val FILTER_INTERNSHIP = "Internship"
        private const val FILTER_JOBS = "Jobs"
        private const val FILTER_SAVED = "Saved"
        private const val PREFS_NAME = "edusync_job_portal"
        private const val KEY_SAVED_IDS = "saved_job_ids"
    }
}
