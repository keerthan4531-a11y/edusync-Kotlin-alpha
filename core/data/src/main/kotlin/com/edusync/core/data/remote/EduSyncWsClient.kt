package com.edusync.core.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocketFactory

/**
 * Ultra-lightweight RFC 6455 WebSocket client over SSLSocket (0 KB external dependencies).
 * Connects to `/ws/notifications?token=<jwt>` for instant real-time updates.
 */
object EduSyncWsClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectionJob: Job? = null
    private var activeSocket: Socket? = null
    private var eventListener: ((eventType: String) -> Unit)? = null
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun start(onEvent: (eventType: String) -> Unit) {
        eventListener = onEvent
        if (connectionJob?.isActive == true) return
        connectionJob = scope.launch {
            var backoffMs = 2000L
            while (isActive && EduSyncApiClient.hasToken()) {
                val connected = runCatching { connectAndReadLoop() }.getOrDefault(false)
                backoffMs = if (connected) 2000L else (backoffMs * 2).coerceAtMost(30_000L)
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

    private fun connectAndReadLoop(): Boolean {
        val token = EduSyncApiClient.currentAccessToken()
        if (token.isBlank()) return false

        val parsed = URL(EduSyncApiClient.baseUrl)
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

        val handshake = buildString {
            append("GET /ws/notifications?token=$encodedToken HTTP/1.1\r\n")
            append("Host: $host\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n\r\n")
        }
        out.write(handshake.toByteArray(Charsets.UTF_8))
        out.flush()

        val statusLine = readHttpHeaderBlock(inp)
        if (!statusLine.contains("101")) {
            socket.close()
            return false
        }

        while (true) {
            val frame = readFrame(inp, out) ?: break
            if (frame.isNotBlank() && frame != "pong") {
                val parsedJson = MiniJson.parseObject(frame)
                val eventType = parsedJson?.str("event_type").orEmpty()
                if (eventType.isNotBlank() && eventType != "CONNECTED") {
                    _events.tryEmit(eventType)
                    eventListener?.invoke(eventType)
                }
            }
        }
        runCatching { socket.close() }
        return true
    }

    private fun readHttpHeaderBlock(inp: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = inp.read()
            if (b == -1) break
            sb.append(b.toChar())
            if (sb.endsWith("\r\n\r\n")) break
        }
        return sb.toString()
    }

    private fun readFrame(inp: InputStream, out: OutputStream): String? {
        val b1 = inp.read()
        val b2 = inp.read()
        if (b1 == -1 || b2 == -1) return null

        val opcode = b1 and 0x0F
        if (opcode == 0x8) return null // Close frame

        var len = (b2 and 0x7F).toLong()
        if (len == 126L) {
            val hi = inp.read()
            val lo = inp.read()
            if (hi == -1 || lo == -1) return null
            len = ((hi shl 8) or lo).toLong()
        } else if (len == 127L) {
            len = 0
            repeat(8) {
                val b = inp.read()
                if (b == -1) return null
                len = (len shl 8) or b.toLong()
            }
        }

        val masked = (b2 and 0x80) != 0
        val mask = if (masked) ByteArray(4) { inp.read().toByte() } else null

        val payload = ByteArray(len.toInt().coerceAtLeast(0))
        var read = 0
        while (read < payload.size) {
            val n = inp.read(payload, read, payload.size - read)
            if (n <= 0) return null
            read += n
        }
        if (mask != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
        }

        if (opcode == 0x9) {
            // Ping -> send Pong
            val pong = ByteArrayOutputStream()
            pong.write(0x8A)
            pong.write(payload.size and 0x7F)
            pong.write(payload)
            out.write(pong.toByteArray())
            out.flush()
            return ""
        }

        return if (opcode == 0x1) String(payload, Charsets.UTF_8) else ""
    }
}
