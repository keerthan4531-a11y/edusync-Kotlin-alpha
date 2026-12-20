package com.edusync.core.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocketFactory

/**
 * Modular RFC 6455 WebSocket client for Stage 3 real-time project rooms (`/ws/projects/{projectId}`).
 */
object Stage3WsClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectionJob: Job? = null
    private var activeSocket: Socket? = null

    fun connectProject(projectId: String, onMessage: (rawJson: String) -> Unit) {
        stop()
        if (projectId.isBlank()) return
        connectionJob = scope.launch {
            var backoffMs = 2000L
            while (isActive && EduSyncApiClient.hasToken()) {
                val ok = runCatching { listenProjectLoop(projectId, onMessage) }.getOrDefault(false)
                backoffMs = if (ok) 2000L else (backoffMs * 2).coerceAtMost(30_000L)
                delay(backoffMs)
            }
        }
    }

    fun stop() {
        connectionJob?.cancel()
        connectionJob = null
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    private fun listenProjectLoop(projectId: String, onMessage: (String) -> Unit): Boolean {
        val token = EduSyncApiClient.currentAccessToken()
        if (token.isBlank()) return false

        val parsed = URI.create(EduSyncApiClient.baseUrl).toURL()
        val host = parsed.host
        val isTls = parsed.protocol.equals("https", ignoreCase = true)
        val port = if (parsed.port != -1) parsed.port else if (isTls) 443 else 80

        val socket = if (isTls) {
            SSLSocketFactory.getDefault().createSocket(host, port)
        } else {
            Socket(host, port)
        }
        activeSocket = socket
        socket.soTimeout = 60_000

        val out = socket.getOutputStream()
        val inp = BufferedInputStream(socket.getInputStream())
        val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val wsKey = Base64.getEncoder().encodeToString(keyBytes)
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        val encodedProject = URLEncoder.encode(projectId, "UTF-8")

        val handshake = buildString {
            append("GET /ws/projects/$encodedProject?token=$encodedToken HTTP/1.1\r\n")
            append("Host: $host\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n\r\n")
        }
        out.write(handshake.toByteArray(Charsets.UTF_8))
        out.flush()

        val statusLine = readHeaderLine(inp)
        if (!statusLine.contains("101")) {
            socket.close()
            return false
        }
        while (readHeaderLine(inp).isNotEmpty()) { /* consume headers */ }

        while (!socket.isClosed) {
            val b1 = inp.read()
            if (b1 == -1) break
            val b2 = inp.read()
            if (b2 == -1) break

            val opcode = b1 and 0x0F
            var payloadLen = (b2 and 0x7F).toLong()
            if (payloadLen == 126L) {
                payloadLen = (((inp.read() and 0xFF) shl 8) or (inp.read() and 0xFF)).toLong()
            } else if (payloadLen == 127L) {
                var len = 0L
                repeat(8) { len = (len shl 8) or (inp.read() and 0xFF).toLong() }
                payloadLen = len
            }
            if (payloadLen > 1_048_576L) break

            val payload = ByteArray(payloadLen.toInt())
            var read = 0
            while (read < payload.size) {
                val n = inp.read(payload, read, payload.size - read)
                if (n <= 0) break
                read += n
            }

            when (opcode) {
                0x1 -> onMessage(String(payload, Charsets.UTF_8))
                0x8 -> break
                0x9 -> {
                    out.write(byteArrayOf(0x8A.toByte(), 0x80.toByte(), 0, 0, 0, 0))
                    out.flush()
                }
            }
        }
        runCatching { socket.close() }
        return true
    }

    private fun readHeaderLine(inp: InputStream): String {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = inp.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString("UTF-8")
    }
}
