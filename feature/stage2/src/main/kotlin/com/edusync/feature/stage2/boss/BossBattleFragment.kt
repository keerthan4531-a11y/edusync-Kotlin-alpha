package com.edusync.feature.stage2.boss

import android.animation.AnimatorSet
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
import com.edusync.core.model.BossBattleRaid
import com.edusync.core.model.BossBattleResult
import com.edusync.core.model.BossBattleStatus
import com.edusync.core.model.BossStrikeResult
import com.edusync.feature.stage2.databinding.FragmentBossBattleBinding
import com.edusync.feature.stage2.databinding.ItemBossRaidBinding
import com.edusync.feature.stage2.quest.PythonSyntaxHighlighter
import kotlinx.coroutines.launch

/**
 * Clean Boss Battle Hub -> Boss Briefing -> Raid Combat Workspace flow.
 *
 * - Hub: Real persisted boss HP & status cards (Start / Resume / Defeated / Locked),
 *   exact-geometry wireframe skeleton, strictly mutually exclusive Loading/Empty/Error/Success.
 * - Briefing: Boss HP bar, problem statement & edge-case notes, sample I/O, battle rules chips,
 *   collapsible Hint (collapsed by default), and `Start Battle` / `Resume Battle`.
 * - Workspace: Always-visible Boss HP + 5 discrete test segments + task/sample card,
 *   syntax-highlighted monospace editor starting from stub `starterCode` ONLY (no spoilers),
 *   quick-insert coding keys, top-bar Reset & Hint icons, `Run Sample` + `Attack Boss`,
 *   animated HP drain, and explicit Combat Test Log states.
 */
class BossBattleFragment : Fragment() {

    private enum class Phase { HUB, BRIEFING, WORKSPACE }

    private var _binding: FragmentBossBattleBinding? = null
    private val binding get() = _binding!!

    private var phase: Phase = Phase.HUB
    private var activeBoss: BossBattleRaid? = null
    private var hubScrollY = 0
    private var isExecuting = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var briefHintExpanded = false
    private var submittedCodeExpanded = false
    private var suppressDraftSave = false
    private var currentDisplayedHp = 100
    private var comboCount = 0
    private var hpAnimator: ObjectAnimator? = null
    private var hitShakeAnimator: AnimatorSet? = null
    private var highlighter: PythonSyntaxHighlighter? = null

    private val quickKeys = listOf(
        "    " to "Tab",
        "(" to "(",
        ")" to ")",
        "[" to "[",
        "]" to "]",
        ":" to ":",
        "=" to "=",
        "," to ",",
        "-" to "-",
        "None" to "None",
        "return " to "return",
        "for " to "for",
        "if " to "if"
    )

    private val navBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when (phase) {
                Phase.WORKSPACE -> activeBoss?.let { openBriefing(it) } ?: returnToHub()
                Phase.BRIEFING -> returnToHub()
                Phase.HUB -> {
                    isEnabled = false
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBossBattleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackBoss,
            minBottomDp = 164
        )
        binding.btnBackBoss.setOnClickListener {
            when (phase) {
                Phase.WORKSPACE -> activeBoss?.let { openBriefing(it) } ?: returnToHub()
                Phase.BRIEFING -> returnToHub()
                Phase.HUB -> parentFragmentManager.popBackStack()
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, navBackCallback)

        binding.bossHubEmptyState.configure(
            badge = "",
            title = "No boss raids available",
            subtitle = "Pull back later for new weekly coding raids."
        )

        highlighter = PythonSyntaxHighlighter(binding.etBossCode) { lines ->
            val b = _binding ?: return@PythonSyntaxHighlighter
            val count = lines.coerceAtLeast(1)
            b.tvBossLineCount.text = if (count == 1) "1 line" else "$count lines"
            b.tvBossLineNumbers.text = (1..count).joinToString("\n")
        }.also { binding.etBossCode.addTextChangedListener(it) }

        binding.etBossCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                activeBoss?.let { Stage2Repository.saveBossDraft(it.bossId, s.toString(), syncRemote = false) }
            }
        })

        buildQuickKeys()

        binding.btnRetryBossHub.setOnClickListener { loadBosses(forceSkeleton = true) }

        binding.btnBriefToggleHint.setOnClickListener {
            briefHintExpanded = !briefHintExpanded
            binding.tvBriefHintBody.visibility = if (briefHintExpanded) View.VISIBLE else View.GONE
            binding.btnBriefToggleHint.text = if (briefHintExpanded) "Hint  ▴" else "Hint  ▾"
        }

        binding.btnStartBossBattle.setOnClickListener {
            val boss = activeBoss ?: return@setOnClickListener
            openWorkspace(boss)
        }

        binding.btnBossReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }
        binding.btnBossHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            activeBoss?.let { showHintDialog(it) }
        }

        binding.btnRunBossSample.setOnClickListener {
            if (!isExecuting && activeBoss != null) runAction(sampleOnly = true)
        }
        binding.btnFightBoss.setOnClickListener {
            if (!isExecuting && activeBoss != null) runAction(sampleOnly = false)
        }

        binding.btnToggleBossCode.setOnClickListener {
            submittedCodeExpanded = !submittedCodeExpanded
            binding.tvBossSubmittedCode.visibility = if (submittedCodeExpanded) View.VISIBLE else View.GONE
            binding.btnToggleBossCode.text = if (submittedCodeExpanded) "View Your Code  ▴" else "View Your Code  ▾"
        }

        showPhaseChrome(Phase.HUB)

        val cached = Stage2Repository.bossRaids.value
        if (cached.isNotEmpty()) {
            renderHub(cached)
        }
        loadBosses(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.bossRaids.collect { list ->
                    if (_binding == null) return@collect
                    activeBoss?.let { cur ->
                        list.find { it.bossId == cur.bossId }?.let { updated ->
                            activeBoss = updated
                        }
                    }
                    if (phase == Phase.HUB && (!isInitialLoadInFlight || list.isNotEmpty())) {
                        renderHub(list)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Keep top-bar icons & dynamic title accurate after resume / rotation
        showPhaseChrome(phase)
    }

    override fun onPause() {
        if (phase == Phase.WORKSPACE) {
            val boss = activeBoss
            val code = _binding?.etBossCode?.text?.toString()
            if (boss != null && code != null) {
                Stage2Repository.saveBossDraft(boss.bossId, code, persistNow = true, syncRemote = false)
            }
        }
        super.onPause()
    }

    private fun loadBosses(forceSkeleton: Boolean) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.bossHubSkeleton.root,
                emptyView = binding.bossHubEmptyState,
                errorView = binding.bossHubErrorCard,
                contentView = binding.bossListContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncBossRaids()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (phase == Phase.HUB) renderHub(list)
            }.onFailure {
                hasLoadError = Stage2Repository.bossRaids.value.isEmpty()
                if (phase == Phase.HUB) renderHub(Stage2Repository.bossRaids.value)
            }
        }
    }

    private fun renderHub(bosses: List<BossBattleRaid>) {
        val b = _binding ?: return
        val ctx = context ?: return

        val state = when {
            isInitialLoadInFlight && bosses.isEmpty() -> ScreenUiState.Loading
            hasLoadError && bosses.isEmpty() -> ScreenUiState.Error("Couldn't load boss raids.")
            bosses.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(bosses)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.bossHubSkeleton.root,
            emptyView = b.bossHubEmptyState,
            errorView = b.bossHubErrorCard,
            contentView = b.bossListContainer
        )
        if (state !is ScreenUiState.Success) return

        val container = b.bossListContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#EF4444")
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        bosses.forEach { boss ->
            val card = ItemBossRaidBinding.inflate(inflater, container, false)
            card.tvBossCardTag.text = boss.tag
            card.tvBossCardXp.text = "+${boss.xpReward} XP"
            card.tvBossCardTitle.text = boss.title
            card.tvBossCardChallenge.text = boss.challengeTitle
            card.tvBossCardDiff.text = displayDifficulty(boss.difficulty)

            val hpRatio = boss.currentHp.toFloat() / boss.maxHp.coerceAtLeast(1)
            val hpColor = when {
                boss.isDefeated || boss.currentHp <= 0 -> green
                hpRatio <= 0.6f -> amber
                else -> coral
            }
            card.tvBossCardHp.text = "${boss.currentHp} / ${boss.maxHp} HP"
            card.tvBossCardHp.setTextColor(hpColor)
            card.pbBossCardHp.max = boss.maxHp
            card.pbBossCardHp.progress = boss.currentHp
            card.pbBossCardHp.progressTintList = ColorStateList.valueOf(hpColor)

            when {
                !boss.unlocked -> {
                    card.root.alpha = 0.66f
                    card.ivBossCardLock.visibility = View.VISIBLE
                    card.tvBossCardStatus.text = "Locked"
                    card.tvBossCardStatus.setTextColor(Color.parseColor("#94A3B8"))
                    card.tvBossCardStatus.background = pillDrawable(Color.parseColor("#1AFFFFFF"))
                    card.root.setOnClickListener {
                        GlassToast.show(requireContext(), "Defeat Sentinel of Arrays to unlock this raid.")
                    }
                }
                boss.isDefeated -> {
                    card.root.alpha = 1f
                    card.ivBossCardLock.visibility = View.GONE
                    card.tvBossCardStatus.text = "Defeated ✓"
                    card.tvBossCardStatus.setTextColor(green)
                    card.tvBossCardStatus.background = pillDrawable(ColorUtils.setAlphaComponent(green, 34))
                    card.root.setOnClickListener { openBriefing(boss) }
                }
                boss.currentHp < boss.maxHp -> {
                    card.root.alpha = 1f
                    card.ivBossCardLock.visibility = View.GONE
                    card.tvBossCardStatus.text = "Resume  ›"
                    card.tvBossCardStatus.setTextColor(amber)
                    card.tvBossCardStatus.background = pillDrawable(ColorUtils.setAlphaComponent(amber, 34))
                    card.root.setOnClickListener { openBriefing(boss) }
                }
                else -> {
                    card.root.alpha = 1f
                    card.ivBossCardLock.visibility = View.GONE
                    card.tvBossCardStatus.text = "Start  ›"
                    card.tvBossCardStatus.setTextColor(accent)
                    card.tvBossCardStatus.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 34))
                    card.root.setOnClickListener { openBriefing(boss) }
                }
            }
            container.addView(card.root)
        }
    }

    private fun openBriefing(boss: BossBattleRaid) {
        val b = _binding ?: return
        if (phase == Phase.HUB) {
            hubScrollY = b.scrollBossBattle.scrollY
        }
        activeBoss = boss
        briefHintExpanded = false

        val hpColor = hpBarColor(boss.currentHp, boss.maxHp, boss.isDefeated)
        b.tvBriefHpHeader.text = "Boss HP: ${boss.currentHp} / ${boss.maxHp}"
        b.tvBriefXpPill.text = "+${boss.xpReward} XP"
        b.pbBriefHp.max = boss.maxHp
        b.pbBriefHp.progress = boss.currentHp
        b.pbBriefHp.progressTintList = ColorStateList.valueOf(hpColor)

        b.tvBriefChallengeTitle.text = boss.challengeTitle
        b.tvBriefDiffPill.text = displayDifficulty(boss.difficulty)
        b.tvBriefDescription.text = boss.description
        b.tvBriefEdgeCases.text = boss.edgeCaseNotes
        b.tvBriefSample.text = "Input: ${boss.sampleInput}\nExpected: ${boss.sampleExpected}"
        b.tvRuleTests.text = "${boss.totalTests} Test Cases"
        b.tvRuleDamage.text = "${boss.damagePerTest} HP Damage Each"

        val hintText = boss.hints.mapIndexed { idx, h -> "${idx + 1}. $h" }.joinToString("\n\n")
        b.tvBriefHintBody.text = hintText.ifBlank { "Break the problem down and check edge cases first." }
        b.tvBriefHintBody.visibility = View.GONE
        b.btnBriefToggleHint.text = "Hint  ▾"

        b.btnStartBossBattle.text = when {
            boss.isDefeated -> "Replay Battle"
            boss.currentHp < boss.maxHp -> "Resume Battle"
            else -> "Start Battle"
        }

        showPhaseChrome(Phase.BRIEFING)
        b.scrollBossBattle.post { _binding?.scrollBossBattle?.scrollTo(0, 0) }
    }

    private fun openWorkspace(boss: BossBattleRaid) {
        val b = _binding ?: return
        activeBoss = boss
        currentDisplayedHp = boss.currentHp
        comboCount = 0
        submittedCodeExpanded = false

        b.tvWsXpPill.text = "+${boss.xpReward} XP"
        b.tvWsTask.text = boss.description
        b.tvWsSampleStrip.text = "Input: ${boss.sampleInput}  →  Expected: ${boss.sampleExpected}"
        b.bossMonsterArena.setBoss(
            name = boss.title,
            hpFraction = boss.currentHp.toFloat() / boss.maxHp.coerceAtLeast(1),
            defeated = boss.isDefeated
        )
        b.tvBossTaunt.text = if (boss.isDefeated) {
            "“You conquered ${boss.title}! Ready for a rematch?”"
        } else {
            "“Think your code can defeat ${boss.title}?”"
        }
        updateHpVisuals(boss.currentHp, boss.maxHp, boss.isDefeated, animate = false)

        // CRITICAL: Never pre-fill winning answer — load saved draft or clean stub starterCode ONLY
        val initialCode = Stage2Repository.getBossDraft(boss.bossId)
            ?.takeIf { it.isNotBlank() }
            ?: boss.lastDraft?.takeIf { it.isNotBlank() }
            ?: boss.starterCode

        suppressDraftSave = true
        b.etBossCode.setText(initialCode)
        b.etBossCode.setSelection(b.etBossCode.text?.length ?: 0)
        suppressDraftSave = false

        resetCombatLogToIdle()
        showPhaseChrome(Phase.WORKSPACE)
        b.scrollBossBattle.post { _binding?.scrollBossBattle?.scrollTo(0, 0) }
    }

    private fun returnToHub() {
        val b = _binding ?: return
        showPhaseChrome(Phase.HUB)
        renderHub(Stage2Repository.bossRaids.value)
        val restoreY = hubScrollY
        b.scrollBossBattle.post { _binding?.scrollBossBattle?.scrollTo(0, restoreY) }
    }

    private fun showPhaseChrome(target: Phase) {
        phase = target
        val b = _binding ?: return
        b.bossHubSection.visibility = if (target == Phase.HUB) View.VISIBLE else View.GONE
        b.bossBriefingSection.visibility = if (target == Phase.BRIEFING) View.VISIBLE else View.GONE
        b.bossWorkspaceSection.visibility = if (target == Phase.WORKSPACE) View.VISIBLE else View.GONE

        val showWsTools = target == Phase.WORKSPACE
        b.btnBossReset.visibility = if (showWsTools) View.VISIBLE else View.GONE
        b.btnBossHint.visibility = if (showWsTools) View.VISIBLE else View.GONE
        navBackCallback.isEnabled = target != Phase.HUB

        val title = when (target) {
            Phase.HUB -> "Boss Battle"
            Phase.BRIEFING -> activeBoss?.title ?: "Boss Battle"
            Phase.WORKSPACE -> activeBoss?.challengeTitle ?: activeBoss?.title ?: "Boss Battle"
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
        val row = b.bossQuickKeysRow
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
        val et = _binding?.etBossCode ?: return
        val editable = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), snippet)
    }

    private fun runAction(sampleOnly: Boolean) {
        val boss = activeBoss ?: return
        val b = _binding ?: return
        val code = b.etBossCode.text?.toString().orEmpty()
        if (code.trim().isEmpty()) {
            GlassToast.show(requireContext(), "Write your Python function first.")
            return
        }

        isExecuting = true
        setActionControlsEnabled(false)
        b.pbBossAttack.visibility = if (sampleOnly) View.GONE else View.VISIBLE
        b.tvBossAttackLabel.text = if (sampleOnly) "Attack Boss" else "Striking..."
        b.tvBossLogLabel.text = if (sampleOnly) "SAMPLE CHECK" else "COMBAT TEST LOG"
        b.tvBossResultXpPill.visibility = View.GONE
        b.bossStrikeResultsContainer.visibility = View.GONE
        b.btnToggleBossCode.visibility = View.GONE
        b.tvBossSubmittedCode.visibility = View.GONE
        b.bossResultActionsRow.visibility = View.GONE
        b.tvBossOutput.setTextColor(Color.parseColor("#CBD5E1"))
        b.tvBossOutput.text = if (sampleOnly) {
            "Running sample test..."
        } else {
            "Running ${boss.totalTests} test strikes..."
        }
        b.bossMonsterArena.playCharging(isSample = sampleOnly)
        b.tvBossTaunt.text = if (sampleOnly) {
            "“Testing my defenses? Let’s see what you’ve got!”"
        } else {
            "“Hold still… brace for impact!”"
        }

        // Persist draft asynchronously before strike
        Stage2Repository.saveBossDraft(boss.bossId, code, syncRemote = true)

        viewLifecycleOwner.lifecycleScope.launch {
            val result = Stage2Repository.executeBossAction(
                bossId = boss.bossId,
                sourceCode = code,
                sampleOnly = sampleOnly
            )
            if (_binding == null || !isAdded) return@launch
            isExecuting = false
            setActionControlsEnabled(true)
            binding.pbBossAttack.visibility = View.GONE
            binding.tvBossAttackLabel.text = "Attack Boss"
            renderCombatResult(boss, code, result)
        }
    }

    private fun setActionControlsEnabled(enabled: Boolean) {
        val b = _binding ?: return
        b.btnRunBossSample.isEnabled = enabled
        b.btnFightBoss.isEnabled = enabled
        b.btnRunBossSample.alpha = if (enabled) 1f else 0.55f
        b.btnFightBoss.alpha = if (enabled) 1f else 0.72f
    }

    private fun resetCombatLogToIdle() {
        val b = _binding ?: return
        b.tvBossLogLabel.text = "COMBAT TEST LOG"
        b.tvBossResultXpPill.visibility = View.GONE
        b.tvBossOutput.setTextColor(Color.parseColor("#94A3B8"))
        b.tvBossOutput.text = "Write your solution, then tap Attack Boss"
        b.bossStrikeResultsContainer.removeAllViews()
        b.bossStrikeResultsContainer.visibility = View.GONE
        b.btnToggleBossCode.visibility = View.GONE
        b.tvBossSubmittedCode.visibility = View.GONE
        b.bossResultActionsRow.visibility = View.GONE
    }

    private fun renderCombatResult(
        boss: BossBattleRaid,
        submittedCode: String,
        res: BossBattleResult
    ) {
        val b = _binding ?: return
        val ctx = context ?: return
        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        // Animate HP drain cleanly on real boss attacks
        if (res.status != BossBattleStatus.SAMPLE_PASSED &&
            res.status != BossBattleStatus.SAMPLE_FAILED &&
            res.status != BossBattleStatus.ERROR
        ) {
            val dealtDamage = res.damageDealt > 0 || res.newHp < res.previousHp
            updateHpVisuals(
                newHp = res.newHp,
                maxHp = res.maxHp,
                defeated = res.isDefeated,
                animate = dealtDamage,
                shakeHit = dealtDamage
            )
        }

        b.bossStrikeResultsContainer.removeAllViews()
        b.btnToggleBossCode.visibility = View.GONE
        b.tvBossSubmittedCode.visibility = View.GONE
        b.bossResultActionsRow.visibility = View.GONE
        b.tvBossResultXpPill.visibility = View.GONE

        when (res.status) {
            BossBattleStatus.VICTORY -> {
                comboCount += 1
                Haptics.nav(b.bossLogCard, dragging = false)
                b.bossMonsterArena.updateHpFraction(0f, defeated = true)
                b.bossMonsterArena.playDefeated()
                b.tvBossTaunt.text = "“Impossible… your logic shattered my core!”"
                b.tvBossLogLabel.text = "VICTORY"
                b.tvBossResultXpPill.visibility = View.VISIBLE
                b.tvBossResultXpPill.text = if (res.xpAwarded > 0) {
                    "+${res.xpAwarded} XP earned"
                } else {
                    "Already defeated • Replay"
                }
                b.tvBossResultXpPill.setTextColor(green)
                b.tvBossOutput.setTextColor(green)
                b.tvBossOutput.text = "Boss Defeated! All ${res.totalCount} / ${res.totalCount} strikes landed."

                if (res.xpAwarded > 0) {
                    ConfettiBurstView.trigger(b.btnFightBoss)
                }

                renderStrikeBreakdown(res.tests, hideSecretDetails = true)
                b.btnToggleBossCode.visibility = View.VISIBLE
                b.btnToggleBossCode.text = "View Your Code  ▾"
                b.tvBossSubmittedCode.text = submittedCode
                submittedCodeExpanded = false

                b.bossResultActionsRow.visibility = View.VISIBLE
                b.btnBossSecondaryAction.text = "Replay"
                b.btnBossSecondaryAction.setOnClickListener {
                    resetToStarterCode(clearLog = true)
                }
                val nextBoss = res.nextBossId?.let { Stage2Repository.findBossRaid(it) }
                if (nextBoss != null && nextBoss.unlocked) {
                    b.btnBossPrimaryAction.text = "Next Boss  ›"
                    b.btnBossPrimaryAction.setOnClickListener { openBriefing(nextBoss) }
                } else {
                    b.btnBossPrimaryAction.text = "Back to Hub"
                    b.btnBossPrimaryAction.setOnClickListener { returnToHub() }
                }
            }
            BossBattleStatus.PARTIAL_DAMAGE -> {
                comboCount += 1
                val dmg = res.damageDealt.coerceAtLeast((res.previousHp - res.newHp).coerceAtLeast(0))
                val isCrit = dmg >= 40 || comboCount >= 3
                b.bossMonsterArena.updateHpFraction(
                    res.newHp.toFloat() / res.maxHp.coerceAtLeast(1),
                    defeated = false
                )
                b.bossMonsterArena.playHit(
                    damageLabel = "-$dmg HP",
                    isCrit = isCrit,
                    combo = comboCount
                )
                b.tvBossTaunt.text = if (isCrit) {
                    "“Ugh! A critical strike! Stay back!”"
                } else {
                    "“A scratch! Try handling my edge cases!”"
                }
                b.tvBossLogLabel.text = "PARTIAL HIT"
                b.tvBossOutput.setTextColor(amber)
                b.tvBossOutput.text = buildString {
                    appendLine("Boss Hit! ${res.passedCount} / ${res.totalCount} Strikes Landed (${res.damageDealt} HP dealt)")
                    appendLine("HP Remaining: ${res.newHp} / ${res.maxHp}")
                    append("Check edge cases like duplicates or arrays with fewer than 2 distinct values.")
                }
                renderStrikeBreakdown(res.tests, hideSecretDetails = true)
                b.bossResultActionsRow.visibility = View.VISIBLE
                b.btnBossSecondaryAction.text = "Hint"
                b.btnBossSecondaryAction.setOnClickListener { showHintDialog(boss) }
                b.btnBossPrimaryAction.text = "Keep Fighting"
                b.btnBossPrimaryAction.setOnClickListener {
                    b.etBossCode.requestFocus()
                }
            }
            BossBattleStatus.FAILED -> {
                comboCount = 0
                Haptics.nav(b.bossLogCard, dragging = false)
                b.bossMonsterArena.playCounterAttack("MISSED!")
                b.tvBossTaunt.text = "“Haha! Weak strike! Check your logic!”"
                b.tvBossLogLabel.text = "ATTACK MISSED"
                b.tvBossOutput.setTextColor(coral)
                b.tvBossOutput.text = "Attack Missed (0 / ${res.totalCount} Passed). Inspect the sample comparison below."
                renderStrikeBreakdown(res.tests, hideSecretDetails = true)
                b.bossResultActionsRow.visibility = View.VISIBLE
                b.btnBossSecondaryAction.text = "Hint"
                b.btnBossSecondaryAction.setOnClickListener { showHintDialog(boss) }
                b.btnBossPrimaryAction.text = "Try Again"
                b.btnBossPrimaryAction.setOnClickListener {
                    b.etBossCode.requestFocus()
                }
            }
            BossBattleStatus.SAMPLE_PASSED -> {
                b.bossMonsterArena.playSampleHit("SAMPLE OK!")
                b.tvBossTaunt.text = "“Hmph! That sample hit didn’t break my armor. Attack for real!”"
                b.tvBossLogLabel.text = "SAMPLE PASSED"
                b.tvBossOutput.setTextColor(green)
                b.tvBossOutput.text = res.feedback
                renderStrikeBreakdown(res.tests, hideSecretDetails = false)
            }
            BossBattleStatus.SAMPLE_FAILED -> {
                comboCount = 0
                b.bossMonsterArena.playCounterAttack("BLOCKED!")
                b.tvBossTaunt.text = "“Not quite! The sample test deflected your hit.”"
                b.tvBossLogLabel.text = "SAMPLE MISMATCH"
                b.tvBossOutput.setTextColor(amber)
                b.tvBossOutput.text = res.feedback
                renderStrikeBreakdown(res.tests, hideSecretDetails = false)
            }
            BossBattleStatus.ERROR -> {
                comboCount = 0
                b.bossMonsterArena.playCounterAttack("SYNTAX PARRY!")
                b.tvBossTaunt.text = "“Syntax error! Your weapon jammed!”"
                b.tvBossLogLabel.text = res.errorType?.uppercase() ?: "EXECUTION ERROR"
                b.tvBossOutput.setTextColor(coral)
                val lineText = res.lineNumber?.let { "Line $it • " }.orEmpty()
                val errTitle = res.errorType?.let { "$it: " }.orEmpty()
                b.tvBossOutput.text = "$lineText$errTitle${res.feedback}"
            }
            else -> resetCombatLogToIdle()
        }

        b.scrollBossBattle.post {
            _binding?.scrollBossBattle?.smoothScrollTo(0, b.bossLogCard.top)
        }
    }

    private fun renderStrikeBreakdown(strikes: List<BossStrikeResult>, hideSecretDetails: Boolean) {
        val b = _binding ?: return
        val ctx = context ?: return
        if (strikes.isEmpty()) return

        val container = b.bossStrikeResultsContainer
        container.removeAllViews()
        container.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#F87171")

        strikes.forEach { st ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10f * density
                    setColor(Color.parseColor("#0B1220"))
                    setStroke(1, if (st.passed) ColorUtils.setAlphaComponent(green, 90) else ColorUtils.setAlphaComponent(coral, 80))
                }
                val hp = (12f * density).toInt()
                val vp = (9f * density).toInt()
                setPadding(hp, vp, hp, vp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (7f * density).toInt() }
            }

            val title = TextView(ctx).apply {
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTypeface(typeface, Typeface.BOLD)
                text = when {
                    st.isHidden && st.passed -> "${st.label} — Hit (-${st.damageDealt.coerceAtLeast(20)} HP)"
                    st.isHidden -> "${st.label} — Missed (Edge case)"
                    st.passed -> "${st.label} — Passed"
                    else -> "${st.label} — Failed"
                }
                setTextColor(if (st.passed) green else coral)
            }
            row.addView(title)

            if (!st.isHidden || !hideSecretDetails) {
                val detail = TextView(ctx).apply {
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(Color.parseColor("#CBD5E1"))
                    text = "Input: ${st.input}\nExpected: ${st.expected}\nYour Output: ${st.actual}"
                    setPadding(0, (4f * density).toInt(), 0, 0)
                }
                row.addView(detail)
            }
            container.addView(row)
        }
    }

    private fun updateHpVisuals(
        newHp: Int,
        maxHp: Int,
        defeated: Boolean,
        animate: Boolean,
        shakeHit: Boolean = false
    ) {
        val b = _binding ?: return
        val clamped = newHp.coerceIn(0, maxHp.coerceAtLeast(1))
        val targetColor = hpBarColor(clamped, maxHp, defeated)

        b.tvWsBossHp.text = "Boss HP: $clamped / $maxHp"
        b.pbWsBossHp.max = maxHp
        b.pbWsBossHp.progressTintList = ColorStateList.valueOf(targetColor)

        val aliveSegments = ((clamped + 19) / 20).coerceIn(0, 5)
        val segs = listOf(b.segHp1, b.segHp2, b.segHp3, b.segHp4, b.segHp5)
        segs.forEachIndexed { idx, v ->
            val alive = idx < aliveSegments
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(if (alive) targetColor else Color.parseColor("#24FFFFFF"))
            }
        }

        hpAnimator?.cancel()
        if (animate && currentDisplayedHp != clamped) {
            hpAnimator = ObjectAnimator.ofInt(b.pbWsBossHp, "progress", currentDisplayedHp, clamped).apply {
                duration = 520L
                interpolator = DecelerateInterpolator()
                start()
            }
        } else {
            b.pbWsBossHp.progress = clamped
        }
        currentDisplayedHp = clamped

        if (shakeHit) {
            hitShakeAnimator?.cancel()
            val card = b.bossHpCard
            val tx = ObjectAnimator.ofFloat(card, View.TRANSLATION_X, 0f, -10f, 10f, -6f, 6f, 0f)
            val a = ObjectAnimator.ofFloat(card, View.ALPHA, 1f, 0.78f, 1f)
            hitShakeAnimator = AnimatorSet().apply {
                duration = 320L
                playTogether(tx, a)
                start()
            }
        }
    }

    private fun resetToStarterCode(clearLog: Boolean) {
        val boss = activeBoss ?: return
        val b = _binding ?: return
        Stage2Repository.clearBossDraft(boss.bossId)
        suppressDraftSave = true
        b.etBossCode.setText(boss.starterCode)
        b.etBossCode.setSelection(b.etBossCode.text?.length ?: 0)
        suppressDraftSave = false
        if (clearLog) resetCombatLogToIdle()
    }

    private fun showResetConfirmDialog() {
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
            text = "Your current edits for this boss will be replaced with the starter scaffold."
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
                resetToStarterCode(clearLog = false)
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

    private fun showHintDialog(boss: BossBattleRaid) {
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
            text = "Battle Hints"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        val body = boss.hints.mapIndexed { idx, h -> "${idx + 1}. $h" }.joinToString("\n\n")
            .ifBlank { "Focus on handling duplicates and empty/single-element inputs." }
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

    private fun displayDifficulty(raw: String): String = when (raw.trim().lowercase()) {
        "easy" -> "Easy"
        "medium", "normal" -> "Normal"
        "hard" -> "Hard"
        else -> raw
    }

    private fun hpBarColor(hp: Int, maxHp: Int, defeated: Boolean): Int {
        val ratio = hp.toFloat() / maxHp.coerceAtLeast(1)
        return when {
            defeated || hp <= 0 -> Color.parseColor("#22C55E")
            ratio <= 0.6f -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#EF4444")
        }
    }

    private fun pillDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }

    override fun onDestroyView() {
        hpAnimator?.cancel()
        hpAnimator = null
        hitShakeAnimator?.cancel()
        hitShakeAnimator = null
        highlighter?.let { _binding?.etBossCode?.removeTextChangedListener(it) }
        highlighter = null
        super.onDestroyView()
        _binding = null
    }
}
