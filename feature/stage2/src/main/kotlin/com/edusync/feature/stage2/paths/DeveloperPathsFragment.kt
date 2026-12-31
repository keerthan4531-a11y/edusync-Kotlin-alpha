package com.edusync.feature.stage2.paths

import android.animation.ObjectAnimator
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.DevPathMilestone
import com.edusync.core.model.DevPathRunResult
import com.edusync.core.model.DevPathRunStatus
import com.edusync.core.model.DevPathTestResult
import com.edusync.core.model.DevPathTrack
import com.edusync.feature.stage2.databinding.FragmentDeveloperPathsBinding
import com.edusync.feature.stage2.databinding.ItemDevPathMilestoneBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Stage 2 -> Dev Paths Hub -> Interactive Lesson & Boss Workspace.
 *
 * - Hub: Single `< | Dev Paths` top bar, balanced 4-segment `Python | C | C++ | Web` tab bar,
 *   Track Progress summary card, connected timeline milestone list with zero upfront `Hint:`
 *   spoilers and compact `Start ›` / `Challenge ›` / `Done ✓` cues.
 * - Workspace: Always-visible Task/Spec card (incl. full `Snake Charmer Game` `(0, 0)` & U/D/L/R
 *   rules), top-bar Reset & Hint icons, syntax-highlighted monospace editor with line numbers &
 *   adaptive quick-insert bar, single `Run & Check` CTA, and explicit IDLE/RUNNING/PASSED/FAILED/ERROR
 *   feedback preserving typed drafts across runs and Back navigation.
 */
class DeveloperPathsFragment : Fragment() {

    private var _binding: FragmentDeveloperPathsBinding? = null
    private val binding get() = _binding!!

    private var selectedKey = Stage2Repository.selectedDevPathKey
    private var inWorkspace = false
    private var activeMilestone: DevPathMilestone? = null
    private var hubScrollY = 0
    private var isExecuting = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var suppressDraftSave = false
    private var progressAnimator: ObjectAnimator? = null
    private var lastProgressKey = ""
    private var highlighter: PythonSyntaxHighlighter? = null

    private val pythonKeys = listOf(
        "    " to "Tab", "(" to "(", ")" to ")", "'" to "'", "\"" to "\"",
        "=" to "=", ":" to ":", "," to ",", "range(" to "range", "print(" to "print",
        "for " to "for", "return " to "return"
    )
    private val cKeys = listOf(
        "    " to "Tab", "(" to "(", ")" to ")", "{" to "{", "}" to "}",
        ";" to ";", "\"" to "\"", "*" to "*", "printf(" to "printf",
        "malloc(" to "malloc", "free(" to "free", "return " to "return"
    )
    private val webKeys = listOf(
        "  " to "Tab", "<" to "<", ">" to ">", "/" to "/", "(" to "(", ")" to ")",
        "'" to "'", ";" to ";", "<h1>" to "<h1>", "</h1>" to "</h1>",
        "console.log(" to "log"
    )

    private val workspaceBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (inWorkspace) returnToHub()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDeveloperPathsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackDevPaths,
            minBottomDp = 164
        )
        binding.btnBackDevPaths.setOnClickListener {
            if (inWorkspace) returnToHub() else parentFragmentManager.popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, workspaceBackCallback)

        binding.devPathsEmptyState.configure(
            badge = "",
            title = "No tracks available",
            subtitle = "Check back later for updated engineering tracks."
        )

        highlighter = PythonSyntaxHighlighter(binding.etDpCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvDpLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvDpLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etDpCode.addTextChangedListener(it) }

        binding.etDpCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeMilestone?.let {
                    Stage2Repository.saveDevPathDraft(it.trackId, it.milestoneId, s.toString(), persistNow = false)
                }
            }
        })

        binding.tabDpPython.setOnClickListener { selectTrack("python") }
        binding.tabDpC.setOnClickListener { selectTrack("c") }
        binding.tabDpCpp.setOnClickListener { selectTrack("cpp") }
        binding.tabDpWeb.setOnClickListener { selectTrack("web") }
        binding.btnRetryDevPaths.setOnClickListener { loadTracks(forceSkeleton = true) }

        binding.btnDevPathReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnDevPathHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeMilestone?.let { showHintDialog(it) }
        }
        binding.btnDpRunCheck.setOnClickListener {
            if (!isExecuting && activeMilestone != null) runCurrentMilestone()
        }

        selectedKey = Stage2Repository.selectedDevPathKey.ifBlank { "python" }
        showChrome(workspace = false)
        applyTabHighlight(selectedKey)

        val cached = Stage2Repository.devPathTracks.value
        if (cached.isNotEmpty()) {
            renderHub(cached, animateProgress = false)
        }
        loadTracks(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.devPathTracks.collect { list ->
                    if (_binding == null) return@collect
                    activeMilestone?.let { cur ->
                        list.find { it.key == cur.trackId }
                            ?.milestones
                            ?.find { it.milestoneId == cur.milestoneId }
                            ?.let { activeMilestone = it }
                    }
                    if (!inWorkspace && (!isInitialLoadInFlight || list.isNotEmpty())) {
                        renderHub(list, animateProgress = false)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showChrome(inWorkspace)
    }

    override fun onPause() {
        if (inWorkspace) {
            val ms = activeMilestone
            val code = _binding?.etDpCode?.text?.toString()
            if (ms != null && code != null) {
                Stage2Repository.saveDevPathDraft(ms.trackId, ms.milestoneId, code, persistNow = true)
            }
        }
        super.onPause()
    }

    private fun selectTrack(key: String) {
        if (key == selectedKey) return
        Haptics.nav(binding.devPathTabsRow, dragging = false)
        selectedKey = key
        Stage2Repository.selectedDevPathKey = key
        applyTabHighlight(key)
        renderHub(Stage2Repository.devPathTracks.value, animateProgress = true)
    }

    private fun applyTabHighlight(key: String) {
        val b = _binding ?: return
        val ctx = context ?: return
        val inactive = Color.parseColor("#CBD5E1")
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        listOf(
            b.tabDpPython to "python",
            b.tabDpC to "c",
            b.tabDpCpp to "cpp",
            b.tabDpWeb to "web"
        ).forEach { (tab, k) ->
            val selected = k == key
            tab.setBackgroundResource(
                if (selected) DesignR.drawable.bg_primary_pill else android.R.color.transparent
            )
            tab.setTextColor(if (selected) onInverse else inactive)
        }
    }

    private fun loadTracks(forceSkeleton: Boolean) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.devPathsSkeleton.root,
                emptyView = binding.devPathsEmptyState,
                errorView = binding.devPathsErrorCard,
                contentView = binding.devPathsContentContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncDevPaths()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (!inWorkspace) renderHub(list, animateProgress = false)
            }.onFailure {
                hasLoadError = Stage2Repository.devPathTracks.value.isEmpty()
                if (!inWorkspace) renderHub(Stage2Repository.devPathTracks.value, animateProgress = false)
            }
        }
    }

    private fun renderHub(tracks: List<DevPathTrack>, animateProgress: Boolean) {
        val b = _binding ?: return
        val ctx = context ?: return

        val track = tracks.find { it.key == selectedKey } ?: tracks.firstOrNull()
        val state = when {
            isInitialLoadInFlight && tracks.isEmpty() -> ScreenUiState.Loading
            hasLoadError && tracks.isEmpty() -> ScreenUiState.Error("Couldn't load tracks.")
            track == null -> ScreenUiState.Empty
            else -> ScreenUiState.Success(track)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.devPathsSkeleton.root,
            emptyView = b.devPathsEmptyState,
            errorView = b.devPathsErrorCard,
            contentView = b.devPathsContentContainer
        )
        if (state !is ScreenUiState.Success || track == null) return

        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val indigo = Color.parseColor("#818CF8")
        val indigoTint = ColorUtils.setAlphaComponent(indigo, 36)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        val total = track.milestones.size.coerceAtLeast(1)
        val doneCount = track.milestones.count { it.isCompleted }
        val pct = (doneCount * 100) / total
        val allDone = doneCount == track.milestones.size && track.milestones.isNotEmpty()
        val progColor = if (allDone) green else accent

        b.tvDpTrackTitle.text = track.title
        b.tvDpTrackCount.text = "$doneCount / ${track.milestones.size} Completed"
        b.tvDpTrackPct.text = "$pct%"
        b.tvDpTrackPct.setTextColor(if (allDone) green else Color.parseColor("#CBD5E1"))
        b.pbDpTrackProgress.progressTintList = ColorStateList.valueOf(progColor)

        val targetKey = "${track.key}:$pct"
        progressAnimator?.cancel()
        if (animateProgress || (lastProgressKey.startsWith("${track.key}:") && lastProgressKey != targetKey)) {
            progressAnimator = ObjectAnimator.ofInt(b.pbDpTrackProgress, "progress", b.pbDpTrackProgress.progress, pct).apply {
                duration = 380L
                interpolator = DecelerateInterpolator()
                start()
            }
        } else {
            b.pbDpTrackProgress.progress = pct
        }
        lastProgressKey = targetKey

        val container = b.devPathLessonsContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        val nextIncompleteId = track.milestones.firstOrNull { !it.isCompleted }?.milestoneId

        track.milestones.forEachIndexed { idx, ms ->
            val row = ItemDevPathMilestoneBinding.inflate(inflater, container, false)
            row.lineTop.visibility = if (idx == 0) View.INVISIBLE else View.VISIBLE
            row.lineBottom.visibility = if (idx == track.milestones.lastIndex) View.INVISIBLE else View.VISIBLE

            val langLabel = when (ms.language) {
                "python" -> "Python"
                "c" -> "C"
                "cpp" -> "C++"
                else -> "Web"
            }

            row.tvMsXpPill.text = "+${ms.xpReward} XP"
            row.tvMsLangPill.text = langLabel
            row.tvMsTitle.text = ms.title.removePrefix("Boss:").trim()
            row.tvMsDesc.text = ms.description

            if (ms.isBoss) {
                row.tvBossTag.visibility = View.VISIBLE
                row.tvBossTag.background = pillDrawable(indigoTint)
                row.tvNodeBadge.text = if (ms.isCompleted) "✓" else "★"
            } else {
                row.tvBossTag.visibility = View.GONE
                row.tvNodeBadge.text = if (ms.isCompleted) "✓" else "%02d".format(ms.order)
            }

            when {
                ms.isCompleted -> {
                    row.tvNodeBadge.setTextColor(green)
                    row.tvNodeBadge.background = pillDrawable(greenTint)
                    row.tvMsStatusPill.text = if (ms.isBoss) "Defeated ✓" else "Done ✓"
                    row.tvMsStatusPill.setTextColor(green)
                    row.tvMsStatusPill.background = pillDrawable(greenTint)
                }
                ms.isBoss -> {
                    row.tvNodeBadge.setTextColor(indigo)
                    row.tvNodeBadge.background = pillDrawable(indigoTint)
                    row.tvMsStatusPill.text = "Challenge  ›"
                    row.tvMsStatusPill.setTextColor(indigo)
                    row.tvMsStatusPill.background = pillDrawable(indigoTint)
                }
                ms.milestoneId == nextIncompleteId -> {
                    row.tvNodeBadge.setTextColor(accent)
                    row.tvNodeBadge.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 34))
                    row.tvMsStatusPill.text = "Start  ›"
                    row.tvMsStatusPill.setTextColor(accent)
                    row.tvMsStatusPill.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 34))
                }
                else -> {
                    row.tvNodeBadge.setTextColor(Color.parseColor("#CBD5E1"))
                    row.tvNodeBadge.background = pillDrawable(Color.parseColor("#1AFFFFFF"))
                    row.tvMsStatusPill.text = "Start  ›"
                    row.tvMsStatusPill.setTextColor(accent)
                    row.tvMsStatusPill.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 30))
                }
            }

            row.milestoneCardRoot.setOnClickListener { openWorkspace(ms) }
            container.addView(row.root)
        }
    }

    private fun openWorkspace(ms: DevPathMilestone) {
        val b = _binding ?: return
        if (!inWorkspace) {
            hubScrollY = b.scrollDevPaths.scrollY
        }
        activeMilestone = ms

        val langLabel = when (ms.language) {
            "python" -> "Python"
            "c" -> "C"
            "cpp" -> "C++"
            else -> "HTML/JS"
        }

        b.tvDpWsBadge.text = if (ms.isBoss) "TRACK BOSS" else "MILESTONE %02d".format(ms.order)
        b.tvDpWsXp.text = "+${ms.xpReward} XP"
        b.tvDpWsDesc.text = ms.description
        b.tvDpWsRules.text = ms.rules
        b.tvDpWsExpected.text = if (ms.sampleInput != "(none)" && ms.sampleInput.isNotBlank()) {
            "Input: ${ms.sampleInput}\nExpected: ${ms.expectedOutput}"
        } else {
            ms.expectedOutput
        }
        b.tvDpFilename.text = "$langLabel • ${ms.filename}"

        buildQuickKeys(ms.language)

        val initial = Stage2Repository.getDevPathDraft(ms.trackId, ms.milestoneId)
            ?.takeIf { it.isNotBlank() }
            ?: ms.starterCode
        suppressDraftSave = true
        b.etDpCode.setText(initial)
        b.etDpCode.setSelection(b.etDpCode.text?.length ?: 0)
        suppressDraftSave = false

        resetResultToIdle()
        showChrome(workspace = true)
        b.scrollDevPaths.post { _binding?.scrollDevPaths?.scrollTo(0, 0) }
    }

    private fun returnToHub() {
        val b = _binding ?: return
        activeMilestone?.let { ms ->
            b.etDpCode.text?.toString()?.let {
                Stage2Repository.saveDevPathDraft(ms.trackId, ms.milestoneId, it, persistNow = true)
            }
        }
        showChrome(workspace = false)
        renderHub(Stage2Repository.devPathTracks.value, animateProgress = false)
        val restoreY = hubScrollY
        b.scrollDevPaths.post { _binding?.scrollDevPaths?.scrollTo(0, restoreY) }
    }

    private fun showChrome(workspace: Boolean) {
        inWorkspace = workspace
        val b = _binding ?: return
        b.devPathsHubSection.visibility = if (workspace) View.GONE else View.VISIBLE
        b.devPathWorkspaceSection.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnDevPathReset.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnDevPathHint.visibility = if (workspace) View.VISIBLE else View.GONE
        workspaceBackCallback.isEnabled = workspace

        val title = if (workspace) {
            activeMilestone?.title?.removePrefix("Boss:")?.trim() ?: "Dev Paths"
        } else {
            "Dev Paths"
        }
        setGlobalTopBarTitle(title)
    }

    private fun setGlobalTopBarTitle(title: String) {
        val act = activity ?: return
        val id = act.resources.getIdentifier("tvBrandTitle", "id", act.packageName)
        if (id != 0) {
            act.findViewById<TextView>(id)?.text = title
        }
    }

    private fun buildQuickKeys(language: String) {
        val b = _binding ?: return
        val ctx = context ?: return
        val row = b.dpQuickKeysRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        val keys = when (language) {
            "c", "cpp" -> cKeys
            "javascript" -> webKeys
            else -> pythonKeys
        }
        keys.forEach { (insertText, label) ->
            val pill = TextView(ctx).apply {
                text = label
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#E2E8F0"))
                background = pillDrawable(Color.parseColor("#1E293B"))
                gravity = Gravity.CENTER
                val hp = (11f * density).toInt()
                val vp = (6f * density).toInt()
                setPadding(hp, vp, hp, vp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (32f * density).toInt()
                ).apply { marginEnd = (6f * density).toInt() }
                setOnClickListener {
                    Haptics.nav(this, dragging = false)
                    insertAtCursor(insertText)
                }
            }
            row.addView(pill)
        }
    }

    private fun insertAtCursor(snippet: String) {
        val et = _binding?.etDpCode ?: return
        val editable = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), snippet)
    }

    private fun runCurrentMilestone() {
        val ms = activeMilestone ?: return
        val b = _binding ?: return
        val code = b.etDpCode.text?.toString().orEmpty()

        isExecuting = true
        b.btnDpRunCheck.isEnabled = false
        b.btnDpRunCheck.alpha = 0.72f
        b.pbDpRun.visibility = View.VISIBLE
        b.tvDpRunLabel.text = "Checking your solution..."
        b.tvDpResultLabel.text = "OUTPUT"
        b.tvDpResultXpPill.visibility = View.GONE
        b.tvDpComparison.visibility = View.GONE
        b.dpTestsContainer.visibility = View.GONE
        b.dpResultActionsRow.visibility = View.GONE
        b.tvDpResultMessage.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvDpResultMessage.text = "Running in live sandbox..."

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.runDevPathMilestone(ms.trackId, ms.milestoneId, code)
            if (_binding == null || !isAdded) return@launch
            isExecuting = false
            binding.btnDpRunCheck.isEnabled = true
            binding.btnDpRunCheck.alpha = 1f
            binding.pbDpRun.visibility = View.GONE
            binding.tvDpRunLabel.text = "Run & Check"
            renderRunResult(ms, res)
        }
    }

    private fun resetResultToIdle() {
        val b = _binding ?: return
        b.tvDpResultLabel.text = "OUTPUT"
        b.tvDpResultXpPill.visibility = View.GONE
        b.tvDpResultMessage.setTextColor(Color.parseColor("#94A3B8"))
        b.tvDpResultMessage.text = "Write your code, then tap Run & Check"
        b.tvDpComparison.visibility = View.GONE
        b.dpTestsContainer.removeAllViews()
        b.dpTestsContainer.visibility = View.GONE
        b.dpResultActionsRow.visibility = View.GONE
    }

    private fun renderRunResult(ms: DevPathMilestone, res: DevPathRunResult) {
        val b = _binding ?: return
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        b.tvDpResultXpPill.visibility = View.GONE
        b.tvDpComparison.visibility = View.GONE
        b.dpTestsContainer.removeAllViews()
        b.dpTestsContainer.visibility = View.GONE
        b.dpResultActionsRow.visibility = View.GONE

        when (res.status) {
            DevPathRunStatus.PASSED -> {
                b.tvDpResultLabel.text = if (ms.isBoss) "BOSS DEFEATED" else "MILESTONE CLEARED"
                b.tvDpResultXpPill.visibility = View.VISIBLE
                b.tvDpResultXpPill.text = if (res.xpAwarded > 0) {
                    "+${res.xpAwarded} XP earned"
                } else {
                    "Already cleared • Replay"
                }
                b.tvDpResultXpPill.setTextColor(green)
                b.tvDpResultMessage.setTextColor(green)
                b.tvDpResultMessage.text = res.feedback

                if (res.xpAwarded > 0) ConfettiBurstView.trigger(b.btnDpRunCheck)

                if (res.tests.isNotEmpty()) {
                    renderTestRows(res.tests)
                } else {
                    b.tvDpComparison.visibility = View.VISIBLE
                    b.tvDpComparison.text = "Your Output:\n${res.actualOutput.ifBlank { "(empty)" }}\n\nExpected Output:\n${res.expectedOutput}"
                }

                b.dpResultActionsRow.visibility = View.VISIBLE
                b.btnDpSecondaryAction.text = "Replay"
                b.btnDpSecondaryAction.setOnClickListener {
                    Stage2Repository.clearDevPathDraft(ms.trackId, ms.milestoneId)
                    suppressDraftSave = true
                    b.etDpCode.setText(ms.starterCode)
                    b.etDpCode.setSelection(b.etDpCode.text?.length ?: 0)
                    suppressDraftSave = false
                    resetResultToIdle()
                }
                val track = Stage2Repository.devPathTracks.value.find { it.key == ms.trackId }
                val nextMs = res.nextMilestoneId?.let { id -> track?.milestones?.find { it.milestoneId == id } }
                if (nextMs != null) {
                    b.btnDpPrimaryAction.text = "Next Milestone  ›"
                    b.btnDpPrimaryAction.setOnClickListener { openWorkspace(nextMs) }
                } else {
                    b.btnDpPrimaryAction.text = "Back to Track"
                    b.btnDpPrimaryAction.setOnClickListener { returnToHub() }
                }
            }
            DevPathRunStatus.FAILED -> {
                b.tvDpResultLabel.text = "TRY AGAIN"
                b.tvDpResultMessage.setTextColor(amber)
                b.tvDpResultMessage.text = res.feedback

                if (res.tests.isNotEmpty()) {
                    renderTestRows(res.tests)
                } else {
                    b.tvDpComparison.visibility = View.VISIBLE
                    b.tvDpComparison.text = "Your Output:\n${res.actualOutput.ifBlank { "(empty)" }}\n\nExpected Output:\n${res.expectedOutput}"
                }

                b.dpResultActionsRow.visibility = View.VISIBLE
                b.btnDpSecondaryAction.text = "Hint"
                b.btnDpSecondaryAction.setOnClickListener { showHintDialog(ms) }
                b.btnDpPrimaryAction.text = "Try Again"
                b.btnDpPrimaryAction.setOnClickListener { b.etDpCode.requestFocus() }
            }
            DevPathRunStatus.ERROR -> {
                b.tvDpResultLabel.text = res.errorType?.uppercase() ?: "EXECUTION ERROR"
                b.tvDpResultMessage.setTextColor(coral)
                val linePrefix = res.lineNumber?.let { "Line $it • " }.orEmpty()
                val errPrefix = res.errorType?.let { "$it: " }.orEmpty()
                b.tvDpResultMessage.text = "$linePrefix$errPrefix${res.feedback}"
            }
            else -> resetResultToIdle()
        }

        b.scrollDevPaths.post {
            _binding?.scrollDevPaths?.smoothScrollTo(0, b.dpResultCard.top)
        }
    }

    private fun renderTestRows(tests: List<DevPathTestResult>) {
        val b = _binding ?: return
        val ctx = context ?: return
        val container = b.dpTestsContainer
        container.removeAllViews()
        container.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#F87171")

        tests.forEach { tc ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10f * density
                    setColor(Color.parseColor("#0B1220"))
                    setStroke(1, if (tc.passed) ColorUtils.setAlphaComponent(green, 90) else ColorUtils.setAlphaComponent(coral, 80))
                }
                val hp = (12f * density).toInt()
                val vp = (9f * density).toInt()
                setPadding(hp, vp, hp, vp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (7f * density).toInt() }
            }
            row.addView(TextView(ctx).apply {
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTypeface(typeface, Typeface.BOLD)
                text = if (tc.passed) "${tc.label} — Passed ✓" else "${tc.label} — Failed"
                setTextColor(if (tc.passed) green else coral)
            })
            if (!tc.isHidden) {
                row.addView(TextView(ctx).apply {
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(Color.parseColor("#CBD5E1"))
                    text = "Input: ${tc.input}\nExpected: ${tc.expected}\nYour Output: ${tc.actual}"
                    setPadding(0, (4f * density).toInt(), 0, 0)
                })
            }
            container.addView(row)
        }
    }

    private fun showResetConfirmDialog() {
        val ms = activeMilestone ?: return
        val ctx = context ?: return
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val density = resources.displayMetrics.density
        val pad = (22f * density).toInt()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22f * density
                setColor(Color.parseColor("#EE101727"))
                setStroke(1, Color.parseColor("#2AFFFFFF"))
            }
            setPadding(pad, pad, pad, pad)
        }
        card.addView(TextView(ctx).apply {
            text = "Reset to starter code?"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(ctx).apply {
            text = "Your current edits for ${ms.title} will be replaced with the starter scaffold."
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (8f * density).toInt(), 0, (18f * density).toInt())
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        row.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding((16f * density).toInt(), (10f * density).toInt(), (16f * density).toInt(), (10f * density).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Reset"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F87171"))
            setPadding((16f * density).toInt(), (10f * density).toInt(), (8f * density).toInt(), (10f * density).toInt())
            setOnClickListener {
                Stage2Repository.clearDevPathDraft(ms.trackId, ms.milestoneId)
                suppressDraftSave = true
                binding.etDpCode.setText(ms.starterCode)
                binding.etDpCode.setSelection(binding.etDpCode.text?.length ?: 0)
                suppressDraftSave = false
                resetResultToIdle()
                dialog.dismiss()
                GlassToast.show(ctx, "Reset to starter code.")
            }
        })
        card.addView(row)
        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.86f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun showHintDialog(ms: DevPathMilestone) {
        val ctx = context ?: return
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val density = resources.displayMetrics.density
        val pad = (22f * density).toInt()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22f * density
                setColor(Color.parseColor("#EE101727"))
                setStroke(1, Color.parseColor("#2AFFFFFF"))
            }
            setPadding(pad, pad, pad, pad)
        }
        card.addView(TextView(ctx).apply {
            text = "Hint"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(ctx).apply {
            text = ms.hint
            textSize = 13.5f
            setLineSpacing(4f * density, 1f)
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, (12f * density).toInt(), 0, (18f * density).toInt())
        })
        card.addView(TextView(ctx).apply {
            text = "Got it"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = pillDrawable(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setTextColor(Color.parseColor("#090D16"))
            setPadding(0, (10f * density).toInt(), 0, (10f * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { dialog.dismiss() }
        })
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun pillDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        progressAnimator = null
        highlighter?.let { _binding?.etDpCode?.removeTextChangedListener(it) }
        highlighter = null
        super.onDestroyView()
        _binding = null
    }
}
