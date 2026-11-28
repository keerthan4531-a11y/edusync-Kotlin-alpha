package com.edusync.feature.stage1.listening

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.Stage1McqQuestion
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.common.Stage1SpeechHelper
import com.edusync.feature.stage1.databinding.FragmentListeningBinding
import kotlinx.coroutines.launch

class ListeningFragment : Fragment() {

    private var _binding: FragmentListeningBinding? = null
    private val binding get() = _binding!!

    private lateinit var speech: Stage1SpeechHelper
    private var currentMode = "mcq"
    private var currentDifficulty = Stage1Difficulty.MEDIUM
    private var currentScript = Stage1Repository.listeningMcqScript

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListeningBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        speech = Stage1SpeechHelper(requireContext())

        binding.btnBackListening.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnPlayAudio.setOnClickListener {
            speech.speak(currentScript)
            GlassToast.show(requireContext(), "Playing audio...")
        }

        binding.tabListenMcq.setOnClickListener { pickDifficultyAndSelect("mcq", "Listen & Answer (MCQ)") }
        binding.tabListenFill.setOnClickListener { pickDifficultyAndSelect("fill", "Fill in the Blanks") }
        binding.tabListenDir.setOnClickListener { pickDifficultyAndSelect("directions", "Listen & Go (Directions)") }
        binding.tabListenTone.setOnClickListener { selectMode("tone", Stage1Difficulty.MEDIUM) }

        selectMode("mcq", Stage1Difficulty.MEDIUM)
    }

    private fun pickDifficultyAndSelect(mode: String, title: String) {
        val picker = DifficultyPickerBottomSheet.newInstance(title)
        picker.onSelect = { diff -> selectMode(mode, diff) }
        picker.show(parentFragmentManager, "diff_$mode")
    }

    private fun selectMode(mode: String, difficulty: Stage1Difficulty) {
        currentMode = mode
        currentDifficulty = difficulty
        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabListenMcq to "mcq",
            binding.tabListenFill to "fill",
            binding.tabListenDir to "directions",
            binding.tabListenTone to "tone"
        ).forEach { (tab, key) ->
            val selected = key == mode
            tab.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            tab.setTextColor(if (selected) onInverse else onSurface)
        }

        binding.listeningDynamicContent.removeAllViews()
        when (mode) {
            "mcq" -> {
                binding.tvListenContext.text = "Difficulty: ${difficulty.label} • Generating AI listening quiz..."
                viewLifecycleOwner.lifecycleScope.launch {
                    val (script, qs) = Stage1AiHarness.generateListeningMcq(difficulty)
                    if (_binding == null || currentMode != "mcq") return@launch
                    currentScript = script
                    binding.tvListenContext.text = "Difficulty: ${difficulty.label} • Tap Play Audio, then answer"
                    renderMcqs(qs)
                }
            }
            "fill" -> {
                val item = Stage1Repository.listeningGapItems.first()
                currentScript = item.audioScript
                binding.tvListenContext.text = "Difficulty: ${difficulty.label} • Listen and fill the blank"
                renderGapFill(item.sentenceWithBlank, item.missingWord)
            }
            "directions" -> {
                val item = Stage1Repository.listeningDirections.first()
                currentScript = item.audioScript
                binding.tvListenContext.text = "Difficulty: ${difficulty.label} • Follow spoken directions on the grid"
                renderDirectionsPad(item.expectedMoves)
            }
            "tone" -> {
                val item = Stage1Repository.listeningTones.first()
                currentScript = item.audioScript
                binding.tvListenContext.text = "Context: ${item.speakerContext}"
                renderMcqs(listOf(Stage1McqQuestion(item.id, "Identify the speaker's tone:", item.options, item.correctIndex)))
            }
        }
    }

    private fun renderDirectionsPad(expectedMoves: List<String>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val moves = mutableListOf<String>()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        val tvMoves = TextView(ctx).apply {
            text = "Your Route: (Tap arrows below)"
            textSize = 14f
            setTextColor(onSurface)
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        card.addView(tvMoves)

        val arrowsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("UP" to "↑ N", "DOWN" to "↓ S", "LEFT" to "← W", "RIGHT" to "→ E").forEach { (dir, label) ->
            val btn = Button(ctx).apply {
                text = label
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f).apply {
                    marginEnd = (4 * density).toInt()
                }
                setOnClickListener {
                    moves.add(dir)
                    tvMoves.text = "Your Route: ${moves.joinToString(" → ")}"
                }
            }
            arrowsRow.addView(btn)
        }
        card.addView(arrowsRow)

        val actionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * density).toInt(), 0, 0)
        }
        val btnReset = Button(ctx).apply {
            text = "Reset"
            setTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1f).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener {
                moves.clear()
                tvMoves.text = "Your Route: (Tap arrows below)"
            }
        }
        val btnCheck = Button(ctx).apply {
            text = "Verify Route"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(0, (42 * density).toInt(), 1.5f)
            setOnClickListener {
                if (moves == expectedMoves) {
                    Stage1Repository.recordStage1Completion(currentDifficulty, 45, 20)
                    GlassToast.show(ctx, "Destination reached! +45 XP & Daily Challenge updated!")
                } else {
                    GlassToast.show(ctx, "Wrong path! Expected ${expectedMoves.size} moves.")
                }
            }
        }
        actionRow.addView(btnReset)
        actionRow.addView(btnCheck)
        card.addView(actionRow)
        binding.listeningDynamicContent.addView(card)
    }

    private fun renderMcqs(questions: List<Stage1McqQuestion>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)
        val picks = mutableMapOf<String, Int>()

        questions.forEachIndexed { idx, q ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = "${idx + 1}. ${q.question}"
                textSize = 14.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            val rg = RadioGroup(ctx)
            q.options.forEachIndexed { oIdx, opt ->
                rg.addView(RadioButton(ctx).apply {
                    text = opt
                    setTextColor(onSurface)
                    setOnClickListener { picks[q.id] = oIdx }
                })
            }
            card.addView(rg)
            binding.listeningDynamicContent.addView(card)
        }

        val tvFeedback = TextView(ctx).apply {
            visibility = View.GONE
            textSize = 13.5f
            setTextColor(onSurface)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * density).toInt() }
        }

        val btnCheck = Button(ctx).apply {
            text = "Check Answers"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setOnClickListener {
                val score = questions.count { picks[it.id] == it.correctIndex }
                val xp = 25 + score * 15
                Stage1Repository.recordStage1Completion(currentDifficulty, xp, 10)
                GlassToast.show(ctx, "Score $score/${questions.size} • +$xp XP!")
                isEnabled = false
                tvFeedback.visibility = View.VISIBLE
                tvFeedback.text = "Score: $score/${questions.size} (+$xp XP)\n\nChecking mistakes with AI (English & தமிழ்)..."
                val accentColor = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent)
                viewLifecycleOwner.lifecycleScope.launch {
                    val explanation = Stage1AiHarness.explainMcqMistakesStream(
                        moduleName = "Listening",
                        passageOrScript = currentScript,
                        questions = questions,
                        selectedIndices = picks
                    ) { live ->
                        if (_binding != null) {
                            tvFeedback.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                                "**Score: $score/${questions.size}** (+$xp XP)\n\n$live",
                                accentColor
                            )
                        }
                    }
                    if (_binding == null) return@launch
                    tvFeedback.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                        "**Score: $score/${questions.size}** (+$xp XP)\n\n$explanation",
                        accentColor
                    )
                }
            }
        }
        binding.listeningDynamicContent.addView(btnCheck)
        binding.listeningDynamicContent.addView(tvFeedback)
    }

    private fun renderGapFill(sentence: String, answer: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = sentence
            textSize = 15f
            setTextColor(onSurface)
        })
        val et = EditText(ctx).apply {
            hint = "Missing word..."
            setTextColor(onSurface)
            setHintTextColor(secondary)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * density).toInt() }
        }
        val btn = Button(ctx).apply {
            text = "Verify Blank"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * density).toInt() }
            setOnClickListener {
                val input = et.text?.toString()?.trim().orEmpty()
                if (input.equals(answer, ignoreCase = true)) {
                    Stage1Repository.recordStage1Completion(currentDifficulty, 35, 15)
                    GlassToast.show(ctx, "Correct! +35 XP earned!")
                } else {
                    GlassToast.show(ctx, "Try again (Hint: starts with '${answer.first()}')")
                }
            }
        }
        card.addView(et)
        card.addView(btn)
        binding.listeningDynamicContent.addView(card)
    }

    override fun onDestroyView() {
        speech.release()
        super.onDestroyView()
        _binding = null
    }
}
