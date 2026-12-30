package com.edusync.feature.stage2.quest

import android.graphics.Color
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.widget.EditText
import java.util.regex.Pattern

/**
 * Lightweight regex-based Python syntax highlighter for the mobile Code Quest editor.
 *
 * Strictly uses ForegroundColorSpan only (zero layout recalculation) and guards against
 * re-entrant watcher updates while preserving cursor selection for smooth 60fps typing on
 * low-RAM Android devices.
 */
class PythonSyntaxHighlighter(
    private val editText: EditText,
    private val onTextStatsChanged: ((lineCount: Int) -> Unit)? = null
) : TextWatcher {

    private var updating = false

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

    override fun afterTextChanged(s: Editable?) {
        if (updating || s == null) return
        updating = true
        try {
            applyHighlighting(s)
            val lines = if (s.isEmpty()) 1 else s.count { it == '\n' } + 1
            onTextStatsChanged?.invoke(lines)
        } finally {
            updating = false
        }
    }

    fun highlightNow() {
        val editable = editText.text ?: return
        afterTextChanged(editable)
    }

    private fun applyHighlighting(editable: Editable) {
        val oldSpans = editable.getSpans(0, editable.length, QuestColorSpan::class.java)
        for (span in oldSpans) {
            editable.removeSpan(span)
        }

        val text = editable.toString()
        if (text.isEmpty()) return

        // Numbers
        colorMatches(editable, NUM_PATTERN, COLOR_NUMBER)
        // Built-ins
        colorMatches(editable, BUILTIN_PATTERN, COLOR_BUILTIN)
        // Keywords
        colorMatches(editable, KEYWORD_PATTERN, COLOR_KEYWORD)
        // Strings (single/double/f-strings)
        colorMatches(editable, STRING_PATTERN, COLOR_STRING)
        // Comments always win last
        colorMatches(editable, COMMENT_PATTERN, COLOR_COMMENT)
    }

    private fun colorMatches(editable: Editable, pattern: Pattern, color: Int) {
        val m = pattern.matcher(editable)
        while (m.find()) {
            editable.setSpan(
                QuestColorSpan(color),
                m.start(),
                m.end(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private class QuestColorSpan(color: Int) : ForegroundColorSpan(color)

    companion object {
        private val COLOR_KEYWORD = Color.parseColor("#60A5FA")  // Luminous Cobalt/Blue
        private val COLOR_BUILTIN = Color.parseColor("#38BDF8")  // EduSync Cyan
        private val COLOR_STRING = Color.parseColor("#34D399")   // Soft Emerald
        private val COLOR_NUMBER = Color.parseColor("#FBBF24")   // Warm Amber
        private val COLOR_COMMENT = Color.parseColor("#64748B")  // Muted Slate

        private val KEYWORD_PATTERN = Pattern.compile(
            "\\b(def|return|if|elif|else|for|while|in|break|continue|pass|import|from|as|and|or|not|True|False|None|class|try|except|finally|with|lambda|yield|range)\\b"
        )
        private val BUILTIN_PATTERN = Pattern.compile(
            "\\b(print|len|int|str|float|bool|list|dict|set|tuple|sum|min|max|abs|input|type|enumerate|zip|sorted)\\b"
        )
        private val NUM_PATTERN = Pattern.compile("\\b\\d+(\\.\\d+)?\\b")
        private val STRING_PATTERN = Pattern.compile("([fFrRbB]?\"(?:\\\\.|[^\"\\\\])*\"|[fFrRbB]?'(?:\\\\.|[^'\\\\])*')")
        private val COMMENT_PATTERN = Pattern.compile("#[^\\n]*")
    }
}
