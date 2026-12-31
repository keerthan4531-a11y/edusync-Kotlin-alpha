package com.edusync.feature.stage2.puzzle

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
import com.edusync.core.model.PuzzleDoor
import com.edusync.core.model.PuzzleRunResult
import com.edusync.core.model.PuzzleRunStatus
import com.edusync.core.model.PuzzleTestResult
import com.edusync.feature.stage2.databinding.FragmentCodePuzzleBinding
import com.edusync.feature.stage2.databinding.ItemPuzzleDoorBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Stage 2 -> Code Puzzle Escape Chamber Hub -> Vault Door Workspace.
 *
 * - Hub: Single `< | Code Puzzle` top bar, Vault Progress card (`X / N Doors Unlocked` +
 *   slim animated bar turning green at 100%), stacked dark-glass door cards with numbered
 *   lock/check badges, zero upfront spoilers, and mutually exclusive Loading/Empty/Error/Success.
 * - Workspace: Lifted top-bar Reset & Hint icons, `CIPHER CLUES` card with accurate
 *   `Locked` / `Unlocked ✓` status badge, `#0B1220` syntax-highlighted Python editor with line
 *   numbers & quick-insert bar, balanced `Test Code` + `Unlock Door` actions, and explicit
 *   `LOCKED_IDLE | CHECKING | TEST_OK | UNLOCKED | WRONG_KEY | ERROR` lock diagnostics.
 */
class CodePuzzleFragment : Fragment() {

    private var _binding: FragmentCodePuzzleBinding? = null
    private val binding get() = _binding!!

    private var inWorkspace = false
    private var activeDoor: PuzzleDoor? = null
    private var hubScrollY = 0
    private var isExecuting = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var suppressDraftSave = false
    private var progressAnimator: ObjectAnimator? = null
    private var lastUnlockedCount = -1
    private var highlighter: PythonSyntaxHighlighter? = null

    private val quickKeys = listOf(
        "    " to "Tab", "(" to "(", ")" to ")", "[" to "[", "]" to "]",
        ":" to ":", "," to ",", "=" to "=", "%" to "%", "ord(" to "ord",
        "chr(" to "chr", "return " to "return", "print(" to "print"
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
        _binding = FragmentCodePuzzleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackPuzzle,
            minBottomDp = 164
        )
        binding.btnBackPuzzle.setOnClickListener {
            if (inWorkspace) returnToHub() else parentFragmentManager.popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, workspaceBackCallback)

        binding.puzzleEmptyState.configure(
            badge = "",
            title = "No vault doors available",
            subtitle = "Check back later for new escape puzzles."
        )

        highlighter = PythonSyntaxHighlighter(binding.etPuzzleCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvPuzzleLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvPuzzleLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etPuzzleCode.addTextChangedListener(it) }

        binding.etPuzzleCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeDoor?.let {
                    Stage2Repository.savePuzzleDraft(it.doorId, s.toString(), persistNow = false)
                }
            }
        })

        buildQuickKeys()

        binding.btnRetryPuzzle.setOnClickListener { loadDoors(forceSkeleton = true) }
        binding.btnPuzzleReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnPuzzleHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeDoor?.let { d -> showHintDialog(d) }
        }
        binding.btnTestPuzzle.setOnClickListener {
            if (!isExecuting && activeDoor != null) executeDoor(attemptUnlock = false)
        }
        binding.btnUnlockPuzzle.setOnClickListener {
            if (!isExecuting && activeDoor != null) executeDoor(attemptUnlock = true)
        }
        binding.btnPuzzleReplay.setOnClickListener {
            val d = activeDoor ?: return@setOnClickListener
            Haptics.nav(it, dragging = false)
            Stage2Repository.clearPuzzleDraft(d.doorId)
            suppressDraftSave = true
            binding.etPuzzleCode.setText(d.starterCode)
            suppressDraftSave = false
            applyDiagnostics(PuzzleRunStatus.LOCKED_IDLE, "Replay mode — rewrite your solution and run Unlock Door.", d)
            binding.puzzleUnlockActionsRow.visibility = View.GONE
            binding.puzzleTestsContainer.visibility = View.GONE
        }

        showChrome(workspace = false)

        val cached = Stage2Repository.puzzleDoors.value
        if (cached.isNotEmpty()) {
            renderHub(cached, animateProgress = false)
        }
        loadDoors(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.puzzleDoors.collect { list ->
                    if (_binding == null) return@collect
                    activeDoor?.let { cur ->
                        list.find { it.doorId == cur.doorId }?.let { activeDoor = it }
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
            val d = activeDoor
            val code = _binding?.etPuzzleCode?.text?.toString()
            if (d != null && code != null) {
                Stage2Repository.savePuzzleDraft(d.doorId, code, persistNow = true)
            }
        }
        super.onPause()
    }

    private fun loadDoors(forceSkeleton: Boolean) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.puzzleSkeleton.root,
                emptyView = binding.puzzleEmptyState,
                errorView = binding.puzzleErrorCard,
                contentView = binding.puzzleHubContent
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncPuzzleDoors()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (!inWorkspace) renderHub(list, animateProgress = false)
            }.onFailure {
                hasLoadError = Stage2Repository.puzzleDoors.value.isEmpty()
                if (!inWorkspace) renderHub(Stage2Repository.puzzleDoors.value, animateProgress = false)
            }
        }
    }

    private fun renderHub(doors: List<PuzzleDoor>, animateProgress: Boolean) {
        val b = _binding ?: return
        if (hasLoadError && doors.isEmpty()) {
            ScreenStateRenderer.apply(
                state = ScreenUiState.Error("Couldn't load vault doors."),
                loadingView = b.puzzleSkeleton.root,
                emptyView = b.puzzleEmptyState,
                errorView = b.puzzleErrorCard,
                contentView = b.puzzleHubContent
            )
            return
        }
        if (doors.isEmpty()) {
            ScreenStateRenderer.apply(
                state = ScreenUiState.Empty,
                loadingView = b.puzzleSkeleton.root,
                emptyView = b.puzzleEmptyState,
                errorView = b.puzzleErrorCard,
                contentView = b.puzzleHubContent
            )
            return
        }
        ScreenStateRenderer.apply(
            state = ScreenUiState.Success(doors),
            loadingView = b.puzzleSkeleton.root,
            emptyView = b.puzzleEmptyState,
            errorView = b.puzzleErrorCard,
            contentView = b.puzzleHubContent
        )

        val total = doors.size
        val unlocked = doors.count { it.isUnlocked }
        val pct = if (total > 0) (unlocked * 100) / total else 0
        b.tvVaultProgressCount.text = "$unlocked / $total Doors Unlocked"
        b.tvVaultProgressPct.text = "$pct%"
        val green = Color.parseColor("#22C55E")
        val cyan = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)
        b.tvVaultProgressPct.setTextColor(if (pct == 100) green else Color.parseColor("#CBD5E1"))
        b.pbVaultProgress.progressTintList = ColorStateList.valueOf(if (pct == 100) green else cyan)

        if (animateProgress || (lastUnlockedCount != -1 && lastUnlockedCount != unlocked)) {
            progressAnimator?.cancel()
            progressAnimator = ObjectAnimator.ofInt(b.pbVaultProgress, "progress", b.pbVaultProgress.progress, pct).apply {
                duration = 320L
                interpolator = DecelerateInterpolator()
                start()
            }
        } else {
            b.pbVaultProgress.progress = pct
        }
        lastUnlockedCount = unlocked

        val inflater = LayoutInflater.from(requireContext())
        b.puzzleDoorsContainer.removeAllViews()
        doors.forEach { door ->
            val card = ItemPuzzleDoorBinding.inflate(inflater, b.puzzleDoorsContainer, false)
            card.tvDoorNumber.text = "%02d".format(door.order)
            card.tvDoorTitle.text = door.title
            card.tvDoorTeaser.text = door.teaser

            if (door.xpReward > 0) {
                card.tvDoorXpPill.visibility = View.VISIBLE
                card.tvDoorXpPill.text = "+${door.xpReward} XP"
            } else {
                card.tvDoorXpPill.visibility = View.GONE
            }

            if (door.isUnlocked) {
                card.ivDoorStateIcon.setImageResource(DesignR.drawable.ic_done_all_vec)
                card.ivDoorStateIcon.imageTintList = ColorStateList.valueOf(green)
                card.tvDoorNumber.setTextColor(green)
                card.badgeContainer.background = pillBg(ColorUtils.setAlphaComponent(green, 28), ColorUtils.setAlphaComponent(green, 90), 12f)
                card.tvDoorActionCue.text = "Unlocked  ✓"
                card.tvDoorActionCue.setTextColor(green)
                card.tvDoorActionCue.background = pillBg(ColorUtils.setAlphaComponent(green, 32), ColorUtils.setAlphaComponent(green, 96), 99f)
            } else {
                card.ivDoorStateIcon.setImageResource(DesignR.drawable.ic_lock_vec)
                card.ivDoorStateIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#94A3B8"))
                card.tvDoorNumber.setTextColor(ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface))
                card.badgeContainer.setBackgroundResource(DesignR.drawable.bg_neu_inset)
                card.tvDoorActionCue.text = "Unlock  ›"
                card.tvDoorActionCue.setTextColor(cyan)
                card.tvDoorActionCue.setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            }

            card.doorCardRoot.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openWorkspace(door)
            }
            b.puzzleDoorsContainer.addView(card.root)
        }
    }

    private fun openWorkspace(door: PuzzleDoor) {
        val b = _binding ?: return
        if (!inWorkspace) {
            hubScrollY = b.scrollPuzzle.scrollY
        }
        activeDoor = door
        showChrome(workspace = true)

        b.tvDoorXpWs.text = "+${door.xpReward} XP"
        b.tvDoorXpWs.visibility = if (door.xpReward > 0) View.VISIBLE else View.GONE
        updateHeaderLockBadge(door.isUnlocked)

        b.tvPuzzleStory.text = door.story
        b.tvPuzzleClues.text = door.clues.joinToString("\n") { "•  $it" }
        b.tvPuzzleSample.text = door.sampleBlock
        b.tvPuzzleFilename.text = "Python • ${door.filename}"

        val draft = Stage2Repository.getPuzzleDraft(door.doorId)
        suppressDraftSave = true
        b.etPuzzleCode.setText(draft ?: door.starterCode)
        suppressDraftSave = false

        b.puzzleTestsContainer.visibility = View.GONE
        b.puzzleTestsContainer.removeAllViews()
        b.puzzleUnlockActionsRow.visibility = View.GONE

        if (door.isUnlocked) {
            applyDiagnostics(
                PuzzleRunStatus.UNLOCKED,
                "Vault already unlocked! Replay anytime or advance to the next door.",
                door
            )
            configurePostUnlockButtons(door)
        } else {
            applyDiagnostics(
                PuzzleRunStatus.LOCKED_IDLE,
                "Locked — run Test Code or Unlock Door when ready.",
                door
            )
        }
        b.scrollPuzzle.post { _binding?.scrollPuzzle?.scrollTo(0, 0) }
    }

    private fun returnToHub() {
        val b = _binding ?: return
        activeDoor?.let { d ->
            b.etPuzzleCode.text?.toString()?.let {
                Stage2Repository.savePuzzleDraft(d.doorId, it, persistNow = true)
            }
        }
        showChrome(workspace = false)
        renderHub(Stage2Repository.puzzleDoors.value, animateProgress = false)
        val restoreY = hubScrollY
        b.scrollPuzzle.post { _binding?.scrollPuzzle?.scrollTo(0, restoreY) }
    }

    private fun showChrome(workspace: Boolean) {
        inWorkspace = workspace
        val b = _binding ?: return
        b.puzzleHubSection.visibility = if (workspace) View.GONE else View.VISIBLE
        b.puzzleWorkspaceSection.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnPuzzleReset.visibility = if (workspace) View.VISIBLE else View.GONE
        b.btnPuzzleHint.visibility = if (workspace) View.VISIBLE else View.GONE
        workspaceBackCallback.isEnabled = workspace

        val title = if (workspace) activeDoor?.title ?: "Code Puzzle" else "Code Puzzle"
        setGlobalTopBarTitle(title)
    }

    private fun setGlobalTopBarTitle(title: String) {
        val act = activity ?: return
        val id = act.resources.getIdentifier("tvBrandTitle", "id", act.packageName)
        if (id != 0) act.findViewById<TextView>(id)?.text = title
    }

    private fun updateHeaderLockBadge(unlocked: Boolean) {
        val b = _binding ?: return
        val green = Color.parseColor("#22C55E")
        val slate = Color.parseColor("#94A3B8")
        if (unlocked) {
            b.tvDoorLockBadge.text = "Unlocked  ✓"
            b.tvDoorLockBadge.setTextColor(green)
            b.tvDoorLockBadge.background = pillBg(ColorUtils.setAlphaComponent(green, 32), ColorUtils.setAlphaComponent(green, 96), 99f)
        } else {
            b.tvDoorLockBadge.text = "Locked"
            b.tvDoorLockBadge.setTextColor(slate)
            b.tvDoorLockBadge.setBackgroundResource(DesignR.drawable.bg_glass_pill)
        }
    }

    private fun buildQuickKeys() {
        val b = _binding ?: return
        val ctx = context ?: return
        val row = b.puzzleQuickKeysRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        quickKeys.forEach { (insertText, label) ->
            val pill = TextView(ctx).apply {
                text = label
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#E2E8F0"))
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                val hPad = (11f * density).toInt()
                setPadding(hPad, 0, hPad, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (32f * density).toInt()
                ).apply { marginEnd = (6f * density).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    val ed = _binding?.etPuzzleCode ?: return@setOnClickListener
                    val s = ed.selectionStart.coerceAtLeast(0)
                    val e = ed.selectionEnd.coerceAtLeast(0)
                    ed.text?.replace(minOf(s, e), maxOf(s, e), insertText)
                }
            }
            row.addView(pill)
        }
    }

    private fun executeDoor(attemptUnlock: Boolean) {
        val b = _binding ?: return
        val door = activeDoor ?: return
        val code = b.etPuzzleCode.text?.toString().orEmpty()
        isExecuting = true
        setActionButtonsEnabled(false, attemptUnlock)
        b.pbPuzzleChecking.visibility = View.VISIBLE
        b.puzzleUnlockActionsRow.visibility = View.GONE
        applyDiagnostics(
            PuzzleRunStatus.CHECKING,
            if (attemptUnlock) "Validating key & unlocking door..." else "Running function checks...",
            door
        )

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.runPuzzleDoor(door.doorId, code, attemptUnlock)
            if (_binding == null || !isAdded) return@launch
            isExecuting = false
            setActionButtonsEnabled(true, false)
            _binding?.pbPuzzleChecking?.visibility = View.GONE
            bindRunResult(res, door)
        }
    }

    private fun setActionButtonsEnabled(enabled: Boolean, unlocking: Boolean) {
        val b = _binding ?: return
        b.btnTestPuzzle.isEnabled = enabled
        b.btnUnlockPuzzle.isEnabled = enabled
        b.btnTestPuzzle.alpha = if (enabled) 1f else 0.55f
        b.btnUnlockPuzzle.alpha = if (enabled) 1f else 0.55f
        b.btnTestPuzzle.text = if (!enabled && !unlocking) "Testing..." else "Test Code"
        b.btnUnlockPuzzle.text = if (!enabled && unlocking) "Checking..." else "Unlock Door"
    }

    private fun bindRunResult(res: PuzzleRunResult, door: PuzzleDoor) {
        val b = _binding ?: return
        val linePrefix = res.lineNumber?.let { "Line $it • " }.orEmpty()
        val msg = when {
            res.status == PuzzleRunStatus.ERROR && !res.errorType.isNullOrBlank() ->
                "${res.errorType}: $linePrefix${res.feedback}"
            res.status == PuzzleRunStatus.UNLOCKED && !res.keyAccepted.isNullOrBlank() ->
                buildString {
                    append(res.feedback)
                    if (res.stdout.isNotBlank()) append("\nstdout: ${res.stdout}")
                }
            res.stdout.isNotBlank() ->
                "${res.feedback}\nstdout: ${res.stdout}"
            else -> res.feedback
        }

        applyDiagnostics(res.status, msg, door)

        if (res.tests.isNotEmpty()) {
            renderTestRows(res.tests)
        } else {
            b.puzzleTestsContainer.visibility = View.GONE
        }

        if (res.status == PuzzleRunStatus.UNLOCKED) {
            val updated = door.copy(isUnlocked = true)
            activeDoor = updated
            updateHeaderLockBadge(true)
            configurePostUnlockButtons(updated)
            if (res.xpAwarded > 0) {
                ConfettiBurstView.trigger(b.btnUnlockPuzzle)
                GlassToast.show(requireContext(), "Door Unlocked! +${res.xpAwarded} XP")
            }
        } else {
            b.puzzleUnlockActionsRow.visibility = View.GONE
        }

        b.scrollPuzzle.post {
            _binding?.let { vb ->
                vb.scrollPuzzle.smoothScrollTo(0, vb.puzzleDiagnosticsCard.top)
            }
        }
    }

    private fun configurePostUnlockButtons(door: PuzzleDoor) {
        val b = _binding ?: return
        val catalog = Stage2Repository.puzzleDoors.value
        val idx = catalog.indexOfFirst { it.doorId == door.doorId }
        val nextDoor = if (idx >= 0) catalog.getOrNull(idx + 1) else null

        b.puzzleUnlockActionsRow.visibility = View.VISIBLE
        if (nextDoor != null) {
            b.btnPuzzleNextDoor.text = "Next Door  ›"
            b.btnPuzzleNextDoor.setOnClickListener {
                Haptics.nav(it, dragging = false)
                openWorkspace(nextDoor)
            }
        } else {
            b.btnPuzzleNextDoor.text = "Back to Hub"
            b.btnPuzzleNextDoor.setOnClickListener {
                Haptics.nav(it, dragging = false)
                returnToHub()
            }
        }
    }

    private fun applyDiagnostics(status: PuzzleRunStatus, text: String, door: PuzzleDoor) {
        val b = _binding ?: return
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val red = Color.parseColor("#F87171")
        val slate = Color.parseColor("#94A3B8")
        val cyan = ContextCompat.getColor(requireContext(), DesignR.color.edusync_accent)

        b.tvPuzzleStatus.text = text
        when (status) {
            PuzzleRunStatus.LOCKED_IDLE -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_lock_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(slate)
                b.tvPuzzleStatus.setTextColor(slate)
                b.tvPuzzleStatus.background = pillBg(Color.parseColor("#0B1220"), Color.parseColor("#1E293B"), 12f)
            }
            PuzzleRunStatus.CHECKING -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_lock_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(cyan)
                b.tvPuzzleStatus.setTextColor(Color.parseColor("#CBD5E1"))
                b.tvPuzzleStatus.background = pillBg(Color.parseColor("#0B1220"), ColorUtils.setAlphaComponent(cyan, 90), 12f)
            }
            PuzzleRunStatus.TEST_OK -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_done_all_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(cyan)
                b.tvPuzzleStatus.setTextColor(Color.parseColor("#E0F2FE"))
                b.tvPuzzleStatus.background = pillBg(ColorUtils.setAlphaComponent(cyan, 20), ColorUtils.setAlphaComponent(cyan, 86), 12f)
            }
            PuzzleRunStatus.UNLOCKED -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_done_all_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(green)
                b.tvPuzzleStatus.setTextColor(Color.parseColor("#DCFCE7"))
                b.tvPuzzleStatus.background = pillBg(ColorUtils.setAlphaComponent(green, 22), ColorUtils.setAlphaComponent(green, 92), 12f)
            }
            PuzzleRunStatus.WRONG_KEY -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_lock_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(amber)
                b.tvPuzzleStatus.setTextColor(Color.parseColor("#FDE68A"))
                b.tvPuzzleStatus.background = pillBg(ColorUtils.setAlphaComponent(amber, 22), ColorUtils.setAlphaComponent(amber, 90), 12f)
            }
            PuzzleRunStatus.ERROR -> {
                b.ivDiagLockIcon.setImageResource(DesignR.drawable.ic_lock_vec)
                b.ivDiagLockIcon.imageTintList = ColorStateList.valueOf(red)
                b.tvPuzzleStatus.setTextColor(Color.parseColor("#FECACA"))
                b.tvPuzzleStatus.background = pillBg(ColorUtils.setAlphaComponent(red, 22), ColorUtils.setAlphaComponent(red, 90), 12f)
            }
        }
    }

    private fun renderTestRows(tests: List<PuzzleTestResult>) {
        val b = _binding ?: return
        val ctx = context ?: return
        val container = b.puzzleTestsContainer
        container.removeAllViews()
        container.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val green = Color.parseColor("#22C55E")
        val red = Color.parseColor("#F87171")

        tests.forEach { tc ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                background = pillBg(Color.parseColor("#0B1220"), Color.parseColor("#1E293B"), 10f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (6 * density).toInt() }
            }
            val icon = TextView(ctx).apply {
                text = if (tc.passed) "✓" else "✕"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (tc.passed) green else red)
                layoutParams = LinearLayout.LayoutParams(
                    (20 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val detail = TextView(ctx).apply {
                text = if (tc.isHidden) {
                    "${tc.label} • ${if (tc.passed) "Passed" else "Failed"}"
                } else {
                    "${tc.label}: got ${tc.actual} (expected ${tc.expected})"
                }
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTextColor(if (tc.passed) Color.parseColor("#CBD5E1") else Color.parseColor("#FCA5A5"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(icon)
            row.addView(detail)
            container.addView(row)
        }
    }

    private fun showHintDialog(door: PuzzleDoor) {
        val ctx = context ?: return
        val hintText = door.hints.joinToString("\n\n") { "• $it" }.ifBlank { "No hint available." }
        showGlassDialog(
            title = "Cipher Hint",
            body = hintText,
            positiveLabel = "Got it",
            onPositive = {}
        )
    }

    private fun showResetConfirmDialog() {
        val d = activeDoor ?: return
        showGlassDialog(
            title = "Reset code?",
            body = "Restore the starter stub for ${d.title}? Your current edits will be cleared.",
            positiveLabel = "Reset",
            negativeLabel = "Cancel",
            onPositive = {
                Stage2Repository.clearPuzzleDraft(d.doorId)
                suppressDraftSave = true
                _binding?.etPuzzleCode?.setText(d.starterCode)
                suppressDraftSave = false
                applyDiagnostics(
                    if (d.isUnlocked) PuzzleRunStatus.UNLOCKED else PuzzleRunStatus.LOCKED_IDLE,
                    if (d.isUnlocked) "Starter restored — door remains unlocked." else "Locked — run Test Code or Unlock Door when ready.",
                    d
                )
                _binding?.puzzleTestsContainer?.visibility = View.GONE
            }
        )
    }

    private fun showGlassDialog(
        title: String,
        body: String,
        positiveLabel: String,
        negativeLabel: String? = null,
        onPositive: () -> Unit
    ) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (22f * d).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f * d
                setColor(Color.parseColor("#E60F172A"))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#33FFFFFF"))
            }
        }
        card.addView(TextView(ctx).apply {
            text = title
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(ctx).apply {
            text = body
            textSize = 13.5f
            setLineSpacing(4f * d, 1f)
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10f * d).toInt() }
        })
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (20f * d).toInt() }
        }
        if (negativeLabel != null) {
            btnRow.addView(TextView(ctx).apply {
                text = negativeLabel
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#CBD5E1"))
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setPadding((18f * d).toInt(), (10f * d).toInt(), (18f * d).toInt(), (10f * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (10f * d).toInt() }
                setOnClickListener { dialog.dismiss() }
            })
        }
        btnRow.addView(TextView(ctx).apply {
            text = positiveLabel
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#090D16"))
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((20f * d).toInt(), (10f * d).toInt(), (20f * d).toInt(), (10f * d).toInt())
            setOnClickListener {
                dialog.dismiss()
                onPositive()
            }
        })
        card.addView(btnRow)
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        val widthPx = (resources.displayMetrics.widthPixels * 0.88f).toInt()
        dialog.window?.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun pillBg(fill: Int, stroke: Int, radiusDp: Float): GradientDrawable {
        val d = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * d
            setColor(fill)
            setStroke((1f * d).toInt().coerceAtLeast(1), stroke)
        }
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        progressAnimator = null
        highlighter = null
        super.onDestroyView()
        _binding = null
    }
}
