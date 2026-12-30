package com.edusync.feature.stage2.quest

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.CodeQuestMission
import com.edusync.core.model.CodeQuestRunResult
import com.edusync.core.model.CodeQuestRunStatus
import com.edusync.feature.stage2.databinding.FragmentCodeQuestWorkspaceBinding
import kotlinx.coroutines.launch

/**
 * Dedicated mobile Python coding workspace for Code Quest missions.
 *
 * - Always keeps Task & Expected Output visible at the top.
 * - Starts from starter scaffold code only (or saved draft) — NEVER pre-filled answers.
 * - Includes regex syntax highlighting, synced line numbers, mobile quick keys, Reset & Hint dialogs.
 * - Enforces an explicit IDLE | RUNNING | PASSED | FAILED | ERROR execution state machine.
 */
class CodeQuestWorkspaceFragment : Fragment() {

    private var _binding: FragmentCodeQuestWorkspaceBinding? = null
    private val binding get() = _binding!!

    private var missionId: String = ""
    private var currentMission: CodeQuestMission? = null
    private var runStatus: CodeQuestRunStatus = CodeQuestRunStatus.IDLE
    private var isRunning = false
    private var suppressDraftSave = false

    private val quickKeys = listOf(
        "    " to "Tab",
        "'" to "'",
        "\"" to "\"",
        "=" to "=",
        "(" to "(",
        ")" to ")",
        ":" to ":",
        "{" to "{",
        "}" to "}",
        "f\"\"" to "f\"\"",
        "+" to "+"
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeQuestWorkspaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackWorkspace,
            minBottomDp = 164
        )

        missionId = arguments?.getString(ARG_MISSION_ID).orEmpty()
        val mission = Stage2Repository.findQuestMission(missionId) ?: run {
            parentFragmentManager.popBackStack()
            return
        }
        currentMission = mission

        binding.tvWorkspaceTask.text = mission.task
        binding.tvWorkspaceExpected.text = mission.expectedOutput

        // Syntax highlighting + live line numbers gutter
        val highlighter = PythonSyntaxHighlighter(binding.etQuestCode) { lineCount ->
            updateLineNumbers(lineCount)
        }
        binding.etQuestCode.addTextChangedListener(highlighter)
        binding.etQuestCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressDraftSave || s == null) return
                Stage2Repository.saveQuestDraft(missionId, s.toString(), syncRemote = false)
            }
        })

        // Load saved draft if edited, otherwise genuine starter scaffold code (never solution!)
        val initialText = mission.lastDraft?.takeIf { it.isNotBlank() } ?: mission.starterCode
        suppressDraftSave = true
        binding.etQuestCode.setText(initialText)
        binding.etQuestCode.setSelection(binding.etQuestCode.text.length)
        suppressDraftSave = false
        highlighter.highlightNow()

        buildQuickKeys()

        binding.btnCopyCode.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val code = binding.etQuestCode.text?.toString().orEmpty()
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("quest_mission.py", code))
            GlassToast.show(requireContext(), "Code copied")
        }

        binding.btnQuestReset.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetConfirmDialog()
        }

        binding.btnQuestHint.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showHintDialog(mission)
        }

        binding.btnRunQuest.setOnClickListener {
            if (!isRunning) runMission()
        }

        applyIdleState()
    }

    private fun updateLineNumbers(lineCount: Int) {
        val b = _binding ?: return
        val count = lineCount.coerceAtLeast(1)
        b.tvEditorLineCount.text = if (count == 1) "1 line" else "$count lines"
        b.tvLineNumbers.text = (1..count).joinToString("\n")
    }

    private fun buildQuickKeys() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        binding.codingQuickKeysRow.removeAllViews()

        quickKeys.forEach { (insert, label) ->
            binding.codingQuickKeysRow.addView(TextView(ctx).apply {
                text = label
                textSize = 12.5f
                typeface = Typeface.MONOSPACE
                setTextColor(onSurface)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                isClickable = true
                isFocusable = true
                gravity = Gravity.CENTER
                setPadding((13 * d).toInt(), (7 * d).toInt(), (13 * d).toInt(), (7 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (34 * d).toInt()
                ).apply { marginEnd = (7 * d).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    insertAtCursor(insert)
                }
            })
        }
    }

    private fun insertAtCursor(snippet: String) {
        val et = _binding?.etQuestCode ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        val editable = et.text ?: return
        editable.replace(minOf(start, end), maxOf(start, end), snippet)
        val newCursor = minOf(start, end) + if (snippet == "f\"\"") 2 else snippet.length
        et.setSelection(newCursor.coerceIn(0, editable.length))
        et.requestFocus()
    }

    private fun applyIdleState() {
        runStatus = CodeQuestRunStatus.IDLE
        val b = _binding ?: return
        b.tvQuestIdleCue.visibility = View.VISIBLE
        b.questResultCard.visibility = View.GONE
        b.pbRunQuest.visibility = View.GONE
        b.tvRunQuestLabel.text = "Run Mission"
        b.btnRunQuest.isEnabled = true
        b.btnRunQuest.alpha = 1f
    }

    private fun runMission() {
        val b = _binding ?: return
        val code = b.etQuestCode.text?.toString().orEmpty()
        isRunning = true
        runStatus = CodeQuestRunStatus.RUNNING
        b.btnRunQuest.isEnabled = false
        b.btnRunQuest.alpha = 0.72f
        b.pbRunQuest.visibility = View.VISIBLE
        b.tvRunQuestLabel.text = "Running your code..."
        b.tvQuestIdleCue.visibility = View.GONE
        b.questResultCard.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            val result = Stage2Repository.runCodeQuestMission(missionId, code)
            if (_binding == null || !isAdded) return@launch
            isRunning = false
            binding.btnRunQuest.isEnabled = true
            binding.btnRunQuest.alpha = 1f
            binding.pbRunQuest.visibility = View.GONE
            binding.tvRunQuestLabel.text = "Run Mission"
            renderResult(result)
        }
    }

    private fun renderResult(result: CodeQuestRunResult) {
        val b = _binding ?: return
        runStatus = result.status
        b.tvQuestIdleCue.visibility = View.GONE
        b.questResultCard.visibility = View.VISIBLE

        val green = Color.parseColor("#22C55E")
        val amber = Color.parseColor("#F59E0B")
        val coral = Color.parseColor("#F87171")

        when (result.status) {
            CodeQuestRunStatus.PASSED -> {
                Haptics.confirm(b.questResultCard)
                ConfettiBurstView.trigger(b.btnRunQuest)
                b.tvResultTitle.text = "Mission Cleared!"
                b.tvResultTitle.setTextColor(green)
                b.tvResultBadge.visibility = View.VISIBLE
                b.tvResultBadge.text = if (result.xpAwarded > 0) {
                    "+${result.xpAwarded} XP earned"
                } else {
                    "Already cleared"
                }
                b.tvResultBadge.setTextColor(green)
                b.tvResultFeedback.text = if (result.xpAwarded > 0) {
                    "Your output passed all checks and unlocked the next level."
                } else {
                    "Replay passed! No duplicate XP awarded."
                }
                b.resultComparisonContainer.visibility = View.VISIBLE
                b.tvResultStdout.text = result.stdout.ifBlank { "(empty)" }
                b.tvResultExpectedLabel.visibility = View.VISIBLE
                b.tvResultExpected.visibility = View.VISIBLE
                b.tvResultExpected.text = result.expectedOutput

                b.btnResultSecondary.visibility = View.VISIBLE
                b.btnResultSecondary.text = "Edit Code"
                b.btnResultSecondary.setOnClickListener {
                    b.etQuestCode.requestFocus()
                }
                val nextId = result.nextMissionId
                val nextMission = nextId?.let { Stage2Repository.findQuestMission(it) }
                b.btnResultPrimary.visibility = View.VISIBLE
                if (nextMission != null) {
                    b.btnResultPrimary.text = "Next Mission"
                    b.btnResultPrimary.setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        val containerId = (requireView().parent as ViewGroup).id
                        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                            .replace(
                                containerId,
                                CodeQuestBriefingFragment.newInstance(
                                    nextMission.missionId,
                                    nextMission.levelNumber,
                                    nextMission.worldName
                                )
                            )
                            .addToBackStack("code_quest_briefing_${nextMission.missionId}")
                            .commit()
                    }
                } else {
                    b.btnResultPrimary.text = "Back to Quests"
                    b.btnResultPrimary.setOnClickListener {
                        Haptics.nav(it, dragging = false)
                        parentFragmentManager.popBackStack(
                            "CodeQuestFragment",
                            0
                        )
                    }
                }
            }

            CodeQuestRunStatus.FAILED -> {
                b.tvResultTitle.text = "Output Doesn't Match"
                b.tvResultTitle.setTextColor(amber)
                b.tvResultBadge.visibility = View.GONE
                b.tvResultFeedback.text = result.feedback
                b.resultComparisonContainer.visibility = View.VISIBLE
                b.tvResultStdout.text = result.stdout.ifBlank { "(no output)" }
                b.tvResultExpectedLabel.visibility = View.VISIBLE
                b.tvResultExpected.visibility = View.VISIBLE
                b.tvResultExpected.text = result.expectedOutput

                b.btnResultSecondary.visibility = View.GONE
                b.btnResultPrimary.visibility = View.VISIBLE
                b.btnResultPrimary.text = "Try Again"
                b.btnResultPrimary.setOnClickListener {
                    b.etQuestCode.requestFocus()
                }
            }

            else -> {
                val label = buildString {
                    append(result.errorType ?: "Execution Error")
                    if (result.lineNumber != null) append(" • Line ${result.lineNumber}")
                }
                b.tvResultTitle.text = label
                b.tvResultTitle.setTextColor(coral)
                b.tvResultBadge.visibility = View.GONE
                b.tvResultFeedback.text = result.feedback
                b.resultComparisonContainer.visibility = if (result.stdout.isNotBlank()) View.VISIBLE else View.GONE
                b.tvResultStdout.text = result.stdout
                b.tvResultExpectedLabel.visibility = View.GONE
                b.tvResultExpected.visibility = View.GONE

                b.btnResultSecondary.visibility = View.GONE
                b.btnResultPrimary.visibility = View.VISIBLE
                b.btnResultPrimary.text = "Try Again"
                b.btnResultPrimary.setOnClickListener {
                    b.etQuestCode.requestFocus()
                }
            }
        }

        b.scrollQuestWorkspace.post {
            _binding?.scrollQuestWorkspace?.smoothScrollTo(0, b.questResultCard.bottom)
        }
    }

    private fun showHintDialog(mission: CodeQuestMission) {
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
            text = "Mission Hint"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        card.addView(TextView(ctx).apply {
            text = if (mission.hints.isEmpty()) "Break the problem down step by step."
            else mission.hints.joinToString("\n\n") { "• $it" }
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
            text = "Reset to starter code?"
            textSize = 17.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        card.addView(TextView(ctx).apply {
            text = "Your current edits for this mission will be cleared."
            textSize = 13f
            setTextColor(secondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
        })
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (18 * d).toInt() }
        }
        btnRow.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(DesignR.drawable.bg_glass_pill)
            setPadding((16 * d).toInt(), (9 * d).toInt(), (16 * d).toInt(), (9 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(TextView(ctx).apply {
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
                val starter = Stage2Repository.resetQuestDraft(missionId)
                suppressDraftSave = true
                binding.etQuestCode.setText(starter)
                binding.etQuestCode.setSelection(starter.length)
                suppressDraftSave = false
                applyIdleState()
                GlassToast.show(ctx, "Starter code restored")
            }
        })
        card.addView(btnRow)
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout((resources.displayMetrics.widthPixels - (40 * d).toInt()).coerceAtLeast((260 * d).toInt()), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dialog.show()
    }

    override fun onPause() {
        super.onPause()
        val code = _binding?.etQuestCode?.text?.toString()
        if (code != null && missionId.isNotBlank()) {
            Stage2Repository.saveQuestDraft(missionId, code, syncRemote = true)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_MISSION_ID = "arg_mission_id"
        const val ARG_TOP_TITLE = "arg_top_title"

        fun newInstance(missionId: String, worldName: String) =
            CodeQuestWorkspaceFragment().apply {
                arguments = bundleOf(
                    ARG_MISSION_ID to missionId,
                    ARG_TOP_TITLE to worldName
                )
            }
    }
}
