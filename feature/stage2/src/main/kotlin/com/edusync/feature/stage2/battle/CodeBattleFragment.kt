package com.edusync.feature.stage2.battle

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.CodeBattleConfig
import com.edusync.core.model.CodeBattleDifficultyConfig
import com.edusync.core.model.CodeBattleEvalResult
import com.edusync.core.model.CodeBattleMatch
import com.edusync.core.model.CodeBattleOutcome
import com.edusync.core.model.CodeBattlePhase
import com.edusync.feature.stage2.databinding.FragmentCodeBattleBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * End-to-end 1v1 Code Battle flow: HUB -> SEARCHING -> MATCHED -> ACTIVE -> RESULT.
 *
 * - Single source of truth for duration & XP (eliminates the old 05:00 vs 09:58 timer bug).
 * - Countdown strictly reads `expiresAtMs - now` with server clock offset.
 * - Executes Python safely through Piston sandbox with cycle-safe `ListNode` harness.
 */
class CodeBattleFragment : Fragment() {

    private var _binding: FragmentCodeBattleBinding? = null
    private val binding get() = _binding!!

    private var phase: CodeBattlePhase = CodeBattlePhase.HUB
    private var selectedDiffKey: String = "Easy"
    private var currentMatch: CodeBattleMatch? = null
    private var isEvaluating = false
    private var submittedCodeSnapshot = ""
    private var moreExamplesOpen = false
    private var submittedPreviewOpen = false

    private var searchJob: Job? = null
    private var matchCountdownJob: Job? = null
    private var timerJob: Job? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private var highlighter: PythonSyntaxHighlighter? = null

    private val quickKeys = listOf(
        "    " to "Tab",
        "(" to "(",
        ")" to ")",
        ":" to ":",
        "=" to "=",
        "." to ".",
        "," to ",",
        "None" to "None",
        "return " to "return",
        "while " to "while",
        "for " to "for"
    )

    private val forfeitBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (phase == CodeBattlePhase.ACTIVE && currentMatch != null) {
                showForfeitConfirmDialog()
            } else if (phase == CodeBattlePhase.SEARCHING || phase == CodeBattlePhase.MATCHED) {
                cancelMatchmaking()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeBattleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackBattle,
            minBottomDp = 164
        )
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, forfeitBackCallback)

        // Editor syntax highlighter + line numbers gutter
        highlighter = PythonSyntaxHighlighter(binding.etBattleCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvBattleLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvBattleLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etBattleCode.addTextChangedListener(it) }

        buildQuickKeys()

        binding.btnDiffEasy.setOnClickListener { selectDifficulty("Easy") }
        binding.btnDiffNormal.setOnClickListener { selectDifficulty("Medium") }
        binding.btnDiffHard.setOnClickListener { selectDifficulty("Hard") }

        binding.btnFindOpponent.setOnClickListener {
            Haptics.nav(it, dragging = false)
            startMatchmaking()
        }
        binding.btnCancelSearch.setOnClickListener {
            Haptics.nav(it, dragging = false)
            cancelMatchmaking()
        }

        binding.btnToggleMoreExamples.setOnClickListener {
            moreExamplesOpen = !moreExamplesOpen
            binding.tvMoreExamplesBody.visibility = if (moreExamplesOpen) View.VISIBLE else View.GONE
            binding.btnToggleMoreExamples.text = if (moreExamplesOpen) {
                "More Examples & Constraints  ▴"
            } else {
                "More Examples & Constraints  ▾"
            }
        }

        binding.btnResetBattleCode.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetCodeConfirmDialog()
        }

        binding.btnRunBattleTests.setOnClickListener {
            if (!isEvaluating && phase == CodeBattlePhase.ACTIVE) {
                evaluateBattle(isFinal = false)
            }
        }
        binding.btnSubmitBattle.setOnClickListener {
            if (!isEvaluating && phase == CodeBattlePhase.ACTIVE) {
                evaluateBattle(isFinal = true)
            }
        }

        binding.btnToggleSubmittedCode.setOnClickListener {
            submittedPreviewOpen = !submittedPreviewOpen
            binding.tvSubmittedCodePreview.visibility = if (submittedPreviewOpen) View.VISIBLE else View.GONE
            binding.btnToggleSubmittedCode.text = if (submittedPreviewOpen) {
                "Hide Your Code  ▴"
            } else {
                "View Your Code  ▾"
            }
        }

        binding.btnNewBattle.setOnClickListener {
            Haptics.nav(it, dragging = false)
            resetToHub()
        }
        binding.btnResultBackStage2.setOnClickListener {
            Haptics.nav(it, dragging = false)
            parentFragmentManager.popBackStack()
        }

        renderHubConfig(Stage2Repository.battleConfig.value)
        setPhase(CodeBattlePhase.HUB)

        viewLifecycleOwner.lifecycleScope.launch {
            val cfg = Stage2Repository.syncCodeBattleConfig()
            if (_binding != null && isAdded) {
                renderHubConfig(cfg)
            }
        }
    }

    private fun selectDifficulty(key: String) {
        selectedDiffKey = key
        renderHubConfig(Stage2Repository.battleConfig.value)
    }

    private fun renderHubConfig(cfg: CodeBattleConfig) {
        val b = _binding ?: return
        ThemeManager.applySelectableTab(b.btnDiffEasy, selectedDiffKey == "Easy")
        ThemeManager.applySelectableTab(b.btnDiffNormal, selectedDiffKey == "Medium")
        ThemeManager.applySelectableTab(b.btnDiffHard, selectedDiffKey == "Hard")

        val chosen: CodeBattleDifficultyConfig? = cfg.difficulties.find { it.key == selectedDiffKey }
            ?: cfg.difficulties.firstOrNull()
        if (chosen != null) {
            b.tvHubDuration.text = formatMmSs(chosen.durationSeconds)
            b.tvHubWinXp.text = "+${chosen.xpWin} XP"
        }

        if (cfg.stats.played > 0) {
            b.battleStatsRow.visibility = View.VISIBLE
            b.tvStatsWins.text = "Wins: ${cfg.stats.wins}"
            b.tvStatsLosses.text = "Losses: ${cfg.stats.losses}"
            b.tvStatsPlayed.text = "Played: ${cfg.stats.played}"
        } else {
            b.battleStatsRow.visibility = View.GONE
        }
    }

    private fun setPhase(next: CodeBattlePhase) {
        phase = next
        val b = _binding ?: return
        b.battleHubSection.visibility = if (next == CodeBattlePhase.HUB) View.VISIBLE else View.GONE
        b.battleSearchingSection.visibility = if (next == CodeBattlePhase.SEARCHING) View.VISIBLE else View.GONE
        b.battleMatchedSection.visibility = if (next == CodeBattlePhase.MATCHED) View.VISIBLE else View.GONE
        b.battleActiveSection.visibility = if (next == CodeBattlePhase.ACTIVE) View.VISIBLE else View.GONE
        b.battleResultSection.visibility = if (next == CodeBattlePhase.RESULT) View.VISIBLE else View.GONE
        // NEVER display premature timer before ACTIVE phase!
        b.tvBattleTimer.visibility = if (next == CodeBattlePhase.ACTIVE) View.VISIBLE else View.GONE
        forfeitBackCallback.isEnabled =
            next == CodeBattlePhase.ACTIVE || next == CodeBattlePhase.SEARCHING || next == CodeBattlePhase.MATCHED
        b.scrollCodeBattle.scrollTo(0, 0)
    }

    private fun startMatchmaking() {
        searchJob?.cancel()
        matchCountdownJob?.cancel()
        timerJob?.cancel()
        setPhase(CodeBattlePhase.SEARCHING)

        val chosenLabel = when (selectedDiffKey) {
            "Medium" -> "Normal"
            "Hard" -> "Hard"
            else -> "Easy"
        }
        binding.tvSearchingTitle.text = "Finding opponent..."
        binding.tvSearchingMeta.text = "$chosenLabel  00:00"
        startRadarPulse()

        searchJob = viewLifecycleOwner.lifecycleScope.launch {
            var secs = 0
            val matchDeferred = launch {
                delay(1600L)
            }
            val tickJob = launch {
                while (secs < 10) {
                    _binding?.tvSearchingMeta?.text = "$chosenLabel  ${formatMmSs(secs)}"
                    delay(1000L)
                    secs++
                }
            }
            val match = Stage2Repository.startCodeBattle(selectedDiffKey)
            matchDeferred.join()
            tickJob.cancel()
            stopRadarPulse()
            if (_binding == null || !isAdded || phase != CodeBattlePhase.SEARCHING) return@launch
            currentMatch = match
            showMatchedIntro(match)
        }
    }

    private fun cancelMatchmaking() {
        searchJob?.cancel()
        matchCountdownJob?.cancel()
        timerJob?.cancel()
        stopRadarPulse()
        currentMatch = null
        setPhase(CodeBattlePhase.HUB)
    }

    private fun showMatchedIntro(match: CodeBattleMatch) {
        setPhase(CodeBattlePhase.MATCHED)
        val b = _binding ?: return
        b.tvMatchedOpponent.text = match.opponentName
        b.tvMatchedBotTag.visibility = if (match.isBot) View.VISIBLE else View.GONE
        b.tvMatchedProblem.text = match.problem.title
        b.tvMatchedDuration.text = "Duration ${formatMmSs(match.durationSeconds)}"

        matchCountdownJob?.cancel()
        matchCountdownJob = viewLifecycleOwner.lifecycleScope.launch {
            for (c in 3 downTo 1) {
                _binding?.tvMatchCountdown?.text = "Starting in $c..."
                delay(800L)
            }
            if (_binding == null || !isAdded || phase != CodeBattlePhase.MATCHED) return@launch
            enterActiveDuel(match)
        }
    }

    private fun enterActiveDuel(match: CodeBattleMatch) {
        // Re-anchor local match start/expiry to moment duel actually begins (avoid losing intro seconds)
        val freshMatch = if (match.matchId.startsWith("local-cb-")) {
            val now = System.currentTimeMillis()
            match.copy(startedAtMs = now, expiresAtMs = now + match.durationSeconds * 1000L)
        } else match
        currentMatch = freshMatch

        setPhase(CodeBattlePhase.ACTIVE)
        val b = _binding ?: return
        val p = freshMatch.problem

        b.tvActiveUserProgress.text = "0 / ${p.sampleCount} tests"
        b.tvActiveOppName.text = freshMatch.opponentName
        b.tvActiveBotTag.visibility = if (freshMatch.isBot) View.VISIBLE else View.GONE
        b.tvActiveOppStatus.text = "Thinking..."

        b.tvProblemTitle.text = p.title
        b.tvProblemDiffPill.text = when (p.difficulty) {
            "Medium" -> "Normal"
            else -> p.difficulty
        }
        b.tvProblemDesc.text = p.description

        val ex1 = p.examples.firstOrNull()
        b.tvProblemExample1.text = if (ex1 != null) {
            buildString {
                append("Input: ${ex1.input}\nOutput: ${ex1.output}")
                if (!ex1.explanation.isNullOrBlank()) append("\nWhy: ${ex1.explanation}")
            }
        } else "See constraints below."

        if (p.helperDefinitions.isNotBlank()) {
            b.helperDefContainer.visibility = View.VISIBLE
            b.tvProblemHelperDef.text = p.helperDefinitions
        } else {
            b.helperDefContainer.visibility = View.GONE
        }

        val extras = buildString {
            p.examples.drop(1).forEachIndexed { idx, ex ->
                append("Example ${idx + 2}: Input ${ex.input} -> Output ${ex.output}\n")
            }
            if (p.constraints.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("Constraints:\n")
                p.constraints.forEach { append("• $it\n") }
            }
        }.trim()
        moreExamplesOpen = false
        b.tvMoreExamplesBody.visibility = View.GONE
        if (extras.isBlank()) {
            b.btnToggleMoreExamples.visibility = View.GONE
        } else {
            b.btnToggleMoreExamples.visibility = View.VISIBLE
            b.btnToggleMoreExamples.text = "More Examples & Constraints  ▾"
            b.tvMoreExamplesBody.text = extras
        }

        b.etBattleCode.setText(p.starterCode)
        b.etBattleCode.setSelection(b.etBattleCode.text.length)
        highlighter?.highlightNow()
        b.sampleTestFeedbackCard.visibility = View.GONE

        startAuthoritativeTimer(freshMatch)
    }

    private fun startAuthoritativeTimer(match: CodeBattleMatch) {
        timerJob?.cancel()
        val accent = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        timerJob = viewLifecycleOwner.lifecycleScope.launch {
            while (phase == CodeBattlePhase.ACTIVE) {
                val serverNow = System.currentTimeMillis() + match.serverOffsetMs
                val remainingMs = (match.expiresAtMs - serverNow).coerceAtLeast(0L)
                val remainingSecs = (remainingMs / 1000L).toInt()
                val elapsedSecs = ((serverNow - match.startedAtMs) / 1000L).toInt().coerceAtLeast(0)

                val b = _binding ?: break
                b.tvBattleTimer.text = formatMmSs(remainingSecs)
                b.tvBattleTimer.setTextColor(
                    when {
                        remainingSecs <= 30 -> coral
                        remainingSecs <= 60 -> amber
                        else -> accent
                    }
                )

                // Deterministic honest bot progress curve
                val totalCases = match.problem.sampleCount + match.problem.hiddenCount
                val botFrac = (elapsedSecs.toFloat() / match.botSolveTimeSecs.coerceAtLeast(1)).coerceIn(0f, 1f)
                val oppLabel = when {
                    botFrac < 0.25f -> "Thinking..."
                    botFrac < 0.55f -> "Coding..."
                    botFrac < 1f -> {
                        val est = (match.botTestsPassed * botFrac).toInt().coerceAtMost(totalCases)
                        "$est / $totalCases passed"
                    }
                    else -> "Submitted"
                }
                b.tvActiveOppStatus.text = oppLabel

                if (remainingMs <= 0L) {
                    handleTimeExpired(match)
                    break
                }
                delay(1000L)
            }
        }
    }

    private fun handleTimeExpired(match: CodeBattleMatch) {
        if (phase != CodeBattlePhase.ACTIVE || isEvaluating) return
        submittedCodeSnapshot = _binding?.etBattleCode?.text?.toString().orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.evalCodeBattle(match, submittedCodeSnapshot, isFinal = true)
            if (_binding == null || !isAdded) return@launch
            showResultScreen(match, res.copy(outcome = CodeBattleOutcome.TIME_UP))
        }
    }

    private fun evaluateBattle(isFinal: Boolean) {
        val match = currentMatch ?: return
        val b = _binding ?: return
        val code = b.etBattleCode.text?.toString().orEmpty()
        if (code.isBlank()) {
            GlassToast.show(requireContext(), "Write your Python solution first.")
            return
        }

        isEvaluating = true
        submittedCodeSnapshot = code
        b.btnRunBattleTests.isEnabled = false
        b.btnSubmitBattle.isEnabled = false
        if (isFinal) {
            b.pbSubmitBattle.visibility = View.VISIBLE
            b.tvSubmitBattleLabel.text = "Evaluating..."
        } else {
            b.pbRunTests.visibility = View.VISIBLE
            b.tvRunTestsLabel.text = "Running..."
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.evalCodeBattle(match, code, isFinal = isFinal)
            if (_binding == null || !isAdded) return@launch
            isEvaluating = false
            binding.btnRunBattleTests.isEnabled = true
            binding.btnSubmitBattle.isEnabled = true
            binding.pbRunTests.visibility = View.GONE
            binding.pbSubmitBattle.visibility = View.GONE
            binding.tvRunTestsLabel.text = "Run Tests"
            binding.tvSubmitBattleLabel.text = "Submit"

            if (isFinal && res.isFinal && res.outcome != null) {
                timerJob?.cancel()
                showResultScreen(match, res)
            } else {
                renderInlineSampleFeedback(res)
            }
        }
    }

    private fun renderInlineSampleFeedback(res: CodeBattleEvalResult) {
        val b = _binding ?: return
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        b.tvActiveUserProgress.text = "${res.passedCount} / ${res.totalCount} tests"
        b.sampleTestFeedbackCard.visibility = View.VISIBLE
        b.sampleTestRowsContainer.removeAllViews()

        if (res.errorType != null) {
            val title = buildString {
                append(res.errorType)
                if (res.lineNumber != null) append(" • Line ${res.lineNumber}")
            }
            b.tvSampleFeedbackTitle.text = title
            b.tvSampleFeedbackTitle.setTextColor(coral)
            b.sampleTestRowsContainer.addView(TextView(ctx).apply {
                text = res.feedback
                textSize = 12.5f
                setTextColor(Color.parseColor("#CBD5E1"))
                setLineSpacing(2f * d, 1f)
            })
        } else {
            val allPass = res.passedCount == res.totalCount && res.totalCount > 0
            b.tvSampleFeedbackTitle.text = "${res.passedCount} / ${res.totalCount} sample tests passed"
            b.tvSampleFeedbackTitle.setTextColor(if (allPass) green else amber)
            res.tests.forEach { tc ->
                b.sampleTestRowsContainer.addView(createTestRowView(ctx, tc))
            }
        }
        b.scrollCodeBattle.post {
            _binding?.scrollCodeBattle?.smoothScrollTo(0, b.sampleTestFeedbackCard.bottom)
        }
    }

    private fun showResultScreen(match: CodeBattleMatch, res: CodeBattleEvalResult) {
        timerJob?.cancel()
        setPhase(CodeBattlePhase.RESULT)
        val b = _binding ?: return
        val ctx = requireContext()
        val outcome = res.outcome ?: CodeBattleOutcome.DEFEAT

        val (title, colorHex) = when (outcome) {
            CodeBattleOutcome.VICTORY -> "Victory!" to "#22C55E"
            CodeBattleOutcome.DRAW -> "Draw" to "#F59E0B"
            CodeBattleOutcome.TIME_UP -> "Time's Up" to "#F59E0B"
            CodeBattleOutcome.FORFEIT -> "Forfeit" to "#EF4444"
            CodeBattleOutcome.DEFEAT -> "Defeat" to "#EF4444"
        }
        val color = Color.parseColor(colorHex)
        if (outcome == CodeBattleOutcome.VICTORY) {
            Haptics.confirm(b.battleResultSection)
            ConfettiBurstView.trigger(b.tvOutcomeTitle)
        }

        b.tvOutcomeTitle.text = title
        b.tvOutcomeTitle.setTextColor(color)
        b.tvOutcomeXpPill.text = if (res.xpAwarded > 0) "+${res.xpAwarded} XP" else "0 XP"
        b.tvOutcomeXpPill.setTextColor(color)
        b.tvOutcomeReason.text = res.feedback

        val totalCases = (res.totalCount).coerceAtLeast(match.problem.sampleCount + match.problem.hiddenCount)
        b.tvResUserTests.text = "${res.passedCount} / $totalCases tests"
        b.tvResUserTime.text = "Time: ${res.solveTimeSecs?.let { formatMmSs(it) } ?: "—"}"
        b.tvResUserStatus.text = res.statusLabel
        b.tvResUserStatus.setTextColor(if (res.passedCount == totalCases && totalCases > 0) Color.parseColor("#22C55E") else Color.parseColor("#F87171"))

        b.tvResOppLabel.text = if (match.isBot) "${match.opponentName} (Bot)" else match.opponentName
        b.tvResOppTests.text = "${res.botTestsPassed} / $totalCases tests"
        b.tvResOppTime.text = "Time: ${formatMmSs(res.botSolveTimeSecs)}"
        b.tvResOppStatus.text = if (res.botTestsPassed >= totalCases) "Accepted" else "Partial"

        b.resultTestRowsContainer.removeAllViews()
        if (res.tests.isEmpty()) {
            b.resultTestRowsContainer.addView(TextView(ctx).apply {
                text = "No test cases evaluated."
                textSize = 12.5f
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
            })
        } else {
            res.tests.forEach { tc ->
                b.resultTestRowsContainer.addView(createTestRowView(ctx, tc))
            }
        }

        submittedPreviewOpen = false
        b.tvSubmittedCodePreview.visibility = View.GONE
        b.btnToggleSubmittedCode.text = "View Your Code  ▾"
        b.tvSubmittedCodePreview.text = submittedCodeSnapshot.ifBlank { "# (empty)" }
    }

    private fun createTestRowView(ctx: android.content.Context, tc: com.edusync.core.model.CodeBattleTestResult): View {
        val d = resources.displayMetrics.density
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#F87171")
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1220"))
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
            addView(TextView(ctx).apply {
                text = if (tc.isHidden) {
                    "Hidden Case #${tc.index} — ${if (tc.passed) "Passed ✓" else "Failed ✗"}"
                } else {
                    "Sample #${tc.index} — ${if (tc.passed) "Passed ✓" else "Failed ✗"}"
                }
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (tc.passed) green else coral)
            })
            if (!tc.isHidden) {
                addView(TextView(ctx).apply {
                    text = "Input: ${tc.input}\nExpected: ${tc.expected}\nYour Output: ${tc.actual}"
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setLineSpacing(2f * d, 1f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (4 * d).toInt() }
                })
            }
        }
    }

    private fun buildQuickKeys() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        binding.battleQuickKeysRow.removeAllViews()
        quickKeys.forEach { (insert, label) ->
            binding.battleQuickKeysRow.addView(TextView(ctx).apply {
                text = label
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(onSurface)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                isClickable = true
                isFocusable = true
                gravity = Gravity.CENTER
                setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (34 * d).toInt()
                ).apply { marginEnd = (7 * d).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    val et = _binding?.etBattleCode ?: return@setOnClickListener
                    val s = et.selectionStart.coerceAtLeast(0)
                    val e = et.selectionEnd.coerceAtLeast(0)
                    et.text?.replace(minOf(s, e), maxOf(s, e), insert)
                    et.setSelection((minOf(s, e) + insert.length).coerceIn(0, et.text?.length ?: 0))
                    et.requestFocus()
                }
            })
        }
    }

    private fun startRadarPulse() {
        val pulse = _binding?.viewRadarPulse ?: return
        pulse.animate().cancel()
        fun loop() {
            val v = _binding?.viewRadarPulse ?: return
            if (phase != CodeBattlePhase.SEARCHING) return
            v.scaleX = 0.85f
            v.scaleY = 0.85f
            v.alpha = 0.9f
            v.animate()
                .scaleX(1.38f)
                .scaleY(1.38f)
                .alpha(0f)
                .setDuration(1100L)
                .withEndAction { loop() }
                .start()
        }
        loop()
    }

    private fun stopRadarPulse() {
        _binding?.viewRadarPulse?.animate()?.cancel()
    }

    private fun resetToHub() {
        timerJob?.cancel()
        currentMatch = null
        submittedCodeSnapshot = ""
        renderHubConfig(Stage2Repository.battleConfig.value)
        setPhase(CodeBattlePhase.HUB)
    }

    private fun showResetCodeConfirmDialog() {
        showConfirmDialog(
            title = "Reset starter code?",
            message = "Your current edits will be replaced with the starter template.",
            negative = "Cancel",
            positive = "Reset"
        ) {
            val starter = currentMatch?.problem?.starterCode.orEmpty()
            binding.etBattleCode.setText(starter)
            binding.etBattleCode.setSelection(starter.length)
            binding.sampleTestFeedbackCard.visibility = View.GONE
        }
    }

    private fun showForfeitConfirmDialog() {
        val match = currentMatch ?: return
        showConfirmDialog(
            title = "Leave active battle?",
            message = "Leaving now counts as a forfeit.",
            negative = "Stay",
            positive = "Forfeit"
        ) {
            timerJob?.cancel()
            viewLifecycleOwner.lifecycleScope.launch {
                Stage2Repository.forfeitCodeBattle(match)
                if (_binding != null && isAdded) {
                    parentFragmentManager.popBackStack()
                }
            }
        }
    }

    private fun showConfirmDialog(
        title: String,
        message: String,
        negative: String,
        positive: String,
        onConfirm: () -> Unit
    ) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCanceledOnTouchOutside(true)
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((22 * d).toInt(), (20 * d).toInt(), (22 * d).toInt(), (20 * d).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = title
            textSize = 17.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        card.addView(TextView(ctx).apply {
            text = message
            textSize = 13f
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (18 * d).toInt() }
        }
        row.addView(TextView(ctx).apply {
            text = negative
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setPadding((16 * d).toInt(), (9 * d).toInt(), (16 * d).toInt(), (9 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = positive
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((18 * d).toInt(), (9 * d).toInt(), (18 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (10 * d).toInt() }
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        })
        card.addView(row)
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout((resources.displayMetrics.widthPixels - (40 * d).toInt()).coerceAtLeast((260 * d).toInt()), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dialog.show()
    }

    private fun formatMmSs(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    override fun onDestroyView() {
        searchJob?.cancel()
        matchCountdownJob?.cancel()
        timerJob?.cancel()
        stopRadarPulse()
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroyView()
        _binding = null
    }
}
