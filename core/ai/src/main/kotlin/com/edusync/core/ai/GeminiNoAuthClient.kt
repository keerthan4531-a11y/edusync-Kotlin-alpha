package com.edusync.core.ai

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.UUID

/**
 * Direct Zero-Auth Gemini 3.7 Flash client ported from `gemini-nexus-service/src/noauth_provider.js`.
 * Pure Kotlin (no org.json dependency) so it compiles in `:core:ai` JVM module and runs directly on Android.
 */
internal object GeminiNoAuthClient {

    const val ENDPOINT_BASE =
        "https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate"
    private const val APP_URL = "https://gemini.google.com/app"
    private const val FALLBACK_BL = "boq_assistant-bard-web-server_20260921.20_p0"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
    private val BL_REGEX = Regex("boq_assistant-bard-web-server_\\d+\\.\\d+_p\\d+")

    @Volatile
    private var cachedBl: String = FALLBACK_BL

    @Volatile
    private var blExpiresAt: Long = 0L

    private fun getBuildLabel(): String {
        val now = System.currentTimeMillis()
        if (now < blExpiresAt && cachedBl.isNotBlank()) return cachedBl
        var conn: HttpURLConnection? = null
        try {
            conn = (URI.create(APP_URL).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode in 200..299) {
                val html = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                val match = BL_REGEX.find(html)?.value
                if (!match.isNullOrBlank()) {
                    cachedBl = match
                    blExpiresAt = now + 3_600_000L
                    return cachedBl
                }
            }
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }
        blExpiresAt = now + 30_000L
        return cachedBl
    }

    private fun quoteJson(s: String): String = buildString(s.length + 16) {
        append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
        append('"')
    }

    private fun buildFormBody(prompt: String): String {
        val slots = Array(102) { "null" }
        slots[0] = "[${quoteJson(prompt)},0,null,null,null,null,0]"
        slots[1] = "[\"en\"]"
        slots[2] = "[\"\",\"\",\"\",null,null,null,null,null,null,\"\"]"
        slots[6] = "[0]"
        slots[7] = "1"
        slots[10] = "1"
        slots[11] = "0"
        slots[17] = "[[4]]"
        slots[18] = "0"
        slots[27] = "1"
        slots[30] = "[4]"
        slots[41] = "[2]"
        slots[53] = "0"
        slots[59] = quoteJson(UUID.randomUUID().toString())
        slots[61] = "[]"
        slots[68] = "1"
        slots[79] = "1" // gemini-3.7-flash mode=1

        val innerJson = slots.joinToString(prefix = "[", postfix = "]", separator = ",")
        val outerJson = "[null,${quoteJson(innerJson)}]"
        return "f.req=" + URLEncoder.encode(outerJson, "UTF-8")
    }

    fun generate(
        systemPrompt: String,
        userPrompt: String,
        timeoutMs: Int = 25000,
        onUpdate: ((String) -> Unit)? = null
    ): OpenAiHttpClient.HttpCallResult {
        val start = System.currentTimeMillis()
        val combinedPrompt = if (systemPrompt.isNotBlank()) {
            "$systemPrompt\n\n$userPrompt"
        } else {
            userPrompt
        }

        val bl = getBuildLabel()
        val reqId = (System.currentTimeMillis() % 1_000_000L).toString()
        val primaryUrl = "$ENDPOINT_BASE?bl=${URLEncoder.encode(bl, "UTF-8")}&hl=en&_reqid=$reqId&rt=c"
        val backupUrl = "$ENDPOINT_BASE?rt=c"
        val body = buildFormBody(combinedPrompt)

        val primary = executeStreamGenerate(primaryUrl, body, timeoutMs, start, onUpdate)
        if (primary.success) return primary

        val backup = executeStreamGenerate(backupUrl, body, timeoutMs, start, onUpdate)
        return if (backup.success) backup else primary
    }

    private fun executeStreamGenerate(
        urlStr: String,
        body: String,
        timeoutMs: Int,
        start: Long,
        onUpdate: ((String) -> Unit)?
    ): OpenAiHttpClient.HttpCallResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URI.create(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Origin", "https://gemini.google.com")
                setRequestProperty("Referer", "https://gemini.google.com/app")
                setRequestProperty("X-Same-Domain", "1")
                setRequestProperty("User-Agent", USER_AGENT)
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }

            val status = conn.responseCode
            if (status !in 200..299) {
                val latency = System.currentTimeMillis() - start
                return OpenAiHttpClient.HttpCallResult(false, "", "HTTP $status from Gemini", latency)
            }

            var latestText = ""
            var lastEmitted = ""
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (trimmed.isEmpty() || trimmed == ")]}'" || trimmed.all { it.isDigit() }) continue
                    if (!trimmed.startsWith("[")) continue
                    val candidateText = extractCandidateFromRpcLine(trimmed)
                    if (!candidateText.isNullOrBlank()) {
                        latestText = cleanSnapshot(candidateText)
                        if (onUpdate != null && latestText != lastEmitted) {
                            lastEmitted = latestText
                            onUpdate(latestText)
                        }
                    }
                }
            }

            val latency = System.currentTimeMillis() - start
            if (latestText.isBlank()) {
                OpenAiHttpClient.HttpCallResult(false, "", "Empty response from Gemini 3.7 Flash", latency)
            } else {
                OpenAiHttpClient.HttpCallResult(true, latestText.trim(), "", latency)
            }
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            OpenAiHttpClient.HttpCallResult(
                false,
                "",
                "${e.javaClass.simpleName}: ${e.message ?: "Gemini request failed"}",
                latency
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Extracts the candidate text from a `wrb.fr` RPC line without external JSON libraries.
     * In Gemini's RPC envelope: `[["wrb.fr", null, "<innerJson>", ...]]` where `innerJson`
     * contains `[[["rc_...", ["<response text>"], ...]]]`.
     */
    private fun extractCandidateFromRpcLine(line: String): String? {
        val rows = parseJsonArray(line) ?: return null
        for (row in rows) {
            val rowArr = row as? List<*> ?: continue
            if (rowArr.firstOrNull() != "wrb.fr") continue
            val payloadStr = rowArr.getOrNull(2) as? String ?: continue
            val inner = parseJsonArray(payloadStr) ?: continue
            val candidates = inner.getOrNull(4) as? List<*> ?: continue
            for (cand in candidates) {
                val part = cand as? List<*> ?: continue
                val textList = part.getOrNull(1) as? List<*> ?: continue
                val text = textList.firstOrNull() as? String
                if (!text.isNullOrBlank()) return text
            }
        }
        return null
    }

    private fun cleanSnapshot(raw: String): String {
        return raw.replace(Regex("http://googleusercontent\\.com/\\S+"), "").trim()
    }

    // Minimal recursive-descent JSON array/value parser for pure-JVM Kotlin
    private fun parseJsonArray(json: String): List<Any?>? {
        val p = JsonParser(json)
        return p.parseValue() as? List<Any?>
    }

    private class JsonParser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) return null
            return when (val c = s[pos]) {
                '[' -> parseArray()
                '{' -> parseObject()
                '"' -> parseString()
                't' -> { pos += 4; true }
                'f' -> { pos += 5; false }
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else {
                    if (pos < s.length && s[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = HashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < s.length && s[pos] == ':') pos++
                map[key] = parseValue()
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else {
                    if (pos < s.length && s[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '"') break
                if (c == '\\' && pos < s.length) {
                    when (val esc = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= s.length) {
                                val code = s.substring(pos, pos + 4).toIntOrNull(16)
                                if (code != null) sb.append(code.toChar())
                                pos += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): String {
            val start = pos
            while (pos < s.length && s[pos] !in charArrayOf(',', ']', '}', ' ', '\t', '\n', '\r')) {
                pos++
            }
            return s.substring(start, pos)
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}
