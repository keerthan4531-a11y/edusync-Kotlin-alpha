package com.edusync.core.designsystem

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/**
 * Lightweight Android Markdown-to-Spannable renderer for AI responses.
 * Supports headings (#/##/###), bold (**...**), italic (*...*), inline code (`...`),
 * bullet lists (- / *), horizontal rules (---), and strips raw emojis cleanly.
 */
object MarkdownFormatter {

    fun format(raw: String, accentColor: Int): CharSequence {
        val sanitized = sanitizeEmojis(raw)
        val out = SpannableStringBuilder()
        val lines = sanitized.lines()

        lines.forEachIndexed { idx, rawLine ->
            val trimmed = rawLine.trimEnd()
            val t = trimmed.trim()

            when {
                t == "---" || t == "***" || t == "___" -> {
                    // Subtle divider spacing
                    if (out.isNotEmpty() && !out.endsWith("\n\n")) {
                        out.append("\n")
                    }
                }
                t.startsWith("### ") -> {
                    appendStyledLine(out, t.removePrefix("### ").trim(), accentColor, 1.08f, bold = true)
                }
                t.startsWith("## ") -> {
                    appendStyledLine(out, t.removePrefix("## ").trim(), accentColor, 1.14f, bold = true)
                }
                t.startsWith("# ") -> {
                    appendStyledLine(out, t.removePrefix("# ").trim(), accentColor, 1.20f, bold = true)
                }
                t.startsWith("- ") || t.startsWith("* ") -> {
                    out.append("  • ")
                    appendInlineMarkdown(out, t.substring(2).trim())
                }
                else -> {
                    appendInlineMarkdown(out, trimmed)
                }
            }

            if (idx < lines.lastIndex) {
                out.append('\n')
            }
        }
        return out
    }

    private fun appendStyledLine(
        out: SpannableStringBuilder,
        text: String,
        accentColor: Int,
        scale: Float,
        bold: Boolean
    ) {
        val start = out.length
        appendInlineMarkdown(out, text)
        val end = out.length
        if (end > start) {
            if (bold) out.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(RelativeSizeSpan(scale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(ForegroundColorSpan(accentColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun appendInlineMarkdown(out: SpannableStringBuilder, text: String) {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val close = text.indexOf("**", i + 2)
                    if (close != -1) {
                        val s = out.length
                        out.append(text.substring(i + 2, close))
                        out.setSpan(StyleSpan(Typeface.BOLD), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = close + 2
                    } else {
                        out.append(text.substring(i + 2))
                        break
                    }
                }
                text[i] == '*' -> {
                    val close = text.indexOf('*', i + 1)
                    if (close != -1 && close > i + 1) {
                        val s = out.length
                        out.append(text.substring(i + 1, close))
                        out.setSpan(StyleSpan(Typeface.ITALIC), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = close + 1
                    } else {
                        out.append(text[i])
                        i++
                    }
                }
                text[i] == '`' -> {
                    val close = text.indexOf('`', i + 1)
                    if (close != -1 && close > i + 1) {
                        val s = out.length
                        out.append(text.substring(i + 1, close))
                        out.setSpan(TypefaceSpan("monospace"), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = close + 1
                    } else {
                        out.append(text[i])
                        i++
                    }
                }
                else -> {
                    out.append(text[i])
                    i++
                }
            }
        }
    }

    private fun sanitizeEmojis(input: String): String {
        val replaced = input
            .replace("✅", "[Correct]")
            .replace("✔️", "[Correct]")
            .replace("❌", "[Wrong]")
            .replace("⚠️", "[Note]")
            .replace("💡", "[Tip]")
        val sb = StringBuilder(replaced.length)
        var i = 0
        while (i < replaced.length) {
            val cp = Character.codePointAt(replaced, i)
            val charCount = Character.charCount(cp)
            val isEmoji = cp in 0x1F300..0x1FAFF ||
                cp in 0x2600..0x27BF ||
                cp == 0xFE0F ||
                cp == 0x200D
            if (!isEmoji) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString()
    }
}
