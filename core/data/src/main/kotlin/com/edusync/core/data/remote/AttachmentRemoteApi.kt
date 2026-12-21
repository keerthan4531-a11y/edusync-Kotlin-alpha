package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class UploadedAttachment(
    val fileId: String,
    val filename: String,
    val contentType: String,
    val sizeBytes: Long,
    val downloadPath: String
)

data class DownloadedAttachment(
    val bytes: ByteArray,
    val contentType: String,
    val filename: String
)

sealed class ParsedAttachment {
    data class RemoteFile(
        val fileId: String,
        val filename: String,
        val contentType: String
    ) : ParsedAttachment()

    data class LegacyNameOnly(
        val filename: String
    ) : ParsedAttachment()
}

/**
 * Pure Kotlin HTTP client & tag codec for real assignment attachments
 * (`/api/files/upload` and `/api/files/:id/content`).
 */
object AttachmentRemoteApi {

    const val MAX_INLINE_BYTES: Int = 4 * 1024 * 1024

    private val REMOTE_TAG_REGEX = Regex("""\[FILE:([^|\]]+)\|([^|\]]+)\|([^\]]*)]""")
    private val LEGACY_TAG_REGEX = Regex("""\[Attached Document:\s*([^\]]+)]""")

    fun encodeAttachmentTag(fileId: String, filename: String, contentType: String): String {
        val safeName = filename.replace("|", "_").replace("]", "_").trim().ifBlank { "attachment" }
        val safeCt = contentType.replace("|", "").replace("]", "").trim().ifBlank { "application/octet-stream" }
        return "[FILE:$fileId|$safeName|$safeCt]"
    }

    fun parseAttachmentFromContent(rawContent: String): ParsedAttachment? {
        REMOTE_TAG_REGEX.find(rawContent)?.let { m ->
            val fileId = m.groupValues[1].trim()
            val name = m.groupValues[2].trim()
            val ct = m.groupValues[3].trim().ifBlank { "application/octet-stream" }
            if (fileId.isNotBlank() && name.isNotBlank()) {
                return ParsedAttachment.RemoteFile(fileId, name, ct)
            }
        }
        LEGACY_TAG_REGEX.find(rawContent)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name.isNotBlank()) {
                return ParsedAttachment.LegacyNameOnly(name)
            }
        }
        return null
    }

    fun stripAttachmentTag(rawContent: String): String =
        rawContent
            .replace(REMOTE_TAG_REGEX, "")
            .replace(LEGACY_TAG_REGEX, "")
            .trim()

    suspend fun uploadAttachment(
        filename: String,
        contentType: String,
        bytes: ByteArray
    ): Result<UploadedAttachment> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Selected file is empty"))
        if (bytes.size > MAX_INLINE_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("File must be 4 MB or smaller"))
        }
        val cleanName = filename.trim().ifBlank { "attachment.bin" }
        val cleanCt = contentType.trim().ifBlank { "application/octet-stream" }
        val encName = URLEncoder.encode(cleanName, "UTF-8")
        val encCt = URLEncoder.encode(cleanCt, "UTF-8")
        val path = "/api/files/upload?filename=$encName&content_type=$encCt"

        val token = EduSyncApiClient.currentAccessToken()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))

        var conn: HttpURLConnection? = null
        try {
            val url = URL("${EduSyncApiClient.baseUrl.trimEnd('/')}$path")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 45_000
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", cleanCt)
                setRequestProperty("Accept", "application/json")
            }
            conn.outputStream.use { out ->
                out.write(bytes)
                out.flush()
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            val parsed = MiniJson.parseObject(raw)
            if (status !in 200..299 || parsed == null || !parsed.bool("success", false)) {
                val msg = parsed?.obj("error")?.str("message").orEmpty().ifBlank { "HTTP $status" }
                return@withContext Result.failure(IllegalStateException("HTTP $status: $msg"))
            }
            val data = parsed.obj("data") ?: return@withContext Result.failure(IllegalStateException("Missing upload data"))
            Result.success(
                UploadedAttachment(
                    fileId = data.str("file_id"),
                    filename = data.str("filename", cleanName),
                    contentType = data.str("content_type", cleanCt),
                    sizeBytes = (data["size_bytes"] as? Number)?.toLong() ?: bytes.size.toLong(),
                    downloadPath = data.str("download_path")
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAttachment(
        fileId: String,
        fallbackName: String = "attachment",
        fallbackMime: String = "application/octet-stream"
    ): Result<DownloadedAttachment> = withContext(Dispatchers.IO) {
        val token = EduSyncApiClient.currentAccessToken()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))

        var conn: HttpURLConnection? = null
        try {
            val url = URL("${EduSyncApiClient.baseUrl.trimEnd('/')}/api/files/$fileId/content")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 45_000
                setRequestProperty("Authorization", "Bearer $token")
            }
            val status = conn.responseCode
            if (status !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val errMsg = MiniJson.parseObject(errBody)?.obj("error")?.str("message").orEmpty()
                    .ifBlank { "HTTP $status" }
                return@withContext Result.failure(IllegalStateException("HTTP $status: $errMsg"))
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            val ct = conn.getHeaderField("Content-Type")
                ?.substringBefore(';')?.trim()?.ifBlank { fallbackMime } ?: fallbackMime
            val disp = conn.getHeaderField("Content-Disposition").orEmpty()
            val headerName = Regex("""filename="([^"]+)"""").find(disp)?.groupValues?.get(1)
                ?.takeIf { it.isNotBlank() } ?: fallbackName
            Result.success(DownloadedAttachment(bytes, ct, headerName))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
