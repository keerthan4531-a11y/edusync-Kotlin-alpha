package com.edusync.core.ai

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

internal object OpenAiHttpClient {

    data class HttpCallResult(
        val success: Boolean,
        val content: String,
        val error: String,
        val latencyMs: Long
    )

    fun postChatCompletion(
        endpoint: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        bearerToken: String = "",
        timeoutMs: Int = 20000
    ): HttpCallResult {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "EduSync-Android/1.0")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
            }

            val payload = buildString {
                append("{")
                append("\"model\":\"").append(escapeJson(model)).append("\",")
                append("\"stream\":false,")
                append("\"messages\":[")
                if (systemPrompt.isNotBlank()) {
                    append("{\"role\":\"system\",\"content\":\"").append(escapeJson(systemPrompt)).append("\"},")
                }
                append("{\"role\":\"user\",\"content\":\"").append(escapeJson(userPrompt)).append("\"}")
                append("]}")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            val latency = System.currentTimeMillis() - start

            if (status !in 200..299) {
                val apiErr = extractJsonString(body, "message") ?: body.take(180).ifBlank { "HTTP $status" }
                return HttpCallResult(false, "", "HTTP $status: $apiErr", latency)
            }

            val extracted = extractChatContent(body)
            if (extracted.isBlank()) {
                HttpCallResult(false, "", "Empty response body from $model", latency)
            } else {
                HttpCallResult(true, extracted.trim(), "", latency)
            }
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            HttpCallResult(false, "", "${e.javaClass.simpleName}: ${e.message ?: "Request failed"}", latency)
        } finally {
            conn?.disconnect()
        }
    }

    fun postImageGeneration(
        endpoint: String,
        model: String,
        prompt: String,
        bearerToken: String = "",
        timeoutMs: Int = 30000
    ): HttpCallResult {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "EduSync-Android/1.0")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
            }

            val payload = "{\"model\":\"${escapeJson(model)}\",\"prompt\":\"${escapeJson(prompt)}\"}"
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            val latency = System.currentTimeMillis() - start

            if (status !in 200..299) {
                val apiErr = extractJsonString(body, "message") ?: body.take(180).ifBlank { "HTTP $status" }
                return HttpCallResult(false, "", "HTTP $status: $apiErr", latency)
            }

            val imageUrl = extractJsonString(body, "url")
                ?: extractJsonString(body, "b64_json")
                ?: extractChatContent(body)
            if (imageUrl.isBlank()) {
                HttpCallResult(false, "", "No image URL returned", latency)
            } else {
                HttpCallResult(true, imageUrl, "", latency)
            }
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            HttpCallResult(false, "", "${e.javaClass.simpleName}: ${e.message ?: "Image request failed"}", latency)
        } finally {
            conn?.disconnect()
        }
    }

    fun generateViaAiHorde(prompt: String): HttpCallResult {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://aihorde.net/api/v2/generate/async")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", "0000000000")
                setRequestProperty("Client-Agent", "EduSync:1.0:android")
            }
            val payload = "{\"prompt\":\"${escapeJson(prompt)}\",\"params\":{\"width\":512,\"height\":512,\"steps\":16}}"
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                w.write(payload)
                w.flush()
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }
                .orEmpty()
            conn.disconnect()

            val jobId = extractJsonString(body, "id")
            if (code !in 200..299 || jobId.isNullOrBlank()) {
                return HttpCallResult(false, "", "AI Horde HTTP $code: ${body.take(120)}", System.currentTimeMillis() - start)
            }

            // Poll up to 45 seconds for the generated image URL
            for (attempt in 0 until 15) {
                Thread.sleep(3000)
                val pollConn = (URL("https://aihorde.net/api/v2/generate/status/$jobId").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Client-Agent", "EduSync:1.0:android")
                }
                val pollCode = pollConn.responseCode
                val pollBody = (if (pollCode in 200..299) pollConn.inputStream else pollConn.errorStream)
                    ?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }
                    .orEmpty()
                pollConn.disconnect()

                val imgUrl = extractJsonString(pollBody, "img")
                if (!imgUrl.isNullOrBlank()) {
                    return HttpCallResult(true, imgUrl, "", System.currentTimeMillis() - start)
                }
            }
            HttpCallResult(false, "", "AI Horde timed out waiting for worker", System.currentTimeMillis() - start)
        } catch (e: Exception) {
            HttpCallResult(false, "", "${e.javaClass.simpleName}: ${e.message ?: "AI Horde failed"}", System.currentTimeMillis() - start)
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractChatContent(raw: String): String {
        val trimmed = raw.trim()
        // Handle SSE stream responses if a proxy forces stream=true
        if (trimmed.contains("data:")) {
            val sb = StringBuilder()
            for (line in trimmed.lineSequence()) {
                val t = line.trim()
                if (!t.startsWith("data:")) continue
                val data = t.removePrefix("data:").trim()
                if (data == "[DONE]" || data.isBlank()) continue
                val delta = extractJsonString(data, "content")
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            if (sb.isNotEmpty()) return sb.toString()
        }
        return extractJsonString(trimmed, "content") ?: ""
    }

    internal fun extractJsonString(json: String, key: String): String? {
        val pattern = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val match = pattern.find(json) ?: return null
        return unescapeJson(match.groupValues[1])
    }

    private fun escapeJson(s: String): String = buildString(s.length + 16) {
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
    }

    private fun unescapeJson(s: String): String = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val next = s[i + 1]) {
                    'n' -> append('\n')
                    'r' -> append('\r')
                    't' -> append('\t')
                    '"' -> append('"')
                    '\\' -> append('\\')
                    '/' -> append('/')
                    'u' -> {
                        if (i + 5 < s.length) {
                            val hex = s.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                append(code.toChar())
                                i += 4
                            }
                        }
                    }
                    else -> append(next)
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
