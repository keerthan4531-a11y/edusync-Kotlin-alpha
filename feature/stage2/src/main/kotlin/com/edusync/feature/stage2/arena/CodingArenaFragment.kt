package com.edusync.feature.stage2.arena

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
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.ArenaJudgeResult
import com.edusync.core.model.ArenaProblem
import com.edusync.core.model.ArenaRunStatus
import com.edusync.core.model.ArenaTestResult
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentCodingArenaBinding
import com.edusync.feature.stage2.databinding.ItemArenaProblemBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Coding Arena Hub -> Dedicated Problem Workspace flow.
 *
 * - Hub: All | Easy | Normal | Hard filter (`Normal` -> backend `Medium`), solved progress pill,
 *   stacked clean challenge cards (no `(Easy)` suffix, no clipped chips), wireframe skeleton,
 *   strictly mutually exclusive Loading/Empty/Error/Success states.
 * - Workspace: Compact Challenge card (Example 1 + collapsible More Examples & Constraints),
 *   top-bar Language pill (strictly executable languages), Reset & Hint icons, real language
 *   filename (`solution.py` / `solution.js`), line numbers + syntax highlight + adaptive quick keys,
 *   balanced `Run Sample` + `Submit` actions, explicit neutral-idle runner card, and `AI Review`
 *   placed cleanly on the Result View.
 */
class CodingArenaFragment : Fragment() {

    private var _binding: FragmentCodingArenaBinding? = null
    private val binding get() = _binding!!

    private var inWorkspace = false
    private var selectedFilter = "All" // "All" | "Easy" | "Medium" | "Hard"
    private var activeProblem: ArenaProblem? = null
    private var selectedLanguage = "python" // "python" | "javascript"
    private var hubScrollY = 0
    private var isExecuting = false
    private var isReviewBusy = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var detailsExpanded = false
    private var suppressDraftSave = false
    private var highlighter: PythonSyntaxHighlighter? = null

    private val pythonQuickKeys = listOf(
        "    " to "Tab",
        "(" to "(",
        ")" to ")",
        "[" to "[",
        "]" to "]",
        "{" to "{",
        "}" to "}",
        ":" to ":",
        "=" to "=",
        "," to ",",
        "return " to "return",
        "for " to "for",
        "if " to "if"
    )

    private val jsQuickKeys = listOf(
        "  " to "Tab",
        "(" to "(",
        ")" to ")",
        "[" to "[",
        "]" to "]",
        "{" to "{",
        "}" to "}",
        ";" to ";",
        "=" to "=",
        "const " to "const",
        "let " to "let",
        "return " to "return",
        "for " to "for"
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
        _binding = FragmentCodingArenaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackArena,
            minBottomDp = 164
        )
        binding.btnBackArena.setOnClickListener {
            if (inWorkspace) returnToHub() else parentFragmentManager.popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, workspaceBackCallback)

        binding.arenaHubEmptyState.configure(
            badge = "",
            title = "No challenges found",
            subtitle = "Switch difficulty filter to browse available Arena problems."
        )

        highlighter = PythonSyntaxHighlighter(binding.etArenaCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvArenaLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvArenaLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etArenaCode.addTextChangedListener(it) }

        binding.etArenaCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeProblem?.let {
                    Stage2Repository.saveArenaDraft(it.problemId, selectedLanguage, s.toString(), persistNow = false)
                }
            }
        })

        binding.arenaFilterAll.setOnClickListener { setFilter("All") }
        binding.arenaFilterEasy.setOnClickListener { setFilter("Easy") }
        binding.arenaFilterNormal.setOnClickListener { setFilter("Medium") }
        binding.arenaFilterHard.setOnClickListener { setFilter("Hard") }
        binding.btnRetryArenaHub.setOnClickListener { loadProblems(forceSkeleton = true) }

        binding.btnToggleArenaDetails.setOnClickListener {
            detailsExpanded = !detailsExpanded
            binding.tvArenaExtraDetails.visibility = if (detailsExpanded) View.VISIBLE else View.GONE
            binding.btnToggleArenaDetails.text = if (detailsExpanded) {
                "More Examples & Constraints  ▴"
            } else {
                "More Examples & Constraints  ▾"
            }
        }

        binding.btnArenaLang.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeProblem?.let { showLanguageDialog(it) }
        }
        binding.btnArenaReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnArenaHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeProblem?.let { showHintDialog(it) }
        }

        binding.btnRunArenaSample.setOnClickListener {
            if (!isExecuting && activeProblem != null) executeJudge(sampleOnly = true)
        }
        binding.btnArenaSubmit.setOnClickListener {
            if (!isExecuting && activeProblem != null) executeJudge(sampleOnly = false)
        }
        binding.btnArenaAiReview.setOnClickListener {
            if (!isReviewBusy && activeProblem != null) runAiReview()
        }

        showChrome(workspace = false)

        val cached = Stage2Repository.arenaProblems.value
        if (cached.isNotEmpty()) {
            renderHub(cached)
        }
        loadProblems(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.arenaProblems.collect { list ->
                    if (_binding == null) return@collect
                    activeProblem?.let { cur ->
                        list.find { it.problemId == cur.problemId }?.let { activeProblem = it }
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
            val prob = activeProblem
            val code = _binding?.etArenaCode?.text?.toString()
            if (prob != null && code != null) {
                Stage2Repository.saveArenaDraft(prob.problemId, selectedLanguage, code, persistNow = true)
            }
        }
        super.onPause()
    }

    private fun setFilter(key: String) {
        selectedFilter = key
        renderHub(Stage2Repository.arenaProblems.value)
    }

    private fun loadProblems(forceSkeleton: Boolean) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.arenaHubSkeleton.root,
                emptyView = binding.arenaHubEmptyState,
                errorView = binding.arenaHubErrorCard,
                contentView = binding.arenaListContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncArenaProblems()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (!inWorkspace) renderHub(list)
            }.onFailure {
                hasLoadError = Stage2Repository.arenaProblems.value.isEmpty()
                if (!inWorkspace) renderHub(Stage2Repository.arenaProblems.value)
            }
        }
    }

    private fun renderHub(allProblems: List<ArenaProblem>) {
        val b = _binding ?: return
        val ctx = context ?: return

        val solvedCount = allProblems.count { it.isSolved }
        b.tvArenaSolvedPill.text = "$solvedCount / ${allProblems.size} Solved"

        ThemeManager.applySelectableTab(b.arenaFilterAll, selectedFilter == "All")
        ThemeManager.applySelectableTab(b.arenaFilterEasy, selectedFilter == "Easy")
        ThemeManager.applySelectableTab(b.arenaFilterNormal, selectedFilter == "Medium")
        ThemeManager.applySelectableTab(b.arenaFilterHard, selectedFilter == "Hard")

        val filtered = if (selectedFilter == "All") {
            allProblems
        } else {
            allProblems.filter { it.difficulty.equals(selectedFilter, ignoreCase = true) }
        }

        val state = when {
            isInitialLoadInFlight && allProblems.isEmpty() -> ScreenUiState.Loading
            hasLoadError && allProblems.isEmpty() -> ScreenUiState.Error("Couldn't load arena challenges.")
            filtered.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(filtered)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.arenaHubSkeleton.root,
            emptyView = b.arenaHubEmptyState,
            errorView = b.arenaHubErrorCard,
            contentView = b.arenaListContainer
        )
        if (state !is ScreenUiState.Success) return

        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val container = b.arenaListContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        filtered.forEach { prob ->
            val card = ItemArenaProblemBinding.inflate(inflater, container, false)
            card.tvArenaCardDiff.text = displayDifficulty(prob.difficulty)
            card.tvArenaCardXp.text = "+${prob.xpReward} XP"
            card.tvArenaCardTitle.text = stripDifficultySuffix(prob.title)

            if (prob.isSolved) {
                card.tvArenaCardStatus.text = "Solved ✓"
                card.tvArenaCardStatus.setTextColor(green)
                card.tvArenaCardStatus.background = pillDrawable(greenTint)
            } else {
                card.tvArenaCardStatus.text = "Solve  ›"
                card.tvArenaCardStatus.setTextColor(accent)
                card.tvArenaCardStatus.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 34))
            }
            card.root.setOnClickListener { openWorkspace(prob) }
            container.addView(card.root)
        }
    }

    private fun openWorkspace(problem: ArenaProblem) {
        val b = _binding ?: return
        if (!inWorkspace) {
            hubScrollY = b.scrollArena.scrollY
        }
        activeProblem = problem
        if (selectedLanguage !in problem.supportedLanguages) {
            selectedLanguage = problem.supportedLanguages.firstOrNull() ?: "python"
        }
        detailsExpanded = false

        b.tvArenaWsDiff.text = displayDifficulty(problem.difficulty)
        b.tvArenaWsXp.text = "+${problem.xpReward} XP"
        b.tvProblemDesc.text = problem.description

        val ex1 = problem.examples.firstOrNull()
        b.tvArenaExample1.text = if (ex1 != null) {
            buildString {
                append("Input: ${ex1.input}\nOutput: ${ex1.output}")
                if (!ex1.explanation.isNullOrBlank()) append("\nNote: ${ex1.explanation}")
            }
        } else {
            "See problem description above."
        }

        val extras = buildString {
            problem.examples.drop(1).forEachIndexed { idx, ex ->
                appendLine("Example ${idx + 2}:")
                appendLine("  Input: ${ex.input}")
                appendLine("  Output: ${ex.output}")
                if (!ex.explanation.isNullOrBlank()) appendLine("  Note: ${ex.explanation}")
                appendLine()
            }
            if (problem.constraints.isNotEmpty()) {
                appendLine("Constraints:")
                problem.constraints.forEach { appendLine("• $it") }
            }
        }.trim()
        b.tvArenaExtraDetails.text = extras.ifBlank { "No additional constraints." }
        b.tvArenaExtraDetails.visibility = View.GONE
        b.btnToggleArenaDetails.text = "More Examples & Constraints  ▾"
        b.btnToggleArenaDetails.visibility = if (extras.isNotBlank()) View.VISIBLE else View.GONE

        applyLanguageChrome(problem)
        resetRunnerToIdle()
        showChrome(workspace = true)
        b.scrollArena.post { _binding?.scrollArena?.scrollTo(0, 0) }
    }

    private fun applyLanguageChrome(problem: ArenaProblem) {
        val b = _binding ?: return
        val isJs = selectedLanguage == "javascript"
        b.btnArenaLang.text = if (isJs) "JS ▾" else "Python ▾"
        b.tvArenaFilename.text = if (isJs) "JavaScript • solution.js" else "Python • solution.py"
        buildQuickKeys(isJs)

        val starter = problem.starterCodeByLang[selectedLanguage]
            ?: problem.starterCodeByLang["python"].orEmpty()
        val initial = Stage2Repository.getArenaDraft(problem.problemId, selectedLanguage)
            ?.takeIf { it.isNotBlank() }
            ?: starter

        suppressDraftSave = true
        b.etArenaCode.setText(initial)
        b.etArenaCode.setSelection(b.etArenaCode.text?.length ?: 0)
        suppressDraftSave = false
    }

    private fun returnToHub() {
        val b = _binding ?: return
        activeProblem?.let { prob ->
            b.etArenaCode.text?.toString()?.let {
                Stage2Repository.saveArenaDraft(prob.problemId, selectedLanguage, it, persistNow = true)
            }
        }
        showChrome(workspace = false)
        renderHub(Stage2Repository.arenaProblems.value)
        val restoreY = hubScrollY
        b.scrollArena.post { _binding?.scrollArena?.scrollTo(0, restoreY) }
    }

    private fun showChrome(workspace: Boolean) {
        inWorkspace = workspace
        val b = _binding ?: return
        b.arenaHubSection.visibility = if (workspace) View.GONE else View.VISIBLE
        b.arenaWorkspaceSection.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnArenaLang.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnArenaReset.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnArenaHint.visibility = if (workspace) View.VISIBLE else View.GONE
        workspaceBackCallback.isEnabled = workspace

        val title = if (workspace) {
            stripDifficultySuffix(activeProblem?.title ?: "Coding Arena")
        } else {
            "Coding Arena"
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

    private fun buildQuickKeys(isJs: Boolean) {
        val b = _binding ?: return
        val ctx = context ?: return
        val row = b.arenaQuickKeysRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        val keys = if (isJs) jsQuickKeys else pythonQuickKeys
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
        val et = _binding?.etArenaCode ?: return
        val editable = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), snippet)
    }

    private fun executeJudge(sampleOnly: Boolean) {
        val prob = activeProblem ?: return
        val b = _binding ?: return
        val code = b.etArenaCode.text?.toString().orEmpty()
        if (code.trim().isEmpty()) {
            GlassToast.show(requireContext(), "Write your solution first.")
            return
        }

        isExecuting = true
        setActionControlsEnabled(false)
        b.pbArenaSubmit.visibility = if (sampleOnly) View.GONE else View.VISIBLE
        b.tvArenaSubmitLabel.text = if (sampleOnly) "Submit" else "Judging..."
        b.tvArenaRunnerLabel.text = if (sampleOnly) "SAMPLE CHECK" else "TEST CASE RUNNER"
        b.tvArenaResultXpPill.visibility = View.GONE
        b.arenaTestResultsContainer.visibility = View.GONE
        b.btnArenaAiReview.visibility = View.GONE
        b.tvArenaAiReviewBody.visibility = View.GONE
        b.arenaResultActionsRow.visibility = View.GONE
        b.tvArenaOutput.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvArenaOutput.text = if (sampleOnly) {
            "Running sample cases..."
        } else {
            "Judging all test cases..."
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val result = Stage2Repository.judgeArenaProblem(
                problemId = prob.problemId,
                language = selectedLanguage,
                sourceCode = code,
                sampleOnly = sampleOnly
            )
            if (_binding == null || !isAdded) return@launch
            isExecuting = false
            setActionControlsEnabled(true)
            binding.pbArenaSubmit.visibility = View.GONE
            binding.tvArenaSubmitLabel.text = "Submit"
            renderJudgeResult(result, sampleOnly)
        }
    }

    private fun setActionControlsEnabled(enabled: Boolean) {
        val b = _binding ?: return
        b.btnRunArenaSample.isEnabled = enabled
        b.btnArenaSubmit.isEnabled = enabled
        b.btnRunArenaSample.alpha = if (enabled) 1f else 0.55f
        b.btnArenaSubmit.alpha = if (enabled) 1f else 0.72f
    }

    private fun resetRunnerToIdle() {
        val b = _binding ?: return
        b.tvArenaRunnerLabel.text = "TEST CASE RUNNER"
        b.tvArenaResultXpPill.visibility = View.GONE
        b.tvArenaOutput.setTextColor(Color.parseColor("#94A3B8"))
        b.tvArenaOutput.text = "Write your solution, then tap Run Sample or Submit"
        b.arenaTestResultsContainer.removeAllViews()
        b.arenaTestResultsContainer.visibility = View.GONE
        b.btnArenaAiReview.visibility = View.GONE
        b.tvArenaAiReviewBody.visibility = View.GONE
        b.arenaResultActionsRow.visibility = View.GONE
    }

    private fun renderJudgeResult(res: ArenaJudgeResult, sampleOnly: Boolean) {
        val b = _binding ?: return
        val ctx = context ?: return
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        b.arenaTestResultsContainer.removeAllViews()
        b.tvArenaResultXpPill.visibility = View.GONE
        b.btnArenaAiReview.visibility = View.GONE
        b.tvArenaAiReviewBody.visibility = View.GONE
        b.arenaResultActionsRow.visibility = View.GONE

        when (res.status) {
            ArenaRunStatus.PASSED -> {
                b.tvArenaRunnerLabel.text = "ACCEPTED"
                b.tvArenaResultXpPill.visibility = View.VISIBLE
                b.tvArenaResultXpPill.text = if (res.xpAwarded > 0) {
                    "+${res.xpAwarded} XP earned"
                } else {
                    "Already solved • Practice"
                }
                b.tvArenaResultXpPill.setTextColor(green)
                b.tvArenaOutput.setTextColor(green)
                b.tvArenaOutput.text = "Accepted! (${res.passedCount} / ${res.totalCount} Passed)"

                if (res.xpAwarded > 0) {
                    ConfettiBurstView.trigger(b.btnArenaSubmit)
                }

                renderTestRows(res.tests)
                b.btnArenaAiReview.visibility = View.VISIBLE
                b.arenaResultActionsRow.visibility = View.VISIBLE
                b.btnArenaSecondaryAction.text = "Back to Hub"
                b.btnArenaSecondaryAction.setOnClickListener { returnToHub() }

                val nextProb = res.nextProblemId?.let { Stage2Repository.findArenaProblem(it) }
                if (nextProb != null) {
                    b.btnArenaPrimaryAction.text = "Next Problem  ›"
                    b.btnArenaPrimaryAction.setOnClickListener { openWorkspace(nextProb) }
                } else {
                    b.btnArenaPrimaryAction.text = "Done"
                    b.btnArenaPrimaryAction.setOnClickListener { returnToHub() }
                }
            }
            ArenaRunStatus.SAMPLE_PASSED -> {
                b.tvArenaRunnerLabel.text = "SAMPLE PASSED"
                b.tvArenaOutput.setTextColor(accent)
                b.tvArenaOutput.text = res.feedback
                renderTestRows(res.tests)
            }
            ArenaRunStatus.FAILED -> {
                b.tvArenaRunnerLabel.text = "WRONG ANSWER"
                b.tvArenaOutput.setTextColor(amber)
                b.tvArenaOutput.text = if (sampleOnly) {
                    "Wrong Answer (${res.passedCount} / ${res.totalCount} Sample Cases Passed)"
                } else {
                    "Wrong Answer (${res.passedCount} / ${res.totalCount} Passed)"
                }
                renderTestRows(res.tests)
                b.btnArenaAiReview.visibility = View.VISIBLE
                b.arenaResultActionsRow.visibility = View.VISIBLE
                b.btnArenaSecondaryAction.text = "Back to Hub"
                b.btnArenaSecondaryAction.setOnClickListener { returnToHub() }
                b.btnArenaPrimaryAction.text = "Keep Coding"
                b.btnArenaPrimaryAction.setOnClickListener { b.etArenaCode.requestFocus() }
            }
            ArenaRunStatus.ERROR -> {
                b.tvArenaRunnerLabel.text = res.errorType?.uppercase() ?: "EXECUTION ERROR"
                b.tvArenaOutput.setTextColor(coral)
                val linePrefix = res.lineNumber?.let { "Line $it • " }.orEmpty()
                val errPrefix = res.errorType?.let { "$it: " }.orEmpty()
                b.tvArenaOutput.text = "$linePrefix$errPrefix${res.feedback}"
            }
            else -> resetRunnerToIdle()
        }

        b.scrollArena.post {
            _binding?.scrollArena?.smoothScrollTo(0, b.arenaRunnerCard.top)
        }
    }

    private fun renderTestRows(tests: List<ArenaTestResult>) {
        val b = _binding ?: return
        val ctx = context ?: return
        if (tests.isEmpty()) return

        val container = b.arenaTestResultsContainer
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
                text = when {
                    tc.isHidden && tc.passed -> "${tc.label} — Passed ✓"
                    tc.isHidden -> "${tc.label} — Failed"
                    tc.passed -> "${tc.label} — Passed ✓"
                    else -> "${tc.label} — Failed"
                }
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

    private fun runAiReview() {
        val prob = activeProblem ?: return
        val b = _binding ?: return
        val code = b.etArenaCode.text?.toString().orEmpty()
        if (code.trim().isEmpty()) {
            GlassToast.show(requireContext(), "Write code before requesting an AI review.")
            return
        }

        val accent = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        isReviewBusy = true
        b.btnArenaAiReview.isEnabled = false
        b.pbArenaAiReview.visibility = View.VISIBLE
        b.tvArenaAiReviewBtn.text = "Reviewing..."
        b.tvArenaAiReviewBody.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val prompt = "Problem: ${prob.title} (${selectedLanguage})\nReview concisely: Big-O Time/Space complexity and readability/optimization tips.\n\nCode:\n$code"
            val result = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, prompt)
                )
            }
            if (_binding == null || !isAdded) return@launch
            isReviewBusy = false
            binding.btnArenaAiReview.isEnabled = true
            binding.pbArenaAiReview.visibility = View.GONE
            binding.tvArenaAiReviewBtn.text = "AI Review"
            binding.tvArenaAiReviewBody.visibility = View.VISIBLE
            result.onSuccess { res ->
                binding.tvArenaAiReviewBody.text = MarkdownFormatter.format(res.message, accent)
            }.onFailure { err ->
                binding.tvArenaAiReviewBody.text = "AI Review unavailable: ${err.message?.take(100) ?: "try again"}"
            }
        }
    }

    private fun showLanguageDialog(problem: ArenaProblem) {
        val ctx = context ?: return
        val langs = problem.supportedLanguages.filter { it == "python" || it == "javascript" }
            .ifEmpty { listOf("python") }
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val density = resources.displayMetrics.density
        val pad = (20f * density).toInt()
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
            text = "Select Language"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, (10f * density).toInt())
        })
        langs.forEach { lang ->
            val selected = lang == selectedLanguage
            val label = if (lang == "javascript") "JavaScript (Node 18)" else "Python (3.10)"
            card.addView(TextView(ctx).apply {
                text = if (selected) "$label  ✓" else label
                textSize = 14f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (selected) ContextCompat.getColor(ctx, DesignR.color.edusync_accent) else Color.WHITE)
                background = pillDrawable(if (selected) Color.parseColor("#2238BDF8") else Color.parseColor("#14FFFFFF"))
                val hp = (16f * density).toInt()
                val vp = (12f * density).toInt()
                setPadding(hp, vp, hp, vp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * density).toInt() }
                setOnClickListener {
                    if (lang != selectedLanguage) {
                        // Persist current language draft cleanly before switching
                        binding.etArenaCode.text?.toString()?.let { code ->
                            Stage2Repository.saveArenaDraft(problem.problemId, selectedLanguage, code, persistNow = true)
                        }
                        selectedLanguage = lang
                        applyLanguageChrome(problem)
                        resetRunnerToIdle()
                    }
                    dialog.dismiss()
                }
            })
        }
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.84f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun showResetConfirmDialog() {
        val prob = activeProblem ?: return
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
            text = "Only your $selectedLanguage draft for ${prob.title} will be reset."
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
                Stage2Repository.clearArenaDraft(prob.problemId, selectedLanguage)
                val starter = prob.starterCodeByLang[selectedLanguage]
                    ?: prob.starterCodeByLang["python"].orEmpty()
                suppressDraftSave = true
                binding.etArenaCode.setText(starter)
                binding.etArenaCode.setSelection(binding.etArenaCode.text?.length ?: 0)
                suppressDraftSave = false
                resetRunnerToIdle()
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

    private fun showHintDialog(problem: ArenaProblem) {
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
            text = "Problem Hints"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        val body = problem.hints.mapIndexed { idx, h -> "${idx + 1}. $h" }.joinToString("\n\n")
            .ifBlank { "Break the task down with a small example first." }
        card.addView(TextView(ctx).apply {
            text = body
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
        highlighter?.let { _binding?.etArenaCode?.removeTextChangedListener(it) }
        highlighter = null
        super.onDestroyView()
        _binding = null
    }
}
