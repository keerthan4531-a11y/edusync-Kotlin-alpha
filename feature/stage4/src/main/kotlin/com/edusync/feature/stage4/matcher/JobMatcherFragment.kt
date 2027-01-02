package com.edusync.feature.stage4.matcher

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.JobOpeningItem
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.common.Stage4MotionHelper
import com.edusync.feature.stage4.databinding.FragmentJobMatcherBinding
import com.edusync.feature.stage4.databinding.ItemJobMatchBinding
import com.edusync.feature.stage4.jobs.JobDetailBottomSheet
import com.edusync.feature.stage4.jobs.JobPortalFragment
import com.edusync.feature.stage4.resume.ResumeBuilderFragment
import com.edusync.feature.stage4.scorer.ResumeScorerFragment
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Dedicated polished Stage 4 "Smart Job Matcher" screen.
 *
 * - Replaces legacy shared `fragment_stage4_list.xml` (removing duplicate heading, yellow
 *   `STAGE 4 • PLACEMENT HUB`, copy-pasted `Curated opportunities & verified insights`,
 *   yellow `Live Feed` pill, and giant blank void).
 * - Top bar shows `< | Smart Job Matcher | {count} matches` (hidden when 0).
 * - Honest client-side skill-overlap matcher against real `Stage4Repository.jobs` (`/api/jobs`).
 * - Zero fake hardcoded skills, jobs, companies, or match percentages.
 * - Real `Use Saved` action pulling strictly from persisted Resume Builder / Profile skills.
 * - Mutually exclusive `Idle | Empty | Loading | Error | Success` states + `QUICK PREP` tiles.
 * - Untinted transparent `ic_stage4_3d_job_matcher`, `ic_stage4_3d_resume_builder`, `ic_stage4_3d_resume_scorer`.
 */
class JobMatcherFragment : Fragment() {

    private var _binding: FragmentJobMatcherBinding? = null
    private val binding get() = _binding!!

    private val userSkills = mutableListOf<String>()
    private var matchedResults: List<MatchedJob> = emptyList()
    private var uiState: MatchState = MatchState.IDLE
    private var selectedFilter: String = FILTER_ALL
    private var hasSearched: Boolean = false
    private var lastErrorMessage: String = ""
    private var inputWatcher: TextWatcher? = null
    private var savedScrollY: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentJobMatcherBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackMatcher,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollJobMatcher) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val desiredBottom = if (imeBottom > 0) imeBottom + (28 * density).toInt() else minBottomPx + navBottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, desiredBottom)
            insets
        }

        // Restore saved skills from this session only if already entered (never fake defaults)
        if (userSkills.isEmpty()) {
            val realSaved = collectRealSavedSkills()
            if (realSaved.isNotEmpty() && lastEnteredSkills.isEmpty()) {
                // Leave empty until user taps Use Saved (or enters skills) so screen starts clean & honest
            } else if (lastEnteredSkills.isNotEmpty()) {
                userSkills.addAll(lastEnteredSkills)
            }
        }

        setupSkillInput()
        binding.btnFindMatches.setOnClickListener { runMatching(forceRefreshJobs = false) }
        binding.btnRetryMatcher.setOnClickListener { runMatching(forceRefreshJobs = true) }
        binding.btnOpenJobPortalEmpty.setOnClickListener { openRoute(JobPortalFragment()) }
        binding.tileMatcherResumeBuilder.setOnClickListener { openRoute(ResumeBuilderFragment()) }
        binding.tileMatcherResumeScorer.setOnClickListener { openRoute(ResumeScorerFragment()) }
        binding.ptrJobMatcher.setOnRefreshListener {
            if (userSkills.isNotEmpty()) {
                runMatching(forceRefreshJobs = true, finishPtr = true)
            } else {
                refreshJobsSilently(finishPtr = true)
            }
        }

        renderSkillChips()
        updateFindButtonState()
        renderState()
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollJobMatcher?.post { _binding?.scrollJobMatcher?.scrollTo(0, restoreY) }
        }
    }

    private fun collectRealSavedSkills(): List<String> {
        val sources = listOf(
            Stage4Repository.resumeDraft.value.skills,
            if (EduSyncApiClient.hasToken()) SessionRepository.academicProfile.value.skills else ""
        )
        val result = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        sources.forEach { raw ->
            raw.split(',', ';')
                .map { cleanDots(it) }
                .filter { it.isNotEmpty() }
                .forEach { skill ->
                    val key = skill.lowercase()
                    if (seen.add(key)) result += skill
                }
        }
        return result
    }

    private fun setupSkillInput() {
        binding.btnAddSkill.setOnClickListener {
            addSkillsFromInput()
        }
        binding.etSkillInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addSkillsFromInput()
                true
            } else {
                false
            }
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val raw = s?.toString().orEmpty()
                if (raw.contains(',')) {
                    addSkillsFromInput()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        inputWatcher = watcher
        binding.etSkillInput.addTextChangedListener(watcher)

        binding.btnUseSavedSkills.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val saved = collectRealSavedSkills()
            if (saved.isEmpty()) {
                binding.tvMatcherInputNotice.text = "No saved skills found in Resume Builder or Profile"
                binding.tvMatcherInputNotice.visibility = View.VISIBLE
            } else {
                binding.tvMatcherInputNotice.visibility = View.GONE
                val added = addUniqueSkills(saved)
                if (added > 0) {
                    GlassToast.show(requireContext(), "Added $added saved skill${if (added == 1) "" else "s"}")
                } else {
                    GlassToast.show(requireContext(), "Saved skills already added")
                }
            }
        }

        binding.btnClearSkills.setOnClickListener {
            Haptics.nav(it, dragging = false)
            userSkills.clear()
            lastEnteredSkills = emptyList()
            matchedResults = emptyList()
            hasSearched = false
            selectedFilter = FILTER_ALL
            uiState = MatchState.IDLE
            binding.tvMatcherInputNotice.visibility = View.GONE
            renderSkillChips()
            updateFindButtonState()
            renderState()
        }
    }

    private fun addSkillsFromInput() {
        val b = _binding ?: return
        val raw = b.etSkillInput.text?.toString().orEmpty()
        val parts = raw.split(',', ';')
            .map { cleanDots(it) }
            .filter { it.isNotEmpty() }
        b.etSkillInput.setText("")
        b.tvMatcherInputNotice.visibility = View.GONE
        if (parts.isEmpty()) return
        addUniqueSkills(parts)
    }

    private fun addUniqueSkills(candidates: List<String>): Int {
        var added = 0
        val existing = userSkills.map { it.lowercase() }.toMutableSet()
        candidates.forEach { raw ->
            val cleaned = cleanDots(raw)
            if (cleaned.isNotEmpty() && existing.add(cleaned.lowercase())) {
                userSkills += cleaned
                added++
            }
        }
        if (added > 0) {
            lastEnteredSkills = userSkills.toList()
            renderSkillChips()
            updateFindButtonState()
            if (hasSearched) {
                recomputeMatches(Stage4Repository.jobs.value)
            }
        }
        return added
    }

    private fun removeSkill(skill: String) {
        userSkills.removeAll { it.equals(skill, ignoreCase = true) }
        lastEnteredSkills = userSkills.toList()
        renderSkillChips()
        updateFindButtonState()
        if (userSkills.isEmpty()) {
            matchedResults = emptyList()
            hasSearched = false
            uiState = MatchState.IDLE
            renderState()
        } else if (hasSearched) {
            recomputeMatches(Stage4Repository.jobs.value)
        }
    }

    private fun renderSkillChips() {
        val b = _binding ?: return
        val container = b.skillChipsFlowContainer
        container.removeAllViews()

        if (userSkills.isEmpty()) {
            container.visibility = View.GONE
            b.btnClearSkills.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        b.btnClearSkills.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val gapPx = (8 * density).toInt()
        val hPad = (12 * density).toInt()
        val chipHeight = (34 * density).toInt()
        val screenAvailPx = (resources.displayMetrics.widthPixels - (64 * density)).toInt().coerceAtLeast(180)

        var currentRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        var rowWidth = 0
        container.addView(currentRow)

        userSkills.forEach { skill ->
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_s4_chip_selected)
                setPadding(hPad, 0, (10 * density).toInt(), 0)
                isClickable = true
                isFocusable = true
                foreground = ResourcesCompat.getDrawable(resources, DesignR.drawable.glass_press, ctx.theme)
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    removeSkill(skill)
                }
            }
            chip.addView(TextView(ctx).apply {
                text = skill
                textSize = 12.5f
                maxLines = 1
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            chip.addView(TextView(ctx).apply {
                text = "  ×"
                textSize = 14f
                maxLines = 1
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#CBD5E1"))
            })

            chip.measure(
                View.MeasureSpec.makeMeasureSpec(screenAvailPx, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(chipHeight, View.MeasureSpec.EXACTLY)
            )
            val measuredW = chip.measuredWidth

            if (rowWidth > 0 && rowWidth + gapPx + measuredW > screenAvailPx) {
                currentRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = gapPx }
                }
                rowWidth = 0
                container.addView(currentRow)
            }

            chip.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                chipHeight
            ).apply {
                if (rowWidth > 0) marginStart = gapPx
            }
            rowWidth += (if (rowWidth > 0) gapPx else 0) + measuredW
            currentRow.addView(chip)
        }
    }

    private fun updateFindButtonState() {
        val b = _binding ?: return
        val isLoading = uiState == MatchState.LOADING
        val canMatch = userSkills.isNotEmpty() && !isLoading

        if (isLoading) {
            b.btnFindMatches.isEnabled = false
            b.btnFindMatches.isClickable = false
            b.btnFindMatches.setBackgroundResource(R.drawable.bg_s4_cta_white)
            b.tvFindMatchesLabel.visibility = View.GONE
            b.pbFindMatches.visibility = View.VISIBLE
        } else {
            b.pbFindMatches.visibility = View.GONE
            b.tvFindMatchesLabel.visibility = View.VISIBLE
            b.btnFindMatches.isEnabled = canMatch
            b.btnFindMatches.isClickable = canMatch
            if (canMatch) {
                b.btnFindMatches.setBackgroundResource(R.drawable.bg_s4_cta_white)
                b.tvFindMatchesLabel.setTextColor(Color.parseColor("#090D16"))
            } else {
                b.btnFindMatches.setBackgroundResource(R.drawable.bg_s4_btn_disabled)
                b.tvFindMatchesLabel.setTextColor(Color.parseColor("#9994A3B8"))
            }
        }
    }

    private fun refreshJobsSilently(finishPtr: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            if (EduSyncApiClient.hasToken()) {
                val res = StageRemoteApi.fetchJobs()
                if (_binding != null && isAdded) {
                    if (finishPtr) binding.ptrJobMatcher.finishRefreshing()
                    res.onSuccess { runCatching { Stage4Repository.syncFromBackend() } }
                }
            } else if (_binding != null && isAdded && finishPtr) {
                binding.ptrJobMatcher.finishRefreshing()
            }
        }
    }

    private fun runMatching(forceRefreshJobs: Boolean, finishPtr: Boolean = false) {
        val b = _binding ?: return
        if (userSkills.isEmpty() || uiState == MatchState.LOADING) {
            if (finishPtr) b.ptrJobMatcher.finishRefreshing()
            return
        }

        // Flush any un-added text currently typed inside etSkillInput
        val pendingText = b.etSkillInput.text?.toString()?.trim().orEmpty()
        if (pendingText.isNotEmpty()) {
            addSkillsFromInput()
        }

        hasSearched = true
        uiState = MatchState.LOADING
        lastErrorMessage = ""
        updateFindButtonState()
        renderState()
        Haptics.confirm(b.btnFindMatches)

        viewLifecycleOwner.lifecycleScope.launch {
            val needRemoteFetch = EduSyncApiClient.hasToken() && (forceRefreshJobs || Stage4Repository.jobs.value.isEmpty())
            if (needRemoteFetch) {
                val res = StageRemoteApi.fetchJobs()
                if (_binding == null || !isAdded) return@launch
                if (finishPtr) binding.ptrJobMatcher.finishRefreshing()
                res.onSuccess {
                    runCatching { Stage4Repository.syncFromBackend() }
                    if (_binding == null || !isAdded) return@launch
                    recomputeMatches(Stage4Repository.jobs.value)
                }.onFailure { err ->
                    if (Stage4Repository.jobs.value.isEmpty()) {
                        uiState = MatchState.ERROR
                        lastErrorMessage = cleanDots(err.message ?: "Check your connection and retry")
                            .ifEmpty { "Check your connection and retry" }
                        updateFindButtonState()
                        renderState()
                    } else {
                        recomputeMatches(Stage4Repository.jobs.value)
                    }
                }
            } else {
                if (_binding == null || !isAdded) return@launch
                if (finishPtr) binding.ptrJobMatcher.finishRefreshing()
                recomputeMatches(Stage4Repository.jobs.value)
            }
        }
    }

    private fun recomputeMatches(jobs: List<JobOpeningItem>) {
        if (userSkills.isEmpty()) {
            matchedResults = emptyList()
            uiState = MatchState.IDLE
            updateFindButtonState()
            renderState()
            return
        }
        val normUserSkills = userSkills.map { it.lowercase() }
        matchedResults = jobs.map { job ->
            val cleanRequired = job.skillsRequired.map { cleanDots(it) }.filter { it.isNotEmpty() }
            val matched = cleanRequired.filter { req -> skillMatches(req, normUserSkills) }
            val missing = cleanRequired.filterNot { req -> skillMatches(req, normUserSkills) }
            val pct = if (cleanRequired.isEmpty()) 0 else ((matched.size * 100f) / cleanRequired.size).roundToInt()
            MatchedJob(job = job, matchPct = pct, matchedSkills = matched, missingSkills = missing)
        }.filter { it.matchedSkills.isNotEmpty() }
            .sortedWith(
                compareByDescending<MatchedJob> { it.matchPct }
                    .thenByDescending { it.matchedSkills.size }
                    .thenBy { it.job.role.lowercase() }
            )

        uiState = if (matchedResults.isEmpty()) MatchState.EMPTY else MatchState.SUCCESS
        updateFindButtonState()
        renderState()
    }

    private fun skillMatches(required: String, userNorm: List<String>): Boolean {
        val reqLow = required.lowercase()
        return userNorm.any { u ->
            u == reqLow ||
                (u.length >= 3 && reqLow.split(' ', '-', '/').any { token -> token == u }) ||
                (reqLow.length >= 3 && u.split(' ', '-', '/').any { token -> token == reqLow })
        }
    }

    private fun buildFilterChips(allMatches: List<MatchedJob>) {
        val b = _binding ?: return
        val container = b.matcherFilterChipsContainer
        container.removeAllViews()

        val options = mutableListOf<String>()
        if (allMatches.size > 1) {
            options += FILTER_ALL
            if (allMatches.any { it.matchPct >= 70 }) options += FILTER_BEST
            if (allMatches.any { it.matchedSkills.size >= 2 }) options += FILTER_HIGH_OVERLAP
        }
        if (options.size <= 1) {
            selectedFilter = FILTER_ALL
            b.scrollMatcherFilterChips.visibility = View.GONE
            return
        }
        if (selectedFilter !in options) selectedFilter = FILTER_ALL
        b.scrollMatcherFilterChips.visibility = View.VISIBLE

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
                        renderState()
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

    private fun renderState() {
        val b = _binding ?: return

        val showEmpty = uiState == MatchState.IDLE || uiState == MatchState.EMPTY
        val showLoading = uiState == MatchState.LOADING
        val showError = uiState == MatchState.ERROR
        val showSuccess = uiState == MatchState.SUCCESS

        // Top-bar real match count pill (hidden when 0 or loading)
        if (!showSuccess || matchedResults.isEmpty()) {
            b.tvMatcherCountPill.visibility = View.GONE
        } else {
            val n = matchedResults.size
            b.tvMatcherCountPill.text = if (n == 1) "1 match" else "$n matches"
            b.tvMatcherCountPill.visibility = View.VISIBLE
        }

        b.matcherEmptyGroup.visibility = if (showEmpty) View.VISIBLE else View.GONE
        b.matcherSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.matcherErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.matcherResultsGroup.visibility = if (showSuccess) View.VISIBLE else View.GONE

        if (showEmpty) {
            if (!hasSearched || userSkills.isEmpty()) {
                b.tvMatcherEmptyTitle.text = "Ready to match roles"
                b.tvMatcherEmptySubtitle.text = "Add your skills above to compare against open roles"
            } else {
                b.tvMatcherEmptyTitle.text = "No matched roles yet"
                b.tvMatcherEmptySubtitle.text = if (Stage4Repository.jobs.value.isEmpty()) {
                    "New openings in Job Portal will be matched here automatically"
                } else {
                    "Try adding more skills from your stack to match open roles"
                }
            }
            return
        }

        if (showError) {
            b.tvMatcherErrorMsg.text = lastErrorMessage.ifEmpty { "Check your connection and retry" }
            return
        }

        if (!showSuccess) return

        buildFilterChips(matchedResults)
        val filtered = when (selectedFilter) {
            FILTER_BEST -> matchedResults.filter { it.matchPct >= 70 }
            FILTER_HIGH_OVERLAP -> matchedResults.filter { it.matchedSkills.size >= 2 }
            else -> matchedResults
        }

        val container = b.matcherListContainer
        Stage4MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        val displayFont = ResourcesCompat.getFont(requireContext(), DesignR.font.edusync_display)
        val density = resources.displayMetrics.density
        val tagHPad = (10 * density).toInt()
        val tagVPad = (4 * density).toInt()
        val tagGap = (6 * density).toInt()

        filtered.forEach { entry ->
            val job = entry.job
            val card = ItemJobMatchBinding.inflate(inflater, container, false)
            val cleanRole = cleanDots(job.role)
            val cleanCompany = cleanDots(job.company)
            val cleanLoc = cleanDots(job.location)

            card.tvMatchRole.text = cleanRole
            card.tvMatchCompany.text = cleanCompany
            card.tvMatchLocation.text = cleanLoc
            card.tvMatchLocation.visibility = if (cleanLoc.isNotEmpty()) View.VISIBLE else View.INVISIBLE

            // Tier-colored real match pill
            val (bgRes, fgHex) = when {
                entry.matchPct >= 70 -> R.drawable.bg_s4_pill_applied to "#22C55E"
                entry.matchPct >= 40 -> R.drawable.bg_s4_pill_cyan to "#38BDF8"
                else -> R.drawable.bg_s4_pill_amber to "#F59E0B"
            }
            card.tvMatchPercentPill.text = "${entry.matchPct}%"
            card.tvMatchPercentPill.setBackgroundResource(bgRes)
            card.tvMatchPercentPill.setTextColor(Color.parseColor(fgHex))

            // Matched (green) & Gap (amber) skill pills — ZERO dots
            val tagsContainer = card.matchSkillTagsContainer
            tagsContainer.removeAllViews()
            val allTagViews = entry.matchedSkills.map { it to true } + entry.missingSkills.map { it to false }
            if (allTagViews.isNotEmpty()) {
                allTagViews.forEachIndexed { idx, (tag, isMatched) ->
                    val pill = TextView(requireContext()).apply {
                        text = tag
                        textSize = 11.5f
                        maxLines = 1
                        gravity = Gravity.CENTER
                        typeface = displayFont ?: Typeface.DEFAULT_BOLD
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.parseColor(if (isMatched) "#22C55E" else "#F59E0B"))
                        setBackgroundResource(
                            if (isMatched) R.drawable.bg_s4_pill_applied
                            else R.drawable.bg_s4_pill_amber
                        )
                        setPadding(tagHPad, tagVPad, tagHPad, tagVPad)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (idx < allTagViews.lastIndex) marginEnd = tagGap
                        }
                    }
                    tagsContainer.addView(pill)
                }
                card.scrollMatchSkillTags.visibility = View.VISIBLE
            } else {
                card.scrollMatchSkillTags.visibility = View.GONE
            }

            val openDetail = View.OnClickListener {
                Haptics.nav(it, dragging = false)
                JobDetailBottomSheet.newInstance(
                    id = job.id,
                    role = cleanRole,
                    company = cleanCompany,
                    location = cleanLoc,
                    packageLpa = cleanDots(job.packageLpa),
                    skills = job.skillsRequired.joinToString(", ") { s -> cleanDots(s) },
                    matchScore = entry.matchPct,
                    applied = job.applied
                ).show(parentFragmentManager, "matcher_job_detail")
            }
            card.root.setOnClickListener(openDetail)
            card.tvMatchViewAction.setOnClickListener(openDetail)
            container.addView(card.root)
        }
    }

    private fun openRoute(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollJobMatcher?.scrollY ?: savedScrollY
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
            .replace("…", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollJobMatcher?.scrollY ?: savedScrollY
        inputWatcher?.let { _binding?.etSkillInput?.removeTextChangedListener(it) }
        inputWatcher = null
        Stage4MotionHelper.cancelContainerAnimations(_binding?.matcherListContainer)
        super.onDestroyView()
        _binding = null
    }

    private data class MatchedJob(
        val job: JobOpeningItem,
        val matchPct: Int,
        val matchedSkills: List<String>,
        val missingSkills: List<String>
    )

    private enum class MatchState { IDLE, EMPTY, LOADING, ERROR, SUCCESS }

    companion object {
        private const val FILTER_ALL = "All"
        private const val FILTER_BEST = "Best Match"
        private const val FILTER_HIGH_OVERLAP = "High Overlap"
        private var lastEnteredSkills: List<String> = emptyList()
    }
}
