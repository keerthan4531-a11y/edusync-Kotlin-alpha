package com.edusync.feature.stage2.playground

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextWatcher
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
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.PlaygroundOutputStatus
import com.edusync.core.model.PlaygroundRunResult
import com.edusync.feature.stage2.databinding.FragmentCodePlaygroundBinding
import kotlinx.coroutines.launch
import java.util.regex.Pattern

/**
 * Clean Stage 2 -> Code Playground multi-language sandbox (`Python | JavaScript | C++`).
 *
 * - Single `< | Playground | Runs: N` top bar (calm muted glass pill).
 * - Balanced 3-segment tabs preserving separate per-language drafts & stdin across switches.
 * - Real filenames (`main.py` / `main.js` / `main.cpp`), line numbers, lightweight syntax
 *   highlighting, quick-insert keys, Templates / Copy / Reset, and collapsible `Input (stdin)`.
 * - Truthful `IDLE | RUNNING | SUCCESS | ERROR | UNAVAILABLE` output console (zero green idle
 *   dot or `$ ` prefix) executing live via backend/Wandbox/Codapi.
 */
class CodePlaygroundFragment : Fragment() {

    private var _binding: FragmentCodePlaygroundBinding? = null
    private val binding get() = _binding!!

    private var lang: String = "python"
    private var stdinExpanded = false
    private var isRunning = false
    private var suppressTextEvents = false
    private var lastRawOutputForCopy: String = ""

    private val pythonKeys = listOf(
        "    " to "Tab", "(" to "(", ")" to ")", "[" to "[", "]" to "]",
        "'" to "'", "\"" to "\"", ":" to ":", "=" to "=", "print(" to "print",
        "for " to "for", "if " to "if"
    )
    private val jsKeys = listOf(
        "  " to "Tab", "(" to "(", ")" to ")", "{" to "{", "}" to "}",
        ";" to ";", "=>" to "=>", "=" to "=", "'" to "'",
        "console.log(" to "console.log", "let " to "let"
    )
    private val cppKeys = listOf(
        "    " to "Tab", "(" to "(", ")" to ")", "{" to "{", "}" to "}",
        ";" to ";", "<<" to "<<", ">>" to ">>", "#include " to "#include",
        "std::cout" to "std::cout"
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodePlaygroundBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackPlayground,
            minBottomDp = 164
        )
        binding.btnBackPlayground.setOnClickListener { parentFragmentManager.popBackStack() }

        val session = Stage2Repository.playgroundSession
        lang = session.selectedLang.ifBlank { "python" }
        stdinExpanded = session.stdinExpanded
        binding.tvPlaygroundRuns.text = "Runs: ${Stage2Repository.getPlaygroundRunsCount()}"

        binding.etPlaygroundCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressTextEvents || s == null) return
                Stage2Repository.savePlaygroundDraft(lang, s.toString(), persistNow = false)
                updateLineNumbers(s.toString())
                applySyntaxSpans(s)
            }
        })

        binding.etPgStdin.setText(session.stdinText)
        binding.etPgStdin.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                Stage2Repository.playgroundSession = Stage2Repository.playgroundSession.copy(
                    stdinText = s?.toString().orEmpty()
                )
            }
        })
        applyStdinVisibility(stdinExpanded)
        binding.pgStdinToggle.setOnClickListener {
            Haptics.nav(it, dragging = false)
            stdinExpanded = !stdinExpanded
            applyStdinVisibility(stdinExpanded)
            Stage2Repository.playgroundSession = Stage2Repository.playgroundSession.copy(
                stdinExpanded = stdinExpanded
            )
        }

        binding.tabPgPython.setOnClickListener { selectLang("python") }
        binding.tabPgJs.setOnClickListener { selectLang("javascript") }
        binding.tabPgCpp.setOnClickListener { selectLang("cpp") }

        binding.btnPgTemplates.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showTemplatesDialog()
        }
        binding.btnPgCopyCode.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val txt = binding.etPlaygroundCode.text?.toString().orEmpty()
            copyToClipboard("EduSync Code", txt)
            GlassToast.show(requireContext(), "Copied")
        }
        binding.btnPgResetCode.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showResetDialog()
        }
        binding.btnRunPlayground.setOnClickListener {
            if (!isRunning) executeCurrentCode()
        }
        binding.btnPgCopyOutput.setOnClickListener {
            Haptics.nav(it, dragging = false)
            if (lastRawOutputForCopy.isNotEmpty()) {
                copyToClipboard("EduSync Output", lastRawOutputForCopy)
                GlassToast.show(requireContext(), "Output copied")
            }
        }
        binding.btnPgClearOutput.setOnClickListener {
            Haptics.nav(it, dragging = false)
            Stage2Repository.playgroundSession = Stage2Repository.playgroundSession.copy(lastResult = null)
            renderIdleOutput()
        }

        selectLang(lang, saveCurrentFirst = false)
        val cachedRes = Stage2Repository.playgroundSession.lastResult
        if (cachedRes != null) renderOutput(cachedRes) else renderIdleOutput()
    }

    override fun onPause() {
        val code = _binding?.etPlaygroundCode?.text?.toString()
        if (code != null) {
            Stage2Repository.savePlaygroundDraft(lang, code, persistNow = true)
        }
        Stage2Repository.playgroundSession = Stage2Repository.playgroundSession.copy(
            selectedLang = lang,
            stdinText = _binding?.etPgStdin?.text?.toString().orEmpty(),
            stdinExpanded = stdinExpanded
        )
        super.onPause()
    }

    private fun selectLang(nextLang: String, saveCurrentFirst: Boolean = true) {
        val b = _binding ?: return
        if (saveCurrentFirst && nextLang != lang) {
            Haptics.nav(b.pgLangTabsRow, dragging = false)
            Stage2Repository.savePlaygroundDraft(lang, b.etPlaygroundCode.text?.toString().orEmpty(), persistNow = false)
        }
        lang = nextLang
        Stage2Repository.playgroundSession = Stage2Repository.playgroundSession.copy(selectedLang = lang)

        val ctx = context ?: return
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        val muted = Color.parseColor("#CBD5E1")
        listOf(
            b.tabPgPython to "python",
            b.tabPgJs to "javascript",
            b.tabPgCpp to "cpp"
        ).forEach { (tab, key) ->
            val selected = key == lang
            tab.setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else android.R.color.transparent)
            tab.setTextColor(if (selected) onInverse else muted)
        }

        b.tvPgFilename.text = when (lang) {
            "javascript" -> "JavaScript • main.js"
            "cpp" -> "C++ • main.cpp"
            else -> "Python • main.py"
        }
        b.etPlaygroundCode.hint = when (lang) {
            "javascript", "cpp" -> "// Write your code here..."
            else -> "# Write your code here..."
        }

        val draft = Stage2Repository.getPlaygroundDraft(lang)
        suppressTextEvents = true
        b.etPlaygroundCode.setText(draft)
        b.etPlaygroundCode.text?.let { applySyntaxSpans(it) }
        suppressTextEvents = false
        updateLineNumbers(draft)
        buildQuickKeys(lang)
    }

    private fun filenameOnly(): String = when (lang) {
        "javascript" -> "main.js"
        "cpp" -> "main.cpp"
        else -> "main.py"
    }

    private fun displayLangName(): String = when (lang) {
        "javascript" -> "JavaScript"
        "cpp" -> "C++"
        else -> "Python"
    }

    private fun applyStdinVisibility(expanded: Boolean) {
        val b = _binding ?: return
        b.etPgStdin.visibility = if (expanded) View.VISIBLE else View.GONE
        b.tvPgStdinToggleLabel.text = if (expanded) "▾  Input (stdin) — optional" else "▸  Input (stdin) — optional"
    }

    private fun buildQuickKeys(activeLang: String) {
        val b = _binding ?: return
        val ctx = context ?: return
        val row = b.pgQuickKeysRow
        row.removeAllViews()
        val d = resources.displayMetrics.density
        val keys = when (activeLang) {
            "javascript" -> jsKeys
            "cpp" -> cppKeys
            else -> pythonKeys
        }
        keys.forEach { (insertText, label) ->
            row.addView(TextView(ctx).apply {
                text = label
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#E2E8F0"))
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                val hPad = (11f * d).toInt()
                setPadding(hPad, 0, hPad, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (32f * d).toInt()
                ).apply { marginEnd = (6f * d).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    val ed = _binding?.etPlaygroundCode ?: return@setOnClickListener
                    val s = ed.selectionStart.coerceAtLeast(0)
                    val e = ed.selectionEnd.coerceAtLeast(0)
                    ed.text?.replace(minOf(s, e), maxOf(s, e), insertText)
                }
            })
        }
    }

    private fun updateLineNumbers(code: String) {
        val lines = code.lines().size.coerceAtLeast(1)
        _binding?.tvPgLineNumbers?.text = (1..lines).joinToString("\n")
    }

    private fun applySyntaxSpans(editable: Editable) {
        val old = editable.getSpans(0, editable.length, ForegroundColorSpan::class.java)
        old.forEach { editable.removeSpan(it) }
        val text = editable.toString()

        val kwPattern = when (lang) {
            "javascript" -> Pattern.compile("\\b(const|let|var|function|return|for|while|if|else|true|false|null|require|new|class|async|await)\\b")
            "cpp" -> Pattern.compile("\\b(#include|int|double|float|char|void|bool|return|for|while|if|else|using|namespace|std|class|struct|true|false|nullptr|const|auto)\\b")
            else -> Pattern.compile("\\b(def|return|for|in|if|else|elif|and|or|not|True|False|None|import|from|while|break|continue|class)\\b")
        }
        val builtinPattern = when (lang) {
            "javascript" -> Pattern.compile("\\b(console|log|Math|Array|JSON|parseInt|parseFloat|fs|readFileSync)\\b")
            "cpp" -> Pattern.compile("\\b(cout|cin|getline|endl|string|vector|map|set|main)\\b")
            else -> Pattern.compile("\\b(print|len|range|int|str|bool|type|sum|list|dict|set|float|input)\\b")
        }
        val numPattern = Pattern.compile("\\b\\d+\\b")
        val strPattern = Pattern.compile("('[^']*'|\"[^\"]*\"|`[^`]*`)")
        val commentPattern = when (lang) {
            "javascript", "cpp" -> Pattern.compile("//[^\\n]*")
            else -> Pattern.compile("#[^\\n]*")
        }

        fun paint(p: Pattern, hex: String) {
            val m = p.matcher(text)
            val c = Color.parseColor(hex)
            while (m.find()) {
                editable.setSpan(ForegroundColorSpan(c), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        paint(numPattern, "#F59E0B")
        paint(builtinPattern, "#38BDF8")
        paint(kwPattern, "#C084FC")
        paint(strPattern, "#34D399")
        paint(commentPattern, "#64748B")
    }

    private fun executeCurrentCode() {
        val b = _binding ?: return
        val code = b.etPlaygroundCode.text?.toString().orEmpty()
        val stdin = b.etPgStdin.text?.toString().orEmpty()

        isRunning = true
        b.btnRunPlayground.isEnabled = false
        b.btnRunPlayground.alpha = 0.7f
        b.pbPgRunning.visibility = View.VISIBLE
        b.tvPgRunLabel.text = "Running..."
        renderRunningOutput()

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.runPlaygroundCode(lang, code, stdin)
            if (_binding == null || !isAdded) return@launch
            isRunning = false
            val vb = _binding!!
            vb.btnRunPlayground.isEnabled = true
            vb.btnRunPlayground.alpha = 1f
            vb.pbPgRunning.visibility = View.GONE
            vb.tvPgRunLabel.text = "▶  Run Code"
            vb.tvPlaygroundRuns.text = "Runs: ${res.runsCount}"
            renderOutput(res)
            vb.scrollPlayground.post {
                _binding?.let { sv -> sv.scrollPlayground.smoothScrollTo(0, sv.pgOutputCard.top) }
            }
        }
    }

    private fun renderIdleOutput() {
        val b = _binding ?: return
        lastRawOutputForCopy = ""
        b.tvPgStatusBadge.visibility = View.GONE
        b.tvPgTimeBadge.visibility = View.GONE
        b.btnPgCopyOutput.visibility = View.GONE
        b.btnPgClearOutput.visibility = View.GONE
        b.tvPgWarnings.visibility = View.GONE
        b.tvPlaygroundOutput.text = "Tap Run Code to see your output here."
        b.tvPlaygroundOutput.setTextColor(Color.parseColor("#94A3B8"))
    }

    private fun renderRunningOutput() {
        val b = _binding ?: return
        b.tvPgStatusBadge.visibility = View.GONE
        b.tvPgTimeBadge.visibility = View.GONE
        b.btnPgCopyOutput.visibility = View.GONE
        b.btnPgClearOutput.visibility = View.GONE
        b.tvPgWarnings.visibility = View.GONE
        b.tvPlaygroundOutput.text = "Executing ${displayLangName()}..."
        b.tvPlaygroundOutput.setTextColor(Color.parseColor("#CBD5E1"))
    }

    private fun renderOutput(res: PlaygroundRunResult) {
        val b = _binding ?: return
        val green = Color.parseColor("#22C55E")
        val coral = Color.parseColor("#EF4444")
        val amber = Color.parseColor("#F59E0B")
        val slate = Color.parseColor("#94A3B8")

        b.tvPgWarnings.visibility = View.GONE
        b.btnPgClearOutput.visibility = View.VISIBLE

        if (res.executionTimeMs > 0L) {
            b.tvPgTimeBadge.visibility = View.VISIBLE
            b.tvPgTimeBadge.text = "${res.executionTimeMs} ms"
        } else {
            b.tvPgTimeBadge.visibility = View.GONE
        }

        when (res.status) {
            PlaygroundOutputStatus.IDLE -> renderIdleOutput()
            PlaygroundOutputStatus.RUNNING -> renderRunningOutput()
            PlaygroundOutputStatus.SUCCESS -> {
                b.tvPgStatusBadge.visibility = View.VISIBLE
                b.tvPgStatusBadge.text = "Exit 0"
                b.tvPgStatusBadge.setTextColor(green)
                b.tvPgStatusBadge.background = pillBg(ColorUtils.setAlphaComponent(green, 28), ColorUtils.setAlphaComponent(green, 96), 99f)

                val out = res.stdout.trimEnd('\n')
                if (out.isEmpty()) {
                    lastRawOutputForCopy = ""
                    b.btnPgCopyOutput.visibility = View.GONE
                    b.tvPlaygroundOutput.text = "(No output printed)"
                    b.tvPlaygroundOutput.setTextColor(slate)
                } else {
                    lastRawOutputForCopy = out
                    b.btnPgCopyOutput.visibility = View.VISIBLE
                    b.tvPlaygroundOutput.text = out
                    b.tvPlaygroundOutput.setTextColor(Color.parseColor("#E2E8F0"))
                }

                if (res.stderr.isNotBlank()) {
                    b.tvPgWarnings.visibility = View.VISIBLE
                    b.tvPgWarnings.text = "Warnings:\n${res.stderr.trim()}"
                }
            }
            PlaygroundOutputStatus.ERROR -> {
                b.tvPgStatusBadge.visibility = View.VISIBLE
                b.tvPgStatusBadge.text = res.errorType?.replace("([a-z])([A-Z])".toRegex(), "$1 $2") ?: "Exit ${res.exitCode}"
                b.tvPgStatusBadge.setTextColor(coral)
                b.tvPgStatusBadge.background = pillBg(ColorUtils.setAlphaComponent(coral, 28), ColorUtils.setAlphaComponent(coral, 100), 99f)

                val errText = listOfNotNull(
                    res.stderr.trim().takeIf { it.isNotEmpty() },
                    res.message?.trim()?.takeIf { it.isNotEmpty() && it != res.stderr.trim() }
                ).joinToString("\n").ifBlank { "Execution failed (Exit ${res.exitCode})." }
                lastRawOutputForCopy = errText
                b.btnPgCopyOutput.visibility = View.VISIBLE
                b.tvPlaygroundOutput.text = errText
                b.tvPlaygroundOutput.setTextColor(Color.parseColor("#FECACA"))
            }
            PlaygroundOutputStatus.UNAVAILABLE -> {
                b.tvPgStatusBadge.visibility = View.VISIBLE
                b.tvPgStatusBadge.text = "Unavailable"
                b.tvPgStatusBadge.setTextColor(amber)
                b.tvPgStatusBadge.background = pillBg(ColorUtils.setAlphaComponent(amber, 28), ColorUtils.setAlphaComponent(amber, 100), 99f)
                lastRawOutputForCopy = ""
                b.btnPgCopyOutput.visibility = View.GONE
                b.tvPlaygroundOutput.text = res.message ?: "${displayLangName()} runtime is currently unavailable on the server."
                b.tvPlaygroundOutput.setTextColor(Color.parseColor("#FDE68A"))
            }
        }
    }

    private fun showTemplatesDialog() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20f * d).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f * d
                setColor(Color.parseColor("#EC0F172A"))
                setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor("#33FFFFFF"))
            }
        }
        card.addView(TextView(ctx).apply {
            text = "${displayLangName()} Templates"
            textSize = 17.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12f * d).toInt() }
        })
        Stage2Repository.playgroundTemplates(lang).forEach { tpl ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((14f * d).toInt(), (11f * d).toInt(), (14f * d).toInt(), (11f * d).toInt())
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * d).toInt() }
                setOnClickListener {
                    dialog.dismiss()
                    val current = _binding?.etPlaygroundCode?.text?.toString().orEmpty().trim()
                    val def = Stage2Repository.defaultPlaygroundCode(lang).trim()
                    if (current.isNotEmpty() && current != def) {
                        showConfirmDialog(
                            title = "Load ${tpl.title}?",
                            body = "Replace your current edits in ${filenameOnly()} with this template?",
                            confirmLabel = "Replace"
                        ) { applyTemplate(tpl.code, tpl.sampleStdin) }
                    } else {
                        applyTemplate(tpl.code, tpl.sampleStdin)
                    }
                }
            }
            row.addView(TextView(ctx).apply {
                text = tpl.title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            row.addView(TextView(ctx).apply {
                text = tpl.subtitle
                textSize = 12f
                setTextColor(Color.parseColor("#94A3B8"))
            })
            card.addView(row)
        }
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun applyTemplate(code: String, sampleStdin: String) {
        val b = _binding ?: return
        suppressTextEvents = true
        b.etPlaygroundCode.setText(code)
        b.etPlaygroundCode.text?.let { applySyntaxSpans(it) }
        suppressTextEvents = false
        Stage2Repository.savePlaygroundDraft(lang, code, persistNow = true)
        updateLineNumbers(code)
        if (sampleStdin.isNotEmpty()) {
            stdinExpanded = true
            applyStdinVisibility(true)
            b.etPgStdin.setText(sampleStdin)
        }
        GlassToast.show(requireContext(), "Template loaded")
    }

    private fun showResetDialog() {
        showConfirmDialog(
            title = "Reset ${filenameOnly()}?",
            body = "Replace your current code with the starter snippet for ${displayLangName()}?",
            confirmLabel = "Reset"
        ) {
            val starter = Stage2Repository.defaultPlaygroundCode(lang)
            val b = _binding ?: return@showConfirmDialog
            suppressTextEvents = true
            b.etPlaygroundCode.setText(starter)
            b.etPlaygroundCode.text?.let { applySyntaxSpans(it) }
            suppressTextEvents = false
            Stage2Repository.savePlaygroundDraft(lang, starter, persistNow = true)
            updateLineNumbers(starter)
            GlassToast.show(requireContext(), "Reset complete")
        }
    }

    private fun showConfirmDialog(title: String, body: String, confirmLabel: String, onConfirm: () -> Unit) {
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
            text = confirmLabel
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#090D16"))
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            setPadding((20f * d).toInt(), (10f * d).toInt(), (20f * d).toInt(), (10f * d).toInt())
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        })
        card.addView(row)
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.86f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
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
        val code = _binding?.etPlaygroundCode?.text?.toString()
        if (code != null) {
            Stage2Repository.savePlaygroundDraft(lang, code, persistNow = true)
        }
        super.onDestroyView()
        _binding = null
    }
}
