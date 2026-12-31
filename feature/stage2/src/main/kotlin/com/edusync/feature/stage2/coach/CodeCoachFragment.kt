package com.edusync.feature.stage2.coach

import android.app.Dialog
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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.CoachDrill
import com.edusync.core.model.CoachHintResult
import com.edusync.core.model.CoachRunResult
import com.edusync.core.model.CoachRunStatus
import com.edusync.core.model.CoachTestResult
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentCodeCoachBinding
import com.edusync.feature.stage2.databinding.ItemCoachDrillBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Stage 2 -> Code Coach Hub -> Guided Workspace flow.
 *
 * - Hub: `All | Easy | Normal | Hard` filter (`Normal` -> backend `Medium`), clean drill cards
 *   (no `(Easy)` suffix, topic/difficulty/XP pills, `Solved ✓` / `Practice ›`), exact-geometry
 *   wireframe skeleton, strictly mutually exclusive Loading/Empty/Error/Success states.
 * - Workspace: Always-visible drill card (Example 1 + collapsible More Examples & Constraints),
 *   top-bar Reset icon, syntax-highlighted monospace editor with line numbers & quick-insert keys,
 *   balanced `AI Hint (step/3)` + `Run & Review`, dedicated stacked collapsible `Coach Hints`
 *   cards (never lost when running tests), neutral idle Diagnostics box, and AI Coach Review
 *   card with complexity, readability tip, and optional follow-up question on `PASSED`.
 */
class CodeCoachFragment : Fragment() {

    private var _binding: FragmentCodeCoachBinding? = null
    private val binding get() = _binding!!

    private var inWorkspace = false
    private var selectedFilter = "All" // "All" | "Easy" | "Medium" | "Hard"
    private var activeDrill: CoachDrill? = null
    private var hubScrollY = 0
    private var isRunning = false
    private var isHintBusy = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var detailsExpanded = false
    private var suppressDraftSave = false
    private var lastFailedHintStep: Int? = null
    private var highlighter: PythonSyntaxHighlighter? = null

    private val unlockedHintCards = LinkedHashMap<String, MutableList<CoachHintResult>>()

    private val quickKeys = listOf(
        "    " to "Tab",
        "(" to "(",
        ")" to ")",
        "[" to "[",
        "]" to "]",
        "{" to "{",
        "}" to "}",
        "'" to "'",
        ":" to ":",
        "=" to "=",
        "==" to "==",
        "in " to "in",
        "not " to "not",
        "if " to "if",
        "else:" to "else:",
        "return " to "return"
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
        _binding = FragmentCodeCoachBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackCoach,
            minBottomDp = 164
        )
        binding.btnBackCoach.setOnClickListener {
            if (inWorkspace) returnToHub() else parentFragmentManager.popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, workspaceBackCallback)

        binding.coachHubEmptyState.configure(
            badge = "",
            title = "No drills found",
            subtitle = "Switch difficulty filter to browse available interview drills."
        )
        binding.ptrCoach.setOnRefreshListener {
            if (!inWorkspace) {
                loadDrills(forceSkeleton = false, finishPtr = true)
            } else {
                binding.ptrCoach.finishRefreshing()
            }
        }

        highlighter = PythonSyntaxHighlighter(binding.etCoachCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvCoachLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvCoachLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etCoachCode.addTextChangedListener(it) }

        binding.etCoachCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeDrill?.let { Stage2Repository.saveCoachDraft(it.drillId, s.toString(), persistNow = false) }
            }
        })

        buildQuickKeys()

        binding.coachFilterAll.setOnClickListener { setFilter("All") }
        binding.coachFilterEasy.setOnClickListener { setFilter("Easy") }
        binding.coachFilterNormal.setOnClickListener { setFilter("Medium") }
        binding.coachFilterHard.setOnClickListener { setFilter("Hard") }
        binding.btnRetryCoachHub.setOnClickListener { loadDrills(forceSkeleton = true) }

        binding.btnToggleCoachDetails.setOnClickListener {
            detailsExpanded = !detailsExpanded
            binding.tvCoachExtraDetails.visibility = if (detailsExpanded) View.VISIBLE else View.GONE
            binding.btnToggleCoachDetails.text = if (detailsExpanded) {
                "More Examples & Constraints  ▴"
            } else {
                "More Examples & Constraints  ▾"
            }
        }

        binding.btnCoachReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnCoachHint.setOnClickListener {
            val drill = activeDrill ?: return@setOnClickListener
            if (!isHintBusy) requestNextHint(drill)
        }
        binding.btnRetryCoachHint.setOnClickListener {
            val drill = activeDrill ?: return@setOnClickListener
            val step = lastFailedHintStep ?: return@setOnClickListener
            if (!isHintBusy) fetchHintStep(drill, step)
        }
        binding.btnCoachRun.setOnClickListener {
            if (!isRunning && activeDrill != null) runCurrentDrill()
        }

        showChrome(workspace = false)

        val cached = Stage2Repository.coachDrills.value
        if (cached.isNotEmpty()) {
            renderHub(cached)
        }
        loadDrills(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.coachDrills.collect { list ->
                    if (_binding == null) return@collect
                    activeDrill?.let { cur ->
                        list.find { it.drillId == cur.drillId }?.let { activeDrill = it }
                    }
                    if (!inWorkspace && (!isInitialLoadInFlight || list.isNotEmpty())) {
                        renderHub(list)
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
            val drill = activeDrill
            val code = _binding?.etCoachCode?.text?.toString()
            if (drill != null && code != null) {
                Stage2Repository.saveCoachDraft(drill.drillId, code, persistNow = true)
            }
        }
        super.onPause()
    }

    private fun setFilter(key: String) {
        selectedFilter = key
        renderHub(Stage2Repository.coachDrills.value)
    }

    private fun loadDrills(forceSkeleton: Boolean, finishPtr: Boolean = false) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.coachHubSkeleton.root,
                emptyView = binding.coachHubEmptyState,
                errorView = binding.coachHubErrorCard,
                contentView = binding.coachDrillsContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncCoachDrills()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            if (finishPtr) binding.ptrCoach.finishRefreshing()
            res.onSuccess { list ->
                hasLoadError = false
                if (!inWorkspace) renderHub(list)
            }.onFailure {
                hasLoadError = Stage2Repository.coachDrills.value.isEmpty()
                if (!inWorkspace) renderHub(Stage2Repository.coachDrills.value)
            }
        }
    }

    private fun renderHub(allDrills: List<CoachDrill>) {
        val b = _binding ?: return
        val ctx = context ?: return

        ThemeManager.applySelectableTab(b.coachFilterAll, selectedFilter == "All")
        ThemeManager.applySelectableTab(b.coachFilterEasy, selectedFilter == "Easy")
        ThemeManager.applySelectableTab(b.coachFilterNormal, selectedFilter == "Medium")
        ThemeManager.applySelectableTab(b.coachFilterHard, selectedFilter == "Hard")

        val filtered = if (selectedFilter == "All") {
            allDrills
        } else {
            allDrills.filter { it.difficulty.equals(selectedFilter, ignoreCase = true) }
        }

        val state = when {
            isInitialLoadInFlight && allDrills.isEmpty() -> ScreenUiState.Loading
            hasLoadError && allDrills.isEmpty() -> ScreenUiState.Error("Couldn't load drills.")
            filtered.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(filtered)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.coachHubSkeleton.root,
            emptyView = b.coachHubEmptyState,
            errorView = b.coachHubErrorCard,
            contentView = b.coachDrillsContainer
        )
        if (state !is ScreenUiState.Success) return

        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val container = b.coachDrillsContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        filtered.forEach { drill ->
            val card = ItemCoachDrillBinding.inflate(inflater, container, false)
            card.tvDrillTopic.text = drill.topic
            card.tvDrillDiff.text = displayDifficulty(drill.difficulty)
            card.tvDrillXp.text = "+${drill.xpReward} XP"
            card.tvDrillTitle.text = stripDifficultySuffix(drill.title)

            if (drill.isCompleted) {
                card.tvDrillStatus.text = "Solved ✓"
                card.tvDrillStatus.setTextColor(green)
                card.tvDrillStatus.background = pillDrawable(greenTint)
            } else {
                card.tvDrillStatus.text = "Practice  ›"
                card.tvDrillStatus.setTextColor(accent)
                card.tvDrillStatus.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 32))
            }
            card.root.setOnClickListener { openWorkspace(drill) }
            container.addView(card.root)
        }
    }

    private fun openWorkspace(drill: CoachDrill) {
        val b = _binding ?: return
        if (!inWorkspace) {
            hubScrollY = b.scrollCoach.scrollY
        }
        activeDrill = drill
        detailsExpanded = false
        lastFailedHintStep = null

        b.tvWsDrillTopic.text = drill.topic.uppercase()
        b.tvWsDrillDiff.text = displayDifficulty(drill.difficulty)
        b.tvWsDrillXp.text = "+${drill.xpReward} XP"
        b.tvWsDrillDesc.text = drill.description
        b.tvCoachFilename.text = "Python • ${drill.filename}"

        val ex1 = drill.examples.firstOrNull()
        b.tvCoachExample1.text = if (ex1 != null) {
            buildString {
                append("Input: ${ex1.input}\nOutput: ${ex1.output}")
                if (!ex1.explanation.isNullOrBlank()) append("\nNote: ${ex1.explanation}")
            }
        } else {
            "See problem description above."
        }

        val extras = buildString {
            drill.examples.drop(1).forEachIndexed { idx, ex ->
                appendLine("Example ${idx + 2}:")
                appendLine("  Input: ${ex.input}")
                appendLine("  Output: ${ex.output}")
                if (!ex.explanation.isNullOrBlank()) appendLine("  Note: ${ex.explanation}")
                appendLine()
            }
            if (drill.constraints.isNotEmpty()) {
                appendLine("Constraints:")
                drill.constraints.forEach { appendLine("• $it") }
            }
        }.trim()
        b.tvCoachExtraDetails.text = extras.ifBlank { "No additional constraints." }
        b.tvCoachExtraDetails.visibility = View.GONE
        b.btnToggleCoachDetails.text = "More Examples & Constraints  ▾"
        b.btnToggleCoachDetails.visibility = if (extras.isNotBlank()) View.VISIBLE else View.GONE

        val initialCode = Stage2Repository.getCoachDraft(drill.drillId)
            ?.takeIf { it.isNotBlank() }
            ?: drill.starterCode

        suppressDraftSave = true
        b.etCoachCode.setText(initialCode)
        b.etCoachCode.setSelection(b.etCoachCode.text?.length ?: 0)
        suppressDraftSave = false

        // Restore previously unlocked hint cards for this drill cleanly
        if (drill.unlockedHints > 0 && unlockedHintCards[drill.drillId].isNullOrEmpty()) {
            val restored = (1..drill.unlockedHints.coerceAtMost(3)).map { step ->
                val hintBody = drill.fallbackHints.getOrNull(step - 1) ?: "Check edge cases step by step."
                val title = when (step) {
                    1 -> "Step 1 • Concept & Approach"
                    2 -> "Step 2 • Edge Case Check"
                    else -> "Step 3 • Structured Pseudocode"
                }
                CoachHintResult(drill.drillId, step, title, hintBody, drill.unlockedHints)
            }.toMutableList()
            unlockedHintCards[drill.drillId] = restored
        }
        renderUnlockedHints(drill)
        resetDiagnosticsToIdle()
        showChrome(workspace = true)
        b.scrollCoach.post { _binding?.scrollCoach?.scrollTo(0, 0) }
    }

    private fun returnToHub() {
        val b = _binding ?: return
        activeDrill?.let { drill ->
            b.etCoachCode.text?.toString()?.let {
                Stage2Repository.saveCoachDraft(drill.drillId, it, persistNow = true)
            }
        }
        showChrome(workspace = false)
        renderHub(Stage2Repository.coachDrills.value)
        val restoreY = hubScrollY
        b.scrollCoach.post { _binding?.scrollCoach?.scrollTo(0, restoreY) }
    }

    private fun showChrome(workspace: Boolean) {
        inWorkspace = workspace
        val b = _binding ?: return
        b.coachHubSection.visibility = if (workspace) View.GONE else View.VISIBLE
        b.coachWorkspaceSection.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnCoachReset.visibility = if (workspace) View.VISIBLE else View.GONE
        workspaceBackCallback.isEnabled = workspace

        val title = if (workspace) {
            stripDifficultySuffix(activeDrill?.title ?: "Code Coach")
        } else {
            "Code Coach"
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

    private fun buildQuickKeys() {
        val b = _binding ?: return
        val ctx = context ?: return
        val row = b.coachQuickKeysRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        quickKeys.forEach { (insertText, label) ->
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
        val et = _binding?.etCoachCode ?: return
        val editable = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), snippet)
    }

    private fun requestNextHint(drill: CoachDrill) {
        val unlockedCount = unlockedHintCards[drill.drillId]?.size ?: 0
        if (unlockedCount >= 3) {
            GlassToast.show(requireContext(), "All 3 progressive hints unlocked below.")
            _binding?.let { b -> b.scrollCoach.post { b.scrollCoach.smoothScrollTo(0, b.coachHintsCard.top) } }
            return
        }
        fetchHintStep(drill, unlockedCount + 1)
    }

    private fun fetchHintStep(drill: CoachDrill, step: Int) {
        val b = _binding ?: return
        val code = b.etCoachCode.text?.toString().orEmpty()
        isHintBusy = true
        lastFailedHintStep = null
        b.btnCoachHint.isEnabled = false
        b.pbCoachHint.visibility = View.VISIBLE
        b.tvCoachHintBtn.text = "Thinking..."
        b.btnRetryCoachHint.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching { Stage2Repository.requestCoachHint(drill.drillId, code, step) }
            if (_binding == null || !isAdded) return@launch
            isHintBusy = false
            binding.btnCoachHint.isEnabled = true
            binding.pbCoachHint.visibility = View.GONE

            result.onSuccess { hint ->
                val list = unlockedHintCards.getOrPut(drill.drillId) { mutableListOf() }
                list.removeAll { it.hintStep == hint.hintStep }
                list.add(hint)
                list.sortBy { it.hintStep }
                renderUnlockedHints(drill)
                binding.scrollCoach.post {
                    _binding?.scrollCoach?.smoothScrollTo(0, binding.coachHintsCard.top)
                }
            }.onFailure {
                lastFailedHintStep = step
                binding.coachHintsCard.visibility = View.VISIBLE
                binding.btnRetryCoachHint.visibility = View.VISIBLE
                updateHintButtonLabel(drill)
                GlassToast.show(requireContext(), "Hint unavailable — tap Retry Hint.")
            }
        }
    }

    private fun renderUnlockedHints(drill: CoachDrill) {
        val b = _binding ?: return
        val ctx = context ?: return
        val list = unlockedHintCards[drill.drillId].orEmpty()
        updateHintButtonLabel(drill)

        if (list.isEmpty()) {
            b.coachHintsCard.visibility = View.GONE
            return
        }
        b.coachHintsCard.visibility = View.VISIBLE
        b.btnRetryCoachHint.visibility = View.GONE
        val container = b.coachHintsContainer
        container.removeAllViews()
        val density = resources.displayMetrics.density

        list.forEach { hint ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    setColor(Color.parseColor("#0B1220"))
                    setStroke(1, Color.parseColor("#24FFFFFF"))
                }
                val p = (12f * density).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * density).toInt() }
            }

            val body = TextView(ctx).apply {
                text = hint.hintText
                textSize = 12.5f
                setLineSpacing(3.5f * density, 1f)
                setTextColor(Color.parseColor("#CBD5E1"))
                setPadding(0, (7f * density).toInt(), 0, 0)
                visibility = View.VISIBLE
            }
            val header = TextView(ctx).apply {
                text = "${hint.title}  ▾"
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.xp_gold))
                setOnClickListener {
                    val expanded = body.visibility == View.VISIBLE
                    body.visibility = if (expanded) View.GONE else View.VISIBLE
                    text = if (expanded) "${hint.title}  ▸" else "${hint.title}  ▾"
                }
            }
            card.addView(header)
            card.addView(body)
            container.addView(card)
        }
    }

    private fun updateHintButtonLabel(drill: CoachDrill) {
        val count = unlockedHintCards[drill.drillId]?.size ?: 0
        _binding?.tvCoachHintBtn?.text = when (count) {
            0 -> "AI Hint (0/3)"
            1, 2 -> "Next Hint ($count/3)"
            else -> "Hints (3/3)"
        }
    }

    private fun runCurrentDrill() {
        val drill = activeDrill ?: return
        val b = _binding ?: return
        val code = b.etCoachCode.text?.toString().orEmpty()
        if (code.trim().isEmpty()) {
            GlassToast.show(requireContext(), "Write your Python function first.")
            return
        }

        isRunning = true
        b.btnCoachRun.isEnabled = false
        b.btnCoachRun.alpha = 0.72f
        b.pbCoachRun.visibility = View.VISIBLE
        b.tvCoachRunBtn.text = "Checking..."
        b.tvCoachDiagLabel.text = "DIAGNOSTICS"
        b.tvCoachResultXpPill.visibility = View.GONE
        b.coachTestsContainer.visibility = View.GONE
        b.coachReviewBox.visibility = View.GONE
        b.coachResultActionsRow.visibility = View.GONE
        b.tvCoachOutput.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvCoachOutput.text = "Running tests & preparing review..."

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.runCoachDrill(drill.drillId, code)
            if (_binding == null || !isAdded) return@launch
            isRunning = false
            binding.btnCoachRun.isEnabled = true
            binding.btnCoachRun.alpha = 1f
            binding.pbCoachRun.visibility = View.GONE
            binding.tvCoachRunBtn.text = "Run & Review"
            renderRunResult(drill, code, res)
        }
    }

    private fun resetDiagnosticsToIdle() {
        val b = _binding ?: return
        b.tvCoachDiagLabel.text = "DIAGNOSTICS"
        b.tvCoachResultXpPill.visibility = View.GONE
        b.tvCoachOutput.setTextColor(Color.parseColor("#94A3B8"))
        b.tvCoachOutput.text = "Request a step-by-step hint or tap Run & Review to test your code."
        b.coachTestsContainer.removeAllViews()
        b.coachTestsContainer.visibility = View.GONE
        b.coachReviewBox.visibility = View.GONE
        b.coachResultActionsRow.visibility = View.GONE
    }

    private fun renderRunResult(drill: CoachDrill, sourceCode: String, res: CoachRunResult) {
        val b = _binding ?: return
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        b.coachTestsContainer.removeAllViews()
        b.tvCoachResultXpPill.visibility = View.GONE
        b.coachReviewBox.visibility = View.GONE
        b.coachResultActionsRow.visibility = View.GONE

        when (res.status) {
            CoachRunStatus.PASSED -> {
                b.tvCoachDiagLabel.text = "ALL TESTS PASSED"
                b.tvCoachResultXpPill.visibility = View.VISIBLE
                b.tvCoachResultXpPill.text = if (res.xpAwarded > 0) {
                    "+${res.xpAwarded} XP earned"
                } else {
                    "Already solved"
                }
                b.tvCoachResultXpPill.setTextColor(green)
                b.tvCoachOutput.setTextColor(green)
                b.tvCoachOutput.text = "All Tests Passed! (${res.passedCount} / ${res.totalCount})"

                if (res.xpAwarded > 0) {
                    ConfettiBurstView.trigger(b.btnCoachRun)
                }

                renderTestRows(res.tests)

                b.coachReviewBox.visibility = View.VISIBLE
                b.tvCoachComplexity.text = res.complexity ?: drill.complexityNote
                b.tvCoachTip.text = res.improvementTip ?: "Clean implementation! All sample and hidden cases passed."
                val followUp = res.followUpQuestion?.takeIf { it.isNotBlank() } ?: drill.followUpQuestion
                if (followUp.isNotBlank()) {
                    b.tvCoachFollowUp.visibility = View.VISIBLE
                    b.tvCoachFollowUp.text = "Follow-Up Question: $followUp"
                } else {
                    b.tvCoachFollowUp.visibility = View.GONE
                }

                // Optionally enrich review tip via live AI gateway without ever failing the passing result
                enrichReviewTipWithAi(drill, sourceCode)

                b.coachResultActionsRow.visibility = View.VISIBLE
                b.btnCoachSecondaryAction.text = "Keep Practicing"
                b.btnCoachSecondaryAction.setOnClickListener { b.etCoachCode.requestFocus() }
                val nextDrill = res.nextDrillId?.let { Stage2Repository.findCoachDrill(it) }
                if (nextDrill != null) {
                    b.btnCoachPrimaryAction.text = "Next Drill  ›"
                    b.btnCoachPrimaryAction.setOnClickListener { openWorkspace(nextDrill) }
                } else {
                    b.btnCoachPrimaryAction.text = "Back to Hub"
                    b.btnCoachPrimaryAction.setOnClickListener { returnToHub() }
                }
            }
            CoachRunStatus.FAILED -> {
                b.tvCoachDiagLabel.text = "NEEDS FIX"
                b.tvCoachOutput.setTextColor(amber)
                b.tvCoachOutput.text = buildString {
                    appendLine("${res.passedCount} / ${res.totalCount} Tests Passed — Almost There")
                    if (res.coachNudge.isNotBlank()) append("Coach Nudge: ${res.coachNudge}")
                }
                renderTestRows(res.tests)
                b.coachResultActionsRow.visibility = View.VISIBLE
                b.btnCoachSecondaryAction.text = "Get Targeted Hint"
                b.btnCoachSecondaryAction.setOnClickListener { requestNextHint(drill) }
                b.btnCoachPrimaryAction.text = "Keep Coding"
                b.btnCoachPrimaryAction.setOnClickListener { b.etCoachCode.requestFocus() }
            }
            CoachRunStatus.ERROR -> {
                b.tvCoachDiagLabel.text = res.errorType?.uppercase() ?: "EXECUTION ERROR"
                b.tvCoachOutput.setTextColor(coral)
                val lineText = res.lineNumber?.let { "Line $it • " }.orEmpty()
                val errText = res.errorType?.let { "$it: " }.orEmpty()
                b.tvCoachOutput.text = buildString {
                    append("$lineText$errText${res.feedback}")
                    if (res.coachNudge.isNotBlank()) append("\n\nTip: ${res.coachNudge}")
                }
            }
            else -> resetDiagnosticsToIdle()
        }

        b.scrollCoach.post {
            _binding?.scrollCoach?.smoothScrollTo(0, b.coachDiagCard.top)
        }
    }

    private fun enrichReviewTipWithAi(drill: CoachDrill, sourceCode: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val prompt = "Give ONE concise 1-sentence code quality/readability tip (no full solution) for this passing ${drill.title} Python solution:\n$sourceCode"
            runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, prompt)
                )
            }.onSuccess { aiRes ->
                val b = _binding ?: return@onSuccess
                val clean = aiRes.message.trim().lineSequence().firstOrNull { it.isNotBlank() }?.take(180)
                if (!clean.isNullOrBlank() && b.coachReviewBox.visibility == View.VISIBLE) {
                    b.tvCoachTip.text = clean
                }
            }
        }
    }

    private fun renderTestRows(tests: List<CoachTestResult>) {
        val b = _binding ?: return
        val ctx = context ?: return
        if (tests.isEmpty()) return

        val container = b.coachTestsContainer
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
                    setStroke(
                        1,
                        if (tc.passed) ColorUtils.setAlphaComponent(green, 90)
                        else ColorUtils.setAlphaComponent(coral, 80)
                    )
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
        val drill = activeDrill ?: return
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
            text = "Your current edits for ${drill.title} will be replaced with the starter scaffold."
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
                Stage2Repository.clearCoachDraft(drill.drillId)
                suppressDraftSave = true
                binding.etCoachCode.setText(drill.starterCode)
                binding.etCoachCode.setSelection(binding.etCoachCode.text?.length ?: 0)
                suppressDraftSave = false
                resetDiagnosticsToIdle()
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

    private fun stripDifficultySuffix(title: String): String =
        title.replace(Regex("\\s*\\((Easy|Medium|Hard|Normal)\\)\\s*$", RegexOption.IGNORE_CASE), "").trim()

    private fun displayDifficulty(raw: String): String = when (raw.trim().lowercase()) {
        "easy" -> "Easy"
        "medium", "normal" -> "Normal"
        "hard" -> "Hard"
        else -> raw
    }

    private fun pillDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }

    override fun onDestroyView() {
        highlighter?.let { _binding?.etCoachCode?.removeTextChangedListener(it) }
        highlighter = null
        super.onDestroyView()
        _binding = null
    }
}
