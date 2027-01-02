package com.edusync.feature.stage4.alumni

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AlumniMember
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.common.Stage4MotionHelper
import com.edusync.feature.stage4.databinding.FragmentAlumniNetworkBinding
import com.edusync.feature.stage4.databinding.ItemAlumniMentorBinding
import com.edusync.feature.stage4.interview.MockInterviewFragment
import com.edusync.feature.stage4.linkedin.LinkedInChecklistFragment
import kotlinx.coroutines.launch

/**
 * Dedicated polished Stage 4 "Alumni Network" screen backed by `GET /api/alumni`.
 *
 * - Replaces legacy shared `fragment_stage4_list.xml` (removing duplicate heading, yellow
 *   `STAGE 4 • PLACEMENT HUB`, copy-pasted `Curated opportunities & verified insights`,
 *   yellow `Live Feed` pill, and giant blank void).
 * - Top bar shows `< | Alumni Network | {count} mentors` (hidden when empty/loading).
 * - Live search + dynamic filter chips derived strictly from real alumni data (hidden when 0 items).
 * - Mutually exclusive `Loading | Error | Empty All (+ PREP & CONNECT) | Empty Filtered | List`.
 * - Untinted transparent `ic_stage4_3d_alumni_network`, `ic_stage4_3d_linkedin`, `ic_stage4_3d_mock_interview`.
 * - Card tap opens [AlumniDetailBottomSheet]; `Connect` / `Connected` persists via `Stage4Repository`.
 */
class AlumniNetworkFragment : Fragment() {

    private var _binding: FragmentAlumniNetworkBinding? = null
    private val binding get() = _binding!!

    private var alumniList: List<AlumniMember> = emptyList()
    private var selectedFilter: String = FILTER_ALL
    private var searchQuery: String = ""
    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var errorMessage: String = ""
    private var searchWatcher: TextWatcher? = null
    private var savedScrollY: Int = 0
    private var hasAnimatedOnce: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAlumniNetworkBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackAlumni,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollAlumniNetwork) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val desiredBottom = if (imeBottom > 0) imeBottom + (28 * density).toInt() else minBottomPx + navBottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, desiredBottom)
            insets
        }

        setupSearch()
        binding.btnRefreshAlumniEmpty.setOnClickListener { fetchAlumni(showSkeleton = true) }
        binding.btnRetryAlumni.setOnClickListener { fetchAlumni(showSkeleton = true) }
        binding.btnClearAlumniFilters.setOnClickListener { resetFilters() }
        binding.tileAlumniLinkedIn.setOnClickListener { openRoute(LinkedInChecklistFragment()) }
        binding.tileAlumniMockInterview.setOnClickListener { openRoute(MockInterviewFragment()) }
        binding.ptrAlumniNetwork.setOnRefreshListener {
            fetchAlumni(showSkeleton = alumniList.isEmpty(), finishPtr = true)
        }

        if (EduSyncApiClient.hasToken()) {
            val cached = Stage4Repository.alumni.value
            if (cached.isNotEmpty()) {
                alumniList = cached
                renderState(animateCards = !hasAnimatedOnce)
                hasAnimatedOnce = true
                fetchAlumni(showSkeleton = false)
            } else {
                fetchAlumni(showSkeleton = true)
            }

            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    Stage4Repository.alumni.collect { list ->
                        if (_binding == null) return@collect
                        if (!isColdLoading || list.isNotEmpty()) {
                            alumniList = list
                            renderState(animateCards = false)
                        }
                    }
                }
            }
        } else {
            // Honest empty state when unauthenticated (never display fake hardcoded alumni)
            alumniList = emptyList()
            isColdLoading = false
            hasColdError = false
            renderState(animateCards = false)
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollAlumniNetwork?.post { _binding?.scrollAlumniNetwork?.scrollTo(0, restoreY) }
        }
    }

    private fun setupSearch() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                if (q != searchQuery) {
                    searchQuery = q
                    _binding?.btnClearAlumniSearch?.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    renderState(animateCards = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        searchWatcher = watcher
        binding.etSearchAlumni.setText(searchQuery)
        binding.btnClearAlumniSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        binding.etSearchAlumni.addTextChangedListener(watcher)
        binding.btnClearAlumniSearch.setOnClickListener {
            binding.etSearchAlumni.setText("")
        }
    }

    private fun resetFilters() {
        selectedFilter = FILTER_ALL
        searchQuery = ""
        binding.etSearchAlumni.setText("")
        binding.btnClearAlumniSearch.visibility = View.GONE
        renderState(animateCards = false)
    }

    private fun fetchAlumni(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (!EduSyncApiClient.hasToken()) {
            isColdLoading = false
            hasColdError = false
            if (finishPtr) binding.ptrAlumniNetwork.finishRefreshing()
            renderState(animateCards = false)
            return
        }
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            errorMessage = ""
            renderState(animateCards = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = StageRemoteApi.fetchAlumni()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrAlumniNetwork.finishRefreshing()
            res.onSuccess { remote ->
                hasColdError = false
                errorMessage = ""
                // Preserve local connected flags across remote refresh
                val connectedIds = Stage4Repository.alumni.value
                    .filter { it.connected }
                    .map { it.id }
                    .toSet()
                alumniList = remote.map { it.copy(connected = it.id in connectedIds) }
                renderState(animateCards = !hasAnimatedOnce)
                hasAnimatedOnce = true
            }.onFailure { err ->
                if (alumniList.isEmpty()) {
                    hasColdError = true
                    errorMessage = cleanDots(err.message ?: "Check your connection and retry")
                        .ifEmpty { "Check your connection and retry" }
                }
                renderState(animateCards = false)
            }
        }
    }

    private fun deriveFilterOptions(all: List<AlumniMember>): List<String> {
        if (all.isEmpty()) return emptyList()
        val options = mutableListOf(FILTER_ALL)
        if (all.any { it.connected }) {
            options += FILTER_CONNECTED
        }
        val batches = all.map { cleanDots(it.batch) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedDescending()
        if (batches.size > 1) {
            options.addAll(batches.map { "Batch $it" })
        }
        val companies = all.map { cleanDots(it.company) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (companies.size in 2..6 && batches.size <= 1) {
            options.addAll(companies)
        }
        return options
    }

    private fun buildFilterChips(options: List<String>) {
        val b = _binding ?: return
        val container = b.alumniFilterChipsContainer
        container.removeAllViews()

        if (options.size <= 1) {
            b.scrollAlumniFilterChips.visibility = View.GONE
            return
        }
        b.scrollAlumniFilterChips.visibility = View.VISIBLE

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
            touchWrap.addView(TextView(ctx).apply {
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
            })
            container.addView(touchWrap)
        }
    }

    private fun renderState(animateCards: Boolean) {
        val b = _binding ?: return
        val all = alumniList
        val showLoading = isColdLoading && all.isEmpty()
        val showError = !showLoading && hasColdError && all.isEmpty()
        val showEmptyAll = !showLoading && !showError && all.isEmpty()

        val filterOptions = deriveFilterOptions(all)
        if (filterOptions.isNotEmpty() && filterOptions.none { it.equals(selectedFilter, ignoreCase = true) }) {
            selectedFilter = FILTER_ALL
        }

        val q = searchQuery.lowercase()
        val filtered = if (all.isEmpty()) {
            emptyList()
        } else {
            all.filter { al ->
                val matchesChip = when {
                    selectedFilter.equals(FILTER_ALL, ignoreCase = true) -> true
                    selectedFilter.equals(FILTER_CONNECTED, ignoreCase = true) -> al.connected
                    selectedFilter.startsWith("Batch ") -> cleanDots(al.batch) == selectedFilter.removePrefix("Batch ")
                    else -> cleanDots(al.company).equals(selectedFilter, ignoreCase = true)
                }
                val matchesQuery = q.isEmpty() ||
                    al.name.lowercase().contains(q) ||
                    al.role.lowercase().contains(q) ||
                    al.company.lowercase().contains(q) ||
                    al.batch.lowercase().contains(q)
                matchesChip && matchesQuery
            }
        }

        val showEmptyFiltered = !showLoading && !showError && !showEmptyAll && filtered.isEmpty()
        val showList = !showLoading && !showError && !showEmptyAll && filtered.isNotEmpty()

        // Top-bar real mentor count pill (hidden while loading or empty)
        if (showLoading || all.isEmpty()) {
            b.tvAlumniCountPill.visibility = View.GONE
        } else {
            val n = all.size
            b.tvAlumniCountPill.text = if (n == 1) "1 mentor" else "$n mentors"
            b.tvAlumniCountPill.visibility = View.VISIBLE
        }

        b.alumniControlsGroup.visibility = if (!showLoading && !showError && all.isNotEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (b.alumniControlsGroup.visibility == View.VISIBLE) {
            buildFilterChips(filterOptions)
        }

        if (showError && errorMessage.isNotEmpty()) {
            b.tvAlumniErrorMsg.text = errorMessage
        }

        b.alumniSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.alumniErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.alumniEmptyAllGroup.visibility = if (showEmptyAll) View.VISIBLE else View.GONE
        b.alumniEmptyFilteredCard.visibility = if (showEmptyFiltered) View.VISIBLE else View.GONE
        b.alumniListContainer.visibility = if (showList) View.VISIBLE else View.GONE

        if (!showList) return

        val container = b.alumniListContainer
        Stage4MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        val density = resources.displayMetrics.density

        filtered.forEach { al ->
            val card = ItemAlumniMentorBinding.inflate(inflater, container, false)
            val cleanName = cleanDots(al.name).ifEmpty { "Alumni Mentor" }
            val cleanRole = cleanDots(al.role)
            val cleanCompany = cleanDots(al.company)
            val cleanBatch = cleanDots(al.batch)

            card.tvAlumniAvatar.text = AlumniDetailBottomSheet.initials(cleanName)
            card.tvAlumniAvatar.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2938BDF8"))
                setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.parseColor("#5938BDF8"))
            }

            card.tvAlumniName.text = cleanName
            val roleCompany = listOfNotNull(
                cleanRole.takeIf { it.isNotEmpty() },
                cleanCompany.takeIf { it.isNotEmpty() }
            ).joinToString(" at ")
            if (roleCompany.isNotEmpty()) {
                card.tvAlumniRoleCompany.text = roleCompany
                card.tvAlumniRoleCompany.visibility = View.VISIBLE
            } else {
                card.tvAlumniRoleCompany.visibility = View.GONE
            }

            card.tvAlumniStatusPill.visibility = if (al.connected) View.VISIBLE else View.GONE

            val showBatch = cleanBatch.isNotEmpty()
            val showCompanyPill = cleanCompany.isNotEmpty()
            card.tvAlumniBatchPill.visibility = if (showBatch) View.VISIBLE else View.GONE
            if (showBatch) card.tvAlumniBatchPill.text = "Batch $cleanBatch"
            card.tvAlumniCompanyPill.visibility = if (showCompanyPill) View.VISIBLE else View.GONE
            if (showCompanyPill) card.tvAlumniCompanyPill.text = cleanCompany
            card.alumniPillsRow.visibility = if (showBatch || showCompanyPill) View.VISIBLE else View.GONE

            if (al.connected) {
                card.tvAlumniConnectAction.text = "Connected"
                card.tvAlumniConnectAction.setTextColor(Color.parseColor("#22C55E"))
            } else {
                card.tvAlumniConnectAction.text = "Connect  ›"
                card.tvAlumniConnectAction.setTextColor(Color.parseColor("#38BDF8"))
            }

            card.tvAlumniConnectAction.setOnClickListener {
                Haptics.confirm(it)
                toggleLocalConnection(al.id, cleanName)
            }

            val openDetail = View.OnClickListener {
                Haptics.nav(it, dragging = false)
                AlumniDetailBottomSheet.newInstance(
                    id = al.id,
                    name = cleanName,
                    role = cleanRole,
                    company = cleanCompany,
                    batch = cleanBatch,
                    connected = al.connected
                ).apply {
                    onConnectionToggled = {
                        if (_binding != null && isAdded) {
                            alumniList = alumniList.map { m ->
                                if (m.id == al.id) m.copy(connected = !m.connected) else m
                            }
                            renderState(animateCards = false)
                        }
                    }
                }.show(parentFragmentManager, "alumni_detail")
            }
            card.root.setOnClickListener(openDetail)
            card.tvAlumniViewAction.setOnClickListener(openDetail)
            container.addView(card.root)
        }

        if (animateCards) {
            Stage4MotionHelper.animateCardsStaggered(container)
        }
    }

    private fun toggleLocalConnection(id: String, name: String) {
        val current = alumniList.firstOrNull { it.id == id } ?: return
        val nextState = !current.connected
        Stage4Repository.toggleAlumniConnect(id)
        alumniList = alumniList.map { if (it.id == id) it.copy(connected = nextState) else it }
        GlassToast.show(
            requireContext(),
            if (nextState) "Connected with $name" else "Connection removed"
        )
        renderState(animateCards = false)
    }

    private fun openRoute(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollAlumniNetwork?.scrollY ?: savedScrollY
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
        savedScrollY = _binding?.scrollAlumniNetwork?.scrollY ?: savedScrollY
        searchWatcher?.let { _binding?.etSearchAlumni?.removeTextChangedListener(it) }
        searchWatcher = null
        Stage4MotionHelper.cancelContainerAnimations(_binding?.alumniListContainer)
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "All"
        private const val FILTER_CONNECTED = "Connected"
    }
}
