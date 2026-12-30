package com.edusync.feature.stage2.bughunter

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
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
import com.edusync.core.model.BugHunterTestResult
import com.edusync.core.model.BugHunterTicket
import com.edusync.core.model.BugHunterVerifyResult
import com.edusync.core.model.BugHunterVerifyStatus
import com.edusync.core.model.UserRole
import com.edusync.feature.stage2.databinding.FragmentBugHunterBinding
import com.edusync.feature.stage2.databinding.ItemBugTicketBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Bug Hunter Hub -> Dedicated Debugging Workspace flow.
 *
 * - Hub: All | Easy | Normal | Hard filter (`Normal` -> backend `Medium`), clean ticket cards
 *   (no `(Easy)` suffix), `+ AI New Bug` trigger, mutually exclusive Loading/Empty/Error/Success.
 * - Workspace: Compact Bug Ticket card, upgraded syntax-highlighted editor with line numbers &
 *   quick-insert keys, top-bar Hint & Reset icons, single primary `Verify Fix` CTA, and
 *   explicit IDLE | VERIFYING | PASSED | FAILED | ERROR diagnostics.
 */
class BugHunterFragment : Fragment() {

    private var _binding: FragmentBugHunterBinding? = null
    private val binding get() = _binding!!

    private var inWorkspace = false
    private var selectedFilter = "All" // "All" | "Easy" | "Medium" | "Hard"
    private var activeTicket: BugHunterTicket? = null
    private var hubScrollY = 0
    private var isVerifying = false
    private var isAiBusy = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var diffExpanded = false
    private var suppressDraftSave = false
    private var highlighter: PythonSyntaxHighlighter? = null

    private val quickKeys = listOf(
        "    " to "Tab",
        ">" to ">",
        "<" to "<",
        ">=" to ">=",
        "<=" to "<=",
        "==" to "==",
        "!=" to "!=",
        "=" to "=",
        ":" to ":",
        "(" to "(",
        ")" to ")",
        "[0]" to "[0]",
        "return " to "return"
    )

    private val workspaceBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (inWorkspace) {
                returnToHub()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBugHunterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackBug,
            minBottomDp = 164
        )
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, workspaceBackCallback)

        binding.bugHubEmptyState.configure(
            badge = "",
            title = "No bug tickets found",
            subtitle = "Switch difficulty filter or tap + AI New Bug."
        )

        highlighter = PythonSyntaxHighlighter(binding.etBugCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvBugLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvBugLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etBugCode.addTextChangedListener(it) }

        binding.etBugCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeTicket?.let { Stage2Repository.saveBugDraft(it.bugId, s.toString()) }
            }
        })

        buildQuickKeys()

        binding.filterAll.setOnClickListener { setFilter("All") }
        binding.filterEasy.setOnClickListener { setFilter("Easy") }
        binding.filterNormal.setOnClickListener { setFilter("Medium") }
        binding.filterHard.setOnClickListener { setFilter("Hard") }

        binding.btnRetryBugHub.setOnClickListener {
            loadTickets(forceSkeleton = true)
        }
        binding.btnHubAiNewBug.setOnClickListener {
            generateAiBug(fromWorkspace = false)
        }

        binding.btnBugReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnBugHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeTicket?.let { showHintDialog(it) }
        }
        binding.btnBugVerify.setOnClickListener {
            if (!isVerifying && activeTicket != null) {
                verifyCurrentFix()
            }
        }
        binding.btnBugEfficiency.setOnClickListener {
            if (!isAiBusy) analyzeEfficiency()
        }
        binding.btnToggleBugDiff.setOnClickListener {
            diffExpanded = !diffExpanded
            binding.tvBugDiffBody.visibility = if (diffExpanded) View.VISIBLE else View.GONE
            binding.btnToggleBugDiff.text = if (diffExpanded) "Diff Summary  ▴" else "Diff Summary  ▾"
        }

        showHubChrome()

        val hasCached = Stage2Repository.bugTickets.value.isNotEmpty()
        if (hasCached) {
            renderHub(Stage2Repository.bugTickets.value)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.bugTickets.collect { tickets ->
                    if (!inWorkspace && (!isInitialLoadInFlight || tickets.isNotEmpty())) {
                        renderHub(tickets)
                    }
                }
            }
        }

        loadTickets(forceSkeleton = !hasCached)
    }

    private fun setFilter(key: String) {
        selectedFilter = key
        renderHub(Stage2Repository.bugTickets.value)
    }

    private fun loadTickets(forceSkeleton: Boolean) {
        if (!isAdded || _binding == null) return
        if (forceSkeleton && Stage2Repository.bugTickets.value.isEmpty()) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.bugHubSkeleton.root,
                emptyView = binding.bugHubEmptyState,
                errorView = binding.bugHubErrorCard,
                contentView = binding.bugTicketsContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncBugTickets()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (!inWorkspace) renderHub(list)
            }.onFailure {
                hasLoadError = Stage2Repository.bugTickets.value.isEmpty()
                if (!inWorkspace) renderHub(Stage2Repository.bugTickets.value)
            }
        }
    }

    private fun renderHub(allTickets: List<BugHunterTicket>) {
        val b = _binding ?: return
        val ctx = context ?: return

        ThemeManager.applySelectableTab(b.filterAll, selectedFilter == "All")
        ThemeManager.applySelectableTab(b.filterEasy, selectedFilter == "Easy")
        ThemeManager.applySelectableTab(b.filterNormal, selectedFilter == "Medium")
        ThemeManager.applySelectableTab(b.filterHard, selectedFilter == "Hard")

        val filtered = if (selectedFilter == "All") {
            allTickets
        } else {
            allTickets.filter { it.difficulty.equals(selectedFilter, ignoreCase = true) }
        }

        val state = when {
            isInitialLoadInFlight && allTickets.isEmpty() -> ScreenUiState.Loading
            hasLoadError && allTickets.isEmpty() -> ScreenUiState.Error("Couldn't load bug tickets.")
            filtered.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(filtered)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.bugHubSkeleton.root,
            emptyView = b.bugHubEmptyState,
            errorView = b.bugHubErrorCard,
            contentView = b.bugTicketsContainer
        )
        if (state !is ScreenUiState.Success) return

        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val container = b.bugTicketsContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        filtered.forEach { ticket ->
            val card = ItemBugTicketBinding.inflate(inflater, container, false)
            card.tvTicketDiffBadgeText(ticket.difficulty)
            card.tvTicketXpPill.text = "+${ticket.xpReward} XP"
            card.tvTicketTitle.text = stripDifficultySuffix(ticket.title)

            if (ticket.isSolved) {
                card.tvTicketStatusPill.text = "Fixed ✓"
                card.tvTicketStatusPill.setTextColor(green)
                card.tvTicketStatusPill.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(greenTint)
                }
            } else {
                card.tvTicketStatusPill.text = "Debug  ›"
                card.tvTicketStatusPill.setTextColor(accent)
                card.tvTicketStatusPill.setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            }

            card.root.setOnClickListener {
                Haptics.nav(it, dragging = false)
                hubScrollY = b.scrollBugHunter.scrollY
                openWorkspace(ticket)
            }
            container.addView(card.root)
        }
        container.post {
            if (_binding != null && isAdded) {
                ThemeManager.applyAppearanceToTree(container)
                GlassRimHelper.applyToTree(container)
            }
        }
    }

    private fun ItemBugTicketBinding.tvTicketDiffBadgeText(diffKey: String) {
        val label = displayDifficulty(diffKey)
        tvTicketDiffPill.text = label
    }

    private fun openWorkspace(ticket: BugHunterTicket) {
        inWorkspace = true
        activeTicket = ticket
        workspaceBackCallback.isEnabled = true

        val b = _binding ?: return
        b.bugHubSection.visibility = View.GONE
        b.bugWorkspaceSection.visibility = View.VISIBLE
        b.btnBugReset.visibility = View.VISIBLE
        b.btnBugHint.visibility = View.VISIBLE

        b.tvBugDiffBadge.text = displayDifficulty(ticket.difficulty)
        b.tvBugTitle.text = stripDifficultySuffix(ticket.title)
        b.tvBugDesc.text = ticket.description
        b.tvBugSampleStrip.text = "Input: ${ticket.sampleInput}  →  Expected: ${ticket.expectedOutput}"

        val initialCode = Stage2Repository.getBugDraft(ticket.bugId) ?: ticket.buggyCode
        suppressDraftSave = true
        b.etBugCode.setText(initialCode)
        b.etBugCode.setSelection(b.etBugCode.text.length)
        suppressDraftSave = false
        highlighter?.highlightNow()

        applyIdleDiagnostics()
        b.scrollBugHunter.scrollTo(0, 0)
    }

    private fun returnToHub() {
        inWorkspace = false
        activeTicket = null
        workspaceBackCallback.isEnabled = false
        showHubChrome()
        renderHub(Stage2Repository.bugTickets.value)
        val restoreY = hubScrollY
        _binding?.scrollBugHunter?.post {
            _binding?.scrollBugHunter?.scrollTo(0, restoreY)
        }
    }

    private fun showHubChrome() {
        val b = _binding ?: return
        b.bugHubSection.visibility = View.VISIBLE
        b.bugWorkspaceSection.visibility = View.GONE
        b.btnBugReset.visibility = View.GONE
        b.btnBugHint.visibility = View.GONE
    }

    private fun applyIdleDiagnostics() {
        val b = _binding ?: return
        b.tvBugIdleCue.visibility = View.VISIBLE
        b.bugResultCard.visibility = View.GONE
        b.pbBugVerify.visibility = View.GONE
        b.tvBugVerifyLabel.text = "Verify Fix"
        b.btnBugVerify.isEnabled = true
        b.btnBugVerify.alpha = 1f
        b.btnBugEfficiency.visibility = View.GONE
        b.tvBugEfficiencyOutput.visibility = View.GONE
        b.btnToggleBugDiff.visibility = View.GONE
        b.tvBugDiffBody.visibility = View.GONE
        diffExpanded = false
    }

    private fun verifyCurrentFix() {
        val ticket = activeTicket ?: return
        val b = _binding ?: return
        val code = b.etBugCode.text?.toString().orEmpty()
        isVerifying = true
        b.btnBugVerify.isEnabled = false
        b.btnBugVerify.alpha = 0.72f
        b.pbBugVerify.visibility = View.VISIBLE
        b.tvBugVerifyLabel.text = "Running test cases..."
        b.tvBugIdleCue.visibility = View.GONE
        b.bugResultCard.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.verifyBugFix(ticket.bugId, code)
            if (_binding == null || !isAdded) return@launch
            isVerifying = false
            binding.btnBugVerify.isEnabled = true
            binding.btnBugVerify.alpha = 1f
            binding.pbBugVerify.visibility = View.GONE
            binding.tvBugVerifyLabel.text = "Verify Fix"
            renderDiagnosticsResult(ticket, code, res)
        }
    }

    private fun renderDiagnosticsResult(ticket: BugHunterTicket, currentCode: String, res: BugHunterVerifyResult) {
        val b = _binding ?: return
        val ctx = requireContext()
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        b.tvBugIdleCue.visibility = View.GONE
        b.bugResultCard.visibility = View.VISIBLE
        b.bugTestRowsContainer.removeAllViews()
        b.tvBugEfficiencyOutput.visibility = View.GONE

        when (res.status) {
            BugHunterVerifyStatus.PASSED -> {
                Haptics.confirm(b.bugResultCard)
                ConfettiBurstView.trigger(b.btnBugVerify)
                b.tvBugResultTitle.text = "Bug Fixed!"
                b.tvBugResultTitle.setTextColor(green)
                b.tvBugResultXpPill.visibility = View.VISIBLE
                b.tvBugResultXpPill.text = if (res.xpAwarded > 0) "+${res.xpAwarded} XP earned" else "Already solved"
                b.tvBugResultXpPill.setTextColor(green)
                b.tvBugResultFeedback.text = if (res.xpAwarded > 0) {
                    "All ${res.totalCount} test cases passed including edge cases."
                } else {
                    "All tests passed again • Replay (no duplicate XP)."
                }
                res.tests.forEach { tc -> b.bugTestRowsContainer.addView(createTestRow(ctx, tc)) }

                b.btnBugEfficiency.visibility = View.VISIBLE
                b.tvBugEfficiencyLabel.text = "AI Efficiency Review"
                val diffText = buildCompactDiff(ticket.buggyCode, currentCode)
                if (diffText.isNotBlank()) {
                    b.btnToggleBugDiff.visibility = View.VISIBLE
                    b.tvBugDiffBody.text = diffText
                } else {
                    b.btnToggleBugDiff.visibility = View.GONE
                }

                b.btnBugResultSecondary.visibility = View.VISIBLE
                b.btnBugResultSecondary.text = "Back to Hub"
                b.btnBugResultSecondary.setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    returnToHub()
                }
                b.btnBugResultPrimary.visibility = View.VISIBLE
                b.btnBugResultPrimary.text = "Next Bug"
                b.btnBugResultPrimary.setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    val all = Stage2Repository.bugTickets.value
                    val next = all.firstOrNull { !it.isSolved && it.bugId != ticket.bugId }
                        ?: all.firstOrNull { it.bugId != ticket.bugId }
                    if (next != null) {
                        openWorkspace(next)
                    } else {
                        returnToHub()
                    }
                }
            }

            BugHunterVerifyStatus.FAILED -> {
                b.tvBugResultTitle.text = "Some Tests Failed (${res.passedCount} / ${res.totalCount} Passed)"
                b.tvBugResultTitle.setTextColor(amber)
                b.tvBugResultXpPill.visibility = View.GONE
                b.tvBugResultFeedback.text = res.feedback
                res.tests.forEach { tc -> b.bugTestRowsContainer.addView(createTestRow(ctx, tc)) }

                b.btnBugEfficiency.visibility = View.GONE
                b.btnToggleBugDiff.visibility = View.GONE
                b.btnBugResultSecondary.visibility = View.GONE
                b.btnBugResultPrimary.visibility = View.VISIBLE
                b.btnBugResultPrimary.text = "Keep Debugging"
                b.btnBugResultPrimary.setOnClickListener {
                    b.etBugCode.requestFocus()
                }
            }

            else -> {
                val label = buildString {
                    append(res.errorType ?: "Execution Error")
                    if (res.lineNumber != null) append(" • Line ${res.lineNumber}")
                }
                b.tvBugResultTitle.text = label
                b.tvBugResultTitle.setTextColor(coral)
                b.tvBugResultXpPill.visibility = View.GONE
                b.tvBugResultFeedback.text = res.feedback
                b.btnBugEfficiency.visibility = View.GONE
                b.btnToggleBugDiff.visibility = View.GONE
                b.btnBugResultSecondary.visibility = View.GONE
                b.btnBugResultPrimary.visibility = View.VISIBLE
                b.btnBugResultPrimary.text = "Keep Debugging"
                b.btnBugResultPrimary.setOnClickListener {
                    b.etBugCode.requestFocus()
                }
            }
        }

        b.scrollBugHunter.post {
            _binding?.scrollBugHunter?.smoothScrollTo(0, b.bugResultCard.bottom)
        }
    }

    private fun createTestRow(ctx: android.content.Context, tc: BugHunterTestResult): View {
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
                    "${tc.label} — ${if (tc.passed) "Passed ✓" else "Failed ✗"}"
                } else {
                    "${tc.label} — ${if (tc.passed) "Passed ✓" else "Failed ✗"}"
                }
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (tc.passed) green else coral)
            })
            if (!tc.isHidden) {
                addView(TextView(ctx).apply {
                    text = "Input: ${tc.input}\nExpected: ${tc.expected}   Your Output: ${tc.actual}"
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setLineSpacing(2f * d, 1f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (3 * d).toInt() }
                })
            }
        }
    }

    private fun analyzeEfficiency() {
        val code = _binding?.etBugCode?.text?.toString().orEmpty()
        val accent = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        isAiBusy = true
        binding.pbBugEfficiency.visibility = View.VISIBLE
        binding.tvBugEfficiencyLabel.text = "Analyzing..."
        binding.btnBugEfficiency.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            val res = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest(
                        "stage-2",
                        AiFeature.CODE_REVIEW,
                        UserRole.STUDENT,
                        "Analyze Time & Space Big-O complexity and give 1 short improvement tip for this passing Python fix:\n$code"
                    )
                )
            }
            if (_binding == null || !isAdded) return@launch
            isAiBusy = false
            binding.pbBugEfficiency.visibility = View.GONE
            binding.tvBugEfficiencyLabel.text = "AI Efficiency Review"
            binding.btnBugEfficiency.isEnabled = true
            binding.tvBugEfficiencyOutput.visibility = View.VISIBLE
            res.onSuccess { reply ->
                binding.tvBugEfficiencyOutput.text = MarkdownFormatter.format(reply.message, accent)
            }.onFailure { err ->
                binding.tvBugEfficiencyOutput.text = "Efficiency review unavailable: ${err.message ?: "try again"}"
            }
        }
    }

    private fun generateAiBug(fromWorkspace: Boolean) {
        if (isAiBusy) return
        val diff = if (selectedFilter == "All") "Easy" else selectedFilter
        isAiBusy = true
        binding.pbHubAiBug.visibility = View.VISIBLE
        binding.tvHubAiNewBugLabel.text = "Generating ${displayDifficulty(diff)} bug..."
        binding.btnHubAiNewBug.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            val res = runCatching {
                AiServiceLocator.gateway.generate(
                    AiRequest(
                        "stage-2",
                        AiFeature.CODE_REVIEW,
                        UserRole.STUDENT,
                        "Suggest a short ${displayDifficulty(diff)} Python debugging challenge idea with buggy function and expected output."
                    )
                )
            }
            if (_binding == null || !isAdded) return@launch
            isAiBusy = false
            binding.pbHubAiBug.visibility = View.GONE
            binding.tvHubAiNewBugLabel.text = "+ AI New Bug"
            binding.btnHubAiNewBug.isEnabled = true
            res.onSuccess { reply ->
                showSimpleInfoDialog("AI Bug Challenge (${displayDifficulty(diff)})", reply.message)
            }.onFailure { err ->
                GlassToast.show(requireContext(), err.message?.take(80) ?: "AI generator unavailable")
            }
            if (fromWorkspace) returnToHub()
        }
    }

    private fun buildCompactDiff(original: String, updated: String): String {
        val oldLines = original.trimEnd().lines()
        val newLines = updated.trimEnd().lines()
        val max = maxOf(oldLines.size, newLines.size)
        val out = StringBuilder()
        for (i in 0 until max) {
            val o = oldLines.getOrNull(i)
            val n = newLines.getOrNull(i)
            if (o != n) {
                if (o != null) out.append("- L${i + 1}: ").append(o).append('\n')
                if (n != null) out.append("+ L${i + 1}: ").append(n).append('\n')
            }
        }
        return out.toString().trim()
    }

    private fun buildQuickKeys() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        binding.bugQuickKeysRow.removeAllViews()
        quickKeys.forEach { (insert, label) ->
            binding.bugQuickKeysRow.addView(TextView(ctx).apply {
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
                    val et = _binding?.etBugCode ?: return@setOnClickListener
                    val s = et.selectionStart.coerceAtLeast(0)
                    val e = et.selectionEnd.coerceAtLeast(0)
                    et.text?.replace(minOf(s, e), maxOf(s, e), insert)
                    et.setSelection((minOf(s, e) + insert.length).coerceIn(0, et.text?.length ?: 0))
                    et.requestFocus()
                }
            })
        }
    }

    private fun showHintDialog(ticket: BugHunterTicket) {
        val body = if (ticket.hints.isEmpty()) "Trace line ${ticket.bugLine} step by step."
        else ticket.hints.joinToString("\n\n") { "• $it" }
        showSimpleInfoDialog("Debugging Hint", body)
    }

    private fun showSimpleInfoDialog(title: String, body: String) {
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
            text = body
            textSize = 13.5f
            setLineSpacing(3f * d, 1f)
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * d).toInt() }
        })
        card.addView(TextView(ctx).apply {
            text = "Got it"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            setPadding((20 * d).toInt(), (9 * d).toInt(), (20 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = (18 * d).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        })
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout((resources.displayMetrics.widthPixels - (40 * d).toInt()).coerceAtLeast((260 * d).toInt()), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dialog.show()
    }

    private fun showResetConfirmDialog() {
        val ticket = activeTicket ?: return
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
            text = "Reset to original buggy code?"
            textSize = 17.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        card.addView(TextView(ctx).apply {
            text = "Your edits for this bug ticket will be replaced."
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
            text = "Cancel"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setPadding((16 * d).toInt(), (9 * d).toInt(), (16 * d).toInt(), (9 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Reset"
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
                Stage2Repository.clearBugDraft(ticket.bugId)
                suppressDraftSave = true
                binding.etBugCode.setText(ticket.buggyCode)
                binding.etBugCode.setSelection(ticket.buggyCode.length)
                suppressDraftSave = false
                applyIdleDiagnostics()
                GlassToast.show(ctx, "Original buggy code restored")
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

    private fun displayDifficulty(raw: String): String = when (raw.trim().lowercase()) {
        "medium", "normal" -> "Normal"
        "hard" -> "Hard"
        else -> "Easy"
    }

    private fun stripDifficultySuffix(raw: String): String =
        raw.replace(Regex("\\s*\\((Easy|Medium|Hard|Normal)\\)\\s*$", RegexOption.IGNORE_CASE), "").trim()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
