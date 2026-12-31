package com.edusync.feature.stage2.predictor

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.PredictorCachedSession
import com.edusync.core.model.PredictorSnippet
import com.edusync.core.model.PredictorState
import com.edusync.core.model.PredictorSubmitResult
import com.edusync.feature.stage2.databinding.FragmentOutputPredictorBinding
import com.edusync.feature.stage2.databinding.ItemPredictorOptionBinding
import kotlinx.coroutines.launch
import java.util.regex.Pattern

/**
 * Clean Stage 2 -> Output Predictor drill.
 *
 * - Single `< | Output Predictor | Streak` top bar (neutral slate at 0, warm amber >= 1).
 * - Compact `All | Easy | Normal | Hard` filter strip + `Best: N • solved/total` metadata.
 * - Upgraded `#0B1220` syntax-highlighted snippet card (ZERO macOS dots) with line gutter.
 * - Monospace left-aligned `A / B / C / D` options with exact PascalCase exception names.
 * - Mutually exclusive `LOADING | READY | CHECKING | ANSWERED_CORRECT | ANSWERED_WRONG | EMPTY | ERROR`
 *   state machine, step-by-step execution trace card, persistent streak, and idempotent server XP.
 */
class OutputPredictorFragment : Fragment() {

    private var _binding: FragmentOutputPredictorBinding? = null
    private val binding get() = _binding!!

    private var state: PredictorState = PredictorState.LOADING
    private var difficultyFilter: String = "All"
    private var currentSnippet: PredictorSnippet? = null
    private var selectedIndex: Int = -1
    private var lastResult: PredictorSubmitResult? = null
    private var currentStreak: Int = 0
    private var bestStreak: Int = 0
    private var solvedCount: Int = 0
    private var totalCount: Int = 0

    private val optionBindings = mutableListOf<ItemPredictorOptionBinding>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOutputPredictorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackPredictor,
            minBottomDp = 164
        )
        binding.btnBackPredictor.setOnClickListener { parentFragmentManager.popBackStack() }

        binding.predictorEmptyState.configure(
            badge = "",
            title = "No snippets match this filter",
            subtitle = "Try switching difficulty to All to keep tracing."
        )
        binding.ptrPredictor.setOnRefreshListener {
            loadNextSnippet(excludeId = currentSnippet?.snippetId, finishPtr = true)
        }

        binding.chipDiffAll.setOnClickListener { switchDifficulty("All") }
        binding.chipDiffEasy.setOnClickListener { switchDifficulty("Easy") }
        binding.chipDiffNormal.setOnClickListener { switchDifficulty("Normal") }
        binding.chipDiffHard.setOnClickListener { switchDifficulty("Hard") }
        binding.btnRetryPredictor.setOnClickListener { loadNextSnippet(excludeId = null) }
        binding.btnNextPredict.setOnClickListener {
            Haptics.nav(it, dragging = false)
            loadNextSnippet(excludeId = currentSnippet?.snippetId)
        }
        binding.btnSkipPredictor.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val sn = currentSnippet ?: return@setOnClickListener
            if (currentStreak >= 1) {
                showSkipConfirmDialog(sn.snippetId)
            } else {
                performSkip(sn.snippetId)
            }
        }

        // Restore cached session cleanly across rotation/backgrounding
        val cached = Stage2Repository.predictorSession
        difficultyFilter = cached.difficultyFilter.ifBlank { "All" }
        applyDiffChips(difficultyFilter)

        if (cached.snippet != null && cached.state != PredictorState.LOADING && cached.state != PredictorState.ERROR) {
            currentSnippet = cached.snippet
            state = cached.state
            selectedIndex = cached.selectedIndex
            lastResult = cached.result
            currentStreak = cached.currentStreak
            bestStreak = cached.bestStreak
            solvedCount = cached.solvedCount
            totalCount = cached.totalCount
            renderCurrentState()
        } else {
            updateStreakPill(cached.currentStreak)
            updateMeta(cached.bestStreak, cached.solvedCount, cached.totalCount)
            loadNextSnippet(excludeId = null)
        }
    }

    override fun onPause() {
        persistCachedSession()
        super.onPause()
    }

    private fun persistCachedSession() {
        Stage2Repository.predictorSession = PredictorCachedSession(
            difficultyFilter = difficultyFilter,
            snippet = currentSnippet,
            state = state,
            selectedIndex = selectedIndex,
            result = lastResult,
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            solvedCount = solvedCount,
            totalCount = totalCount
        )
    }

    private fun switchDifficulty(diff: String) {
        if (diff == difficultyFilter && state == PredictorState.READY) return
        Haptics.nav(binding.predictorDiffRow, dragging = false)
        difficultyFilter = diff
        applyDiffChips(diff)
        loadNextSnippet(excludeId = currentSnippet?.snippetId)
    }

    private fun applyDiffChips(active: String) {
        val b = _binding ?: return
        val ctx = context ?: return
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val muted = Color.parseColor("#CBD5E1")
        listOf(
            b.chipDiffAll to "All",
            b.chipDiffEasy to "Easy",
            b.chipDiffNormal to "Normal",
            b.chipDiffHard to "Hard"
        ).forEach { (chip, label) ->
            val selected = label.equals(active, ignoreCase = true)
            chip.setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
            chip.setTextColor(if (selected) onInverse else muted)
        }
    }

    private fun loadNextSnippet(excludeId: String?, finishPtr: Boolean = false) {
        val b = _binding ?: return
        state = PredictorState.LOADING
        selectedIndex = -1
        lastResult = null
        showExclusiveSection(b.predictorSkeleton.root)
        b.predictorTraceCard.visibility = View.GONE
        b.btnNextPredict.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.fetchNextPredictorSnippet(difficultyFilter, excludeId)
            if (_binding == null || !isAdded) return@launch
            if (finishPtr) binding.ptrPredictor.finishRefreshing()
            res.onSuccess { next ->
                currentStreak = next.currentStreak
                bestStreak = next.bestStreak
                solvedCount = next.solvedCount
                totalCount = next.totalCount
                currentSnippet = next.snippet
                state = if (next.snippet == null) PredictorState.EMPTY else PredictorState.READY
                persistCachedSession()
                renderCurrentState()
                _binding?.scrollPredictor?.post { _binding?.scrollPredictor?.scrollTo(0, 0) }
            }.onFailure { err ->
                state = PredictorState.ERROR
                _binding?.tvPredictorErrorMsg?.text = err.message?.take(100) ?: "Check your connection and retry."
                renderCurrentState()
            }
        }
    }

    private fun renderCurrentState() {
        val b = _binding ?: return
        updateStreakPill(currentStreak)
        updateMeta(bestStreak, solvedCount, totalCount)

        when (state) {
            PredictorState.LOADING -> {
                showExclusiveSection(b.predictorSkeleton.root)
            }
            PredictorState.EMPTY -> {
                showExclusiveSection(b.predictorEmptyState)
            }
            PredictorState.ERROR -> {
                showExclusiveSection(b.predictorErrorCard)
            }
            PredictorState.READY,
            PredictorState.CHECKING,
            PredictorState.ANSWERED_CORRECT,
            PredictorState.ANSWERED_WRONG -> {
                val sn = currentSnippet ?: run {
                    showExclusiveSection(b.predictorEmptyState)
                    return
                }
                showExclusiveSection(b.predictorContent)
                bindSnippetCard(sn)
                bindOptions(sn)
                bindPostAnswerUi(animateTrace = false)
            }
        }
    }

    private fun showExclusiveSection(visible: View) {
        val b = _binding ?: return
        b.predictorSkeleton.root.visibility = if (visible === b.predictorSkeleton.root) View.VISIBLE else View.GONE
        b.predictorEmptyState.visibility = if (visible === b.predictorEmptyState) View.VISIBLE else View.GONE
        b.predictorErrorCard.visibility = if (visible === b.predictorErrorCard) View.VISIBLE else View.GONE
        b.predictorContent.visibility = if (visible === b.predictorContent) View.VISIBLE else View.GONE
    }

    private fun updateStreakPill(streak: Int) {
        val b = _binding ?: return
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val flame = ContextCompat.getDrawable(ctx, DesignR.drawable.ic_flame_vec)?.mutate()?.also {
            val sz = (14f * d).toInt()
            it.setBounds(0, 0, sz, sz)
        }

        if (streak <= 0) {
            val slate = Color.parseColor("#CBD5E1")
            b.tvPredictStreak.text = "0"
            b.tvPredictStreak.setTextColor(slate)
            b.tvPredictStreak.setBackgroundResource(DesignR.drawable.bg_glass_pill)
            flame?.let { DrawableCompat.setTint(it, Color.parseColor("#94A3B8")) }
        } else {
            val amber = Color.parseColor("#F59E0B")
            b.tvPredictStreak.text = "$streak"
            b.tvPredictStreak.setTextColor(amber)
            b.tvPredictStreak.background = pillBg(
                ColorUtils.setAlphaComponent(amber, 28),
                ColorUtils.setAlphaComponent(amber, 96),
                99f
            )
            flame?.let { DrawableCompat.setTint(it, amber) }
        }
        b.tvPredictStreak.setCompoundDrawables(flame, null, null, null)
    }

    private fun updateMeta(best: Int, solved: Int, total: Int) {
        val b = _binding ?: return
        b.tvPredictMeta.text = if (total > 0) "Best: $best • $solved/$total" else "Best: $best"
    }

    private fun bindSnippetCard(sn: PredictorSnippet) {
        val b = _binding ?: return
        b.tvSnippetHeader.text = "${sn.language} • ${sn.filename}"
        val uiDiff = if (sn.difficulty.equals("Medium", ignoreCase = true)) "Normal" else sn.difficulty
        b.tvSnippetDiffPill.text = uiDiff
        val diffColor = when (uiDiff.lowercase()) {
            "easy" -> Color.parseColor("#22C55E")
            "hard" -> Color.parseColor("#F87171")
            else -> Color.parseColor("#F59E0B")
        }
        b.tvSnippetDiffPill.setTextColor(diffColor)
        b.tvSnippetDiffPill.background = pillBg(
            ColorUtils.setAlphaComponent(diffColor, 24),
            ColorUtils.setAlphaComponent(diffColor, 84),
            99f
        )

        if (sn.xpReward > 0) {
            b.tvSnippetXpPill.visibility = View.VISIBLE
            b.tvSnippetXpPill.text = "+${sn.xpReward} XP"
        } else {
            b.tvSnippetXpPill.visibility = View.GONE
        }

        val lines = sn.code.lines().size.coerceAtLeast(1)
        b.tvSnippetLineNumbers.text = (1..lines).joinToString("\n")
        b.tvCodeSnippet.text = highlightCode(sn.code)
    }

    private fun bindOptions(sn: PredictorSnippet) {
        val b = _binding ?: return
        val inflater = LayoutInflater.from(requireContext())
        b.predictorOptions.removeAllViews()
        optionBindings.clear()
        val letters = listOf("A", "B", "C", "D")
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#EF4444")
        val res = lastResult

        sn.options.forEachIndexed { idx, optText ->
            val ob = ItemPredictorOptionBinding.inflate(inflater, b.predictorOptions, false)
            ob.tvOptionLetter.text = letters.getOrElse(idx) { "${idx + 1}" }
            ob.tvOptionText.text = optText
            ob.pbOptionChecking.visibility = View.GONE
            ob.tvOptionStatusIcon.visibility = View.GONE
            ob.optionCardRoot.alpha = 1f
            ob.optionCardRoot.isEnabled = (state == PredictorState.READY)

            when (state) {
                PredictorState.CHECKING -> {
                    ob.optionCardRoot.isEnabled = false
                    if (idx == selectedIndex) {
                        ob.pbOptionChecking.visibility = View.VISIBLE
                    } else {
                        ob.optionCardRoot.alpha = 0.6f
                    }
                }
                PredictorState.ANSWERED_CORRECT -> {
                    ob.optionCardRoot.isEnabled = false
                    if (res != null && idx == res.correctIndex) {
                        ob.optionCardRoot.background = pillBg(
                            ColorUtils.setAlphaComponent(green, 24),
                            ColorUtils.setAlphaComponent(green, 128),
                            18f
                        )
                        ob.tvOptionLetter.setTextColor(green)
                        ob.tvOptionStatusIcon.visibility = View.VISIBLE
                        ob.tvOptionStatusIcon.text = "✓"
                        ob.tvOptionStatusIcon.setTextColor(green)
                    } else {
                        ob.optionCardRoot.alpha = 0.5f
                    }
                }
                PredictorState.ANSWERED_WRONG -> {
                    ob.optionCardRoot.isEnabled = false
                    if (res != null && idx == res.correctIndex) {
                        ob.optionCardRoot.background = pillBg(
                            ColorUtils.setAlphaComponent(green, 22),
                            ColorUtils.setAlphaComponent(green, 120),
                            18f
                        )
                        ob.tvOptionLetter.setTextColor(green)
                        ob.tvOptionStatusIcon.visibility = View.VISIBLE
                        ob.tvOptionStatusIcon.text = "✓"
                        ob.tvOptionStatusIcon.setTextColor(green)
                    } else if (idx == selectedIndex) {
                        ob.optionCardRoot.background = pillBg(
                            ColorUtils.setAlphaComponent(coral, 22),
                            ColorUtils.setAlphaComponent(coral, 128),
                            18f
                        )
                        ob.tvOptionLetter.setTextColor(coral)
                        ob.tvOptionStatusIcon.visibility = View.VISIBLE
                        ob.tvOptionStatusIcon.text = "✗"
                        ob.tvOptionStatusIcon.setTextColor(coral)
                    } else {
                        ob.optionCardRoot.alpha = 0.5f
                    }
                }
                else -> {
                    ob.optionCardRoot.setBackgroundResource(DesignR.drawable.bg_glass_card)
                    ob.tvOptionLetter.setTextColor(Color.parseColor("#CBD5E1"))
                }
            }

            ob.optionCardRoot.setOnClickListener {
                if (state != PredictorState.READY) return@setOnClickListener
                submitChoice(idx)
            }
            optionBindings += ob
            b.predictorOptions.addView(ob.root)
        }
    }

    private fun submitChoice(idx: Int) {
        val b = _binding ?: return
        val sn = currentSnippet ?: return
        Haptics.nav(b.predictorOptions, dragging = false)
        selectedIndex = idx
        state = PredictorState.CHECKING
        bindOptions(sn)
        b.btnSkipPredictor.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.submitPredictorAnswer(sn.snippetId, idx)
            if (_binding == null || !isAdded) return@launch
            res.onSuccess { sub ->
                lastResult = sub
                currentStreak = sub.streak
                bestStreak = sub.bestStreak
                solvedCount = sub.solvedCount
                totalCount = sub.totalCount
                state = if (sub.isCorrect) PredictorState.ANSWERED_CORRECT else PredictorState.ANSWERED_WRONG
                persistCachedSession()
                renderCurrentState()
                _binding?.predictorTraceCard?.let { card ->
                    card.alpha = 0f
                    card.animate().alpha(1f).setDuration(180L).start()
                }
                if (sub.xpAwarded > 0) {
                    _binding?.let { vb -> ConfettiBurstView.trigger(vb.tvTraceTitle) }
                }
                _binding?.scrollPredictor?.post {
                    _binding?.let { vb ->
                        vb.scrollPredictor.smoothScrollTo(0, vb.predictorTraceCard.top)
                    }
                }
            }.onFailure {
                state = PredictorState.READY
                selectedIndex = -1
                bindOptions(sn)
                _binding?.btnSkipPredictor?.visibility = View.VISIBLE
            }
        }
    }

    private fun bindPostAnswerUi(animateTrace: Boolean) {
        val b = _binding ?: return
        val res = lastResult
        when (state) {
            PredictorState.READY -> {
                b.btnSkipPredictor.visibility = View.VISIBLE
                b.predictorTraceCard.visibility = View.GONE
                b.btnNextPredict.visibility = View.GONE
            }
            PredictorState.CHECKING -> {
                b.btnSkipPredictor.visibility = View.GONE
                b.predictorTraceCard.visibility = View.GONE
                b.btnNextPredict.visibility = View.GONE
            }
            PredictorState.ANSWERED_CORRECT -> {
                b.btnSkipPredictor.visibility = View.GONE
                b.predictorTraceCard.visibility = View.VISIBLE
                b.btnNextPredict.visibility = View.VISIBLE
                b.tvTraceTitle.text = "Correct!"
                b.tvTraceTitle.setTextColor(Color.parseColor("#22C55E"))
                if (res != null && res.xpAwarded > 0) {
                    b.tvTraceXpBadge.visibility = View.VISIBLE
                    b.tvTraceXpBadge.text = "+${res.xpAwarded} XP"
                } else {
                    b.tvTraceXpBadge.visibility = View.GONE
                }
                b.tvTraceSubline.text = "Streak: $currentStreak" + if (res?.alreadySolved == true) " • Already solved" else ""
                b.tvPredictorFeedback.text = res?.explanation.orEmpty()
                if (animateTrace) fadeIn(b.predictorTraceCard)
            }
            PredictorState.ANSWERED_WRONG -> {
                b.btnSkipPredictor.visibility = View.GONE
                b.predictorTraceCard.visibility = View.VISIBLE
                b.btnNextPredict.visibility = View.VISIBLE
                b.tvTraceTitle.text = "Not Quite"
                b.tvTraceTitle.setTextColor(Color.parseColor("#F87171"))
                b.tvTraceXpBadge.visibility = View.GONE
                val streakLine = if ((res?.previousStreak ?: 0) >= 1) {
                    "Streak reset to 0"
                } else {
                    "Keep tracing!"
                }
                val expected = res?.correctOption?.replace("\n", " ↵ ").orEmpty()
                b.tvTraceSubline.text = "Expected: $expected  •  $streakLine"
                b.tvPredictorFeedback.text = res?.explanation.orEmpty()
                if (animateTrace) fadeIn(b.predictorTraceCard)
            }
            else -> Unit
        }
    }

    private fun fadeIn(v: View) {
        if (v.alpha < 1f) return
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(180L).start()
    }

    private fun showSkipConfirmDialog(snippetId: String) {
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
            text = "Skip snippet?"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(ctx).apply {
            text = "Skipping resets your current streak ($currentStreak) to 0."
            textSize = 13.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10f * d).toInt() }
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (20f * d).toInt() }
        }
        row.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setPadding((18f * d).toInt(), (10f * d).toInt(), (18f * d).toInt(), (10f * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (10f * d).toInt() }
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Skip"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#090D16"))
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((20f * d).toInt(), (10f * d).toInt(), (20f * d).toInt(), (10f * d).toInt())
            setOnClickListener {
                dialog.dismiss()
                performSkip(snippetId)
            }
        })
        card.addView(row)
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.86f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun performSkip(snippetId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val (st, best) = Stage2Repository.skipPredictorSnippet(snippetId)
            if (_binding == null || !isAdded) return@launch
            currentStreak = st
            bestStreak = best
            loadNextSnippet(excludeId = snippetId)
        }
    }

    private fun highlightCode(code: String): SpannableStringBuilder {
        val sb = SpannableStringBuilder(code)
        val kw = Pattern.compile("\\b(def|return|for|in|if|else|elif|and|or|not|True|False|None|import|from|while|break|continue|class)\\b")
        val builtins = Pattern.compile("\\b(print|len|range|int|str|bool|type|sum|list|dict|set|float)\\b")
        val numbers = Pattern.compile("\\b\\d+\\b")
        val strings = Pattern.compile("('[^']*'|\"[^\"]*\")")
        val comments = Pattern.compile("#[^\\n]*")

        fun applyColor(pattern: Pattern, colorHex: String) {
            val m = pattern.matcher(code)
            val color = Color.parseColor(colorHex)
            while (m.find()) {
                sb.setSpan(ForegroundColorSpan(color), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        applyColor(numbers, "#F59E0B")
        applyColor(builtins, "#38BDF8")
        applyColor(kw, "#C084FC")
        applyColor(strings, "#34D399")
        applyColor(comments, "#64748B")
        return sb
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
        persistCachedSession()
        optionBindings.clear()
        super.onDestroyView()
        _binding = null
    }
}
