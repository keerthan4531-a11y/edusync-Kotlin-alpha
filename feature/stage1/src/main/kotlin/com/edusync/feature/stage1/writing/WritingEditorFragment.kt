package com.edusync.feature.stage1.writing

import android.app.Dialog
import android.graphics.Bitmap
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
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.WritingOutPrompt
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentWritingEditorBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lightweight session handoff between Prompt Preview and the dedicated Write Response editor.
 */
internal object WritingSessionBridge {
    @Volatile var mode: String = WritingFragment.MODE_IN
    @Volatile var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    @Volatile var cleanPrompt: String = ""
    @Volatile var outPrompt: WritingOutPrompt? = null
    @Volatile var sceneBitmap: Bitmap? = null
}

/**
 * Step 4 & 5 of Stage 1 Writing: spacious keyboard-safe editor with collapsible prompt reference,
 * live word/character counter, discard-draft confirmation, calm Evaluating state,
 * scannable Result View (with collapsible Answer & Prompt toggles), and New Exercise flow.
 */
class WritingEditorFragment : Fragment() {

    private var _binding: FragmentWritingEditorBinding? = null
    private val binding get() = _binding!!

    private var mode: String = WritingFragment.MODE_IN
    private var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var promptText: String = ""
    private var outPrompt: WritingOutPrompt? = null
    private var isEvaluating: Boolean = false
    private var hasSubmitted: Boolean = false
    private var submittedAnswer: String = ""
    private var evalJob: Job? = null
    private var discardDialog: Dialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWritingEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        mode = arguments?.getString(ARG_MODE) ?: WritingSessionBridge.mode
        val diffName = arguments?.getString(ARG_DIFF) ?: WritingSessionBridge.difficulty.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)
        promptText = WritingSessionBridge.cleanPrompt.ifBlank { "Write a short, clear response." }
        outPrompt = WritingSessionBridge.outPrompt

        // Adjust ScrollView bottom padding smoothly when soft keyboard opens/closes
        val baseBottomPx = (118 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollWriteEditor) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val padBottom = if (ime.bottom > 0) ime.bottom + (18 * resources.displayMetrics.density).toInt() else baseBottomPx
            v.updatePadding(bottom = padBottom)
            insets
        }

        val handleBack = {
            val draft = binding.etWriteResponse.text?.toString()?.trim().orEmpty()
            if (!hasSubmitted && !isEvaluating && draft.length >= 5) {
                showDiscardDraftDialog()
            } else {
                parentFragmentManager.popBackStack()
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackWriteEditor.visibility = View.GONE
        } else {
            binding.btnBackWriteEditor.visibility = View.VISIBLE
            binding.btnBackWriteEditor.setOnClickListener { handleBack() }
        }

        // Bind collapsible prompt reference bar
        binding.tvPromptPreviewLine.text = promptText.replace('\n', ' ')
        binding.tvPromptExpandedText.text = promptText
        if (mode == WritingFragment.MODE_OUT && outPrompt != null) {
            binding.tvPromptExpandedBanned.visibility = View.VISIBLE
            binding.tvPromptExpandedBanned.text = "Banned words: ${outPrompt!!.bannedWords.joinToString("  •  ")}"
        }
        if (mode == WritingFragment.MODE_ABOUT && WritingSessionBridge.sceneBitmap != null) {
            binding.ivPromptExpandedScene.setImageBitmap(WritingSessionBridge.sceneBitmap)
            binding.ivPromptExpandedScene.visibility = View.VISIBLE
        }
        binding.promptReferenceToggle.setOnClickListener {
            val expand = binding.promptExpandedGroup.visibility != View.VISIBLE
            binding.promptExpandedGroup.visibility = if (expand) View.VISIBLE else View.GONE
            binding.tvPromptToggleLabel.text = if (expand) "Hide ▴" else "View Prompt ▾"
        }

        // Comfortable text color across themes
        val editorTextColor = if (ThemeManager.isDarkMode(requireContext())) {
            Color.parseColor("#E2E8F0")
        } else {
            ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface)
        }
        binding.etWriteResponse.setTextColor(editorTextColor)

        binding.etWriteResponse.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (_binding != null) updateWordCountAndButton(s?.toString().orEmpty())
            }
        })
        updateWordCountAndButton(binding.etWriteResponse.text?.toString().orEmpty())

        PageMotionBlueprint.attachTactileScalePress(binding.btnEvaluateWriting)
        binding.btnEvaluateWriting.setOnClickListener {
            if (isEvaluating) return@setOnClickListener
            val answer = binding.etWriteResponse.text?.toString()?.trim().orEmpty()
            val words = countWords(answer)
            if (words < MIN_WORDS_TO_SUBMIT) {
                GlassToast.show(requireContext(), "Write at least $MIN_WORDS_TO_SUBMIT words to evaluate")
                return@setOnClickListener
            }
            Haptics.confirm(it)
            runEvaluation(answer)
        }
    }

    private fun countWords(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    private fun updateWordCountAndButton(raw: String) {
        val words = countWords(raw)
        val chars = raw.length
        binding.tvWriteWordCount.text = if (words == 1) "1 word" else "$words words"
        binding.tvWriteCharCount.text = "$chars chars"
        val ready = words >= MIN_WORDS_TO_SUBMIT
        binding.btnEvaluateWriting.alpha = if (ready) 1f else 0.45f
        binding.tvEvaluateCue.visibility = if (ready) View.GONE else View.VISIBLE
    }

    private fun runEvaluation(answer: String) {
        isEvaluating = true
        submittedAnswer = answer
        binding.writeEvalErrorCard.visibility = View.GONE
        binding.writeEditorGroup.visibility = View.GONE
        binding.writeEvaluatingGroup.visibility = View.VISIBLE
        binding.scrollWriteEditor.post { _binding?.scrollWriteEditor?.smoothScrollTo(0, 0) }

        // Local check for Write Out mode (banned words)
        if (mode == WritingFragment.MODE_OUT && outPrompt != null) {
            val item = outPrompt!!
            val lower = answer.lowercase()
            val violations = item.bannedWords.filter { banned ->
                Regex("\\b${Regex.escape(banned.lowercase())}\\b").containsMatchIn(lower)
            }
            isEvaluating = false
            hasSubmitted = true
            binding.writeEvaluatingGroup.visibility = View.GONE
            if (violations.isEmpty()) {
                Stage1Repository.recordStage1Completion(difficulty, 40, 20)
                showResultView(
                    score = 100,
                    outcomeTitle = "Great Writing!",
                    xpEarned = 40,
                    feedbackBody = "Clean paraphrase! Zero banned words used."
                )
            } else {
                val hints = violations.joinToString("\n") { w ->
                    "• Avoid \"$w\" → try: ${item.hints[w.lowercase()]?.joinToString(", ") ?: "a stronger synonym"}"
                }
                Stage1Repository.recordStage1Completion(difficulty, 15, 5)
                showResultView(
                    score = (100 - violations.size * 25).coerceIn(25, 80),
                    outcomeTitle = "Needs Polish",
                    xpEarned = 15,
                    feedbackBody = "Contains banned word(s): ${violations.joinToString(", ")}\n\n$hints"
                )
            }
            return
        }

        evalJob?.cancel()
        evalJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val feedback = Stage1AiHarness.evaluateWriting(promptText, answer)
                if (_binding == null || !isAdded) return@launch
                isEvaluating = false
                hasSubmitted = true
                binding.writeEvaluatingGroup.visibility = View.GONE

                val parsedScore = Regex("Score:\\s*(\\d{1,3})\\s*/\\s*100", RegexOption.IGNORE_CASE)
                    .find(feedback)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
                val xp = 35
                Stage1Repository.recordStage1Completion(difficulty, xp, 15)

                val outcome = when {
                    parsedScore == null -> "Feedback Ready"
                    parsedScore >= 80 -> "Great Writing!"
                    parsedScore >= 55 -> "Good Effort"
                    else -> "Needs Polish"
                }

                showResultView(
                    score = parsedScore,
                    outcomeTitle = outcome,
                    xpEarned = xp,
                    feedbackBody = feedback
                )
            } catch (_: Throwable) {
                if (_binding == null || !isAdded) return@launch
                // Preserve draft cleanly on error!
                isEvaluating = false
                binding.writeEvaluatingGroup.visibility = View.GONE
                binding.writeEditorGroup.visibility = View.VISIBLE
                binding.writeEvalErrorCard.visibility = View.VISIBLE
                binding.btnEvaluateWriting.text = "Retry Evaluate"
                binding.btnEvaluateWriting.alpha = 1f
            }
        }
    }

    private fun showResultView(
        score: Int?,
        outcomeTitle: String,
        xpEarned: Int,
        feedbackBody: String
    ) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)

        val greenColor = Color.parseColor("#22C55E")
        val amberColor = Color.parseColor("#F59E0B")
        val redColor = Color.parseColor("#EF4444")

        val outcomeColor = when {
            score == null -> accent
            score >= 80 -> greenColor
            score >= 55 -> amberColor
            else -> redColor
        }

        binding.promptReferenceCard.visibility = View.GONE
        val container = binding.writeResultContainer
        container.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }

        // Outcome header + XP Pill
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(ctx).apply {
            text = outcomeTitle
            textSize = 21f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(outcomeColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(ctx).apply {
            text = "+$xpEarned XP"
            textSize = 12f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setBackgroundResource(DesignR.drawable.bg_accent_soft_pill)
            setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
        })
        card.addView(header)

        if (score != null) {
            card.addView(TextView(ctx).apply {
                text = "Score: $score / 100"
                textSize = 14f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
                setPadding(0, (8 * d).toInt(), 0, 0)
            })
        }

        card.addView(View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * d).toInt().coerceAtLeast(1)
            ).apply {
                topMargin = (14 * d).toInt()
                bottomMargin = (12 * d).toInt()
            }
        })

        // Scannable Feedback Body (exact backend text)
        card.addView(TextView(ctx).apply {
            text = MarkdownFormatter.format(feedbackBody, accent)
            textSize = 13.5f
            setLineSpacing(5f * d, 1f)
            setTextColor(onSurface)
        })

        // Collapsible "View Your Answer" (collapsed by default)
        val answerBody = TextView(ctx).apply {
            text = submittedAnswer
            textSize = 13.5f
            setLineSpacing(4f * d, 1f)
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_reading_surface)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        }
        val answerToggle = TextView(ctx).apply {
            text = "View Your Answer  ▾"
            textSize = 12.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            isClickable = true
            isFocusable = true
            setPadding((4 * d).toInt(), (14 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                val expand = answerBody.visibility != View.VISIBLE
                answerBody.visibility = if (expand) View.VISIBLE else View.GONE
                text = if (expand) "Hide Your Answer  ▴" else "View Your Answer  ▾"
            }
        }
        card.addView(answerToggle)
        card.addView(answerBody)

        // Collapsible "View Prompt" (collapsed by default)
        val promptBody = TextView(ctx).apply {
            text = promptText
            textSize = 13.5f
            setLineSpacing(4f * d, 1f)
            setTextColor(secondary)
            setBackgroundResource(DesignR.drawable.bg_reading_surface)
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        }
        val promptToggle = TextView(ctx).apply {
            text = "View Prompt  ▾"
            textSize = 12.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            isClickable = true
            isFocusable = true
            setPadding((4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                val expand = promptBody.visibility != View.VISIBLE
                promptBody.visibility = if (expand) View.VISIBLE else View.GONE
                text = if (expand) "Hide Prompt  ▴" else "View Prompt  ▾"
            }
        }
        card.addView(promptToggle)
        card.addView(promptBody)

        container.addView(card)

        // Bottom Actions directly below Result card
        val btnNewExercise = TextView(ctx).apply {
            text = "New Exercise"
            textSize = 14.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (50 * d).toInt()
            ).apply { topMargin = (14 * d).toInt() }
            setOnClickListener {
                Haptics.confirm(it)
                WritingSessionBridge.cleanPrompt = ""
                WritingSessionBridge.outPrompt = null
                WritingSessionBridge.sceneBitmap = null
                parentFragmentManager.setFragmentResult(WritingFragment.RESULT_NEW_EXERCISE, bundleOf())
                parentFragmentManager.popBackStack()
            }
        }
        val btnChangeMode = TextView(ctx).apply {
            text = "Change Mode / Level"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (44 * d).toInt()
            ).apply { topMargin = (10 * d).toInt() }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
                parentFragmentManager.popBackStack()
                parentFragmentManager.popBackStack()
            }
        }
        PageMotionBlueprint.attachTactileScalePress(btnNewExercise)
        PageMotionBlueprint.attachTactileScalePress(btnChangeMode)
        container.addView(btnNewExercise)
        container.addView(btnChangeMode)

        container.alpha = 0f
        container.visibility = View.VISIBLE
        container.animate().alpha(1f).setDuration(240L).start()
        binding.scrollWriteEditor.post { _binding?.scrollWriteEditor?.smoothScrollTo(0, 0) }
    }

    private fun showDiscardDraftDialog() {
        val ctx = context ?: return
        discardDialog?.dismiss()
        val d = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((22 * d).toInt(), (24 * d).toInt(), (22 * d).toInt(), (24 * d).toInt())
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (24 * d).toInt()
                marginEnd = (24 * d).toInt()
            }
        }
        box.addView(TextView(ctx).apply {
            text = "Discard your draft?"
            textSize = 18f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(ctx).apply {
            text = "Your typed response hasn't been evaluated yet."
            textSize = 13.5f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            setPadding(0, (8 * d).toInt(), 0, (18 * d).toInt())
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(TextView(ctx).apply {
            text = "Keep Writing"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginEnd = (6 * d).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Discard"
            textSize = 13.5f
            typeface = displayFont
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                marginStart = (6 * d).toInt()
            }
            setOnClickListener {
                dialog.dismiss()
                parentFragmentManager.popBackStack()
            }
        })
        box.addView(row)

        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }
        discardDialog = dialog
        dialog.show()
    }

    override fun onDestroyView() {
        evalJob?.cancel()
        discardDialog?.dismiss()
        discardDialog = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_write_mode"
        const val ARG_DIFF = "arg_write_diff"
        private const val MIN_WORDS_TO_SUBMIT = 3

        fun newInstance(mode: String, difficulty: Stage1Difficulty) = WritingEditorFragment().apply {
            arguments = bundleOf(
                ARG_MODE to mode,
                ARG_DIFF to difficulty.name
            )
        }
    }
}
