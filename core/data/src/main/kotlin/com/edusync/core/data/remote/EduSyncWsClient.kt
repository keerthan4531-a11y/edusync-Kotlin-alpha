package com.edusync.core.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocketFactory

data class WsNotificationEvent(
    val eventType: String,
    val notifId: String = "",
    val title: String = "",
    val message: String = "",
    val kind: String = "SYSTEM",
    val type: String = "",
    val priority: String = "ROUTINE",
    val actorName: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val domainEvent: String = ""
)

/**
 * Ultra-lightweight RFC 6455 WebSocket client over SSLSocket (0 KB external dependencies).
 * Connects to `/ws/notifications?token=<jwt>` for instant real-time updates.
 * Properly masks client-to-server control frames (Pong/Ping) per RFC 6455 §5.3.
 */
object EduSyncWsClient {

    private const val MAX_FRAME_BYTES = 1_048_576L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rng = SecureRandom()
    private val writeLock = Any()

    @Volatile
    private var connectionJob: Job? = null

    @Volatile
    private var activeSocket: Socket? = null

    @Volatile
    private var activeToken: String = ""

    private var eventListener: ((eventType: String) -> Unit)? = null

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _notifications = MutableSharedFlow<WsNotificationEvent>(extraBufferCapacity = 32)
    val notifications: SharedFlow<WsNotificationEvent> = _notifications.asSharedFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun start(forceRestart: Boolean = false, onEvent: (eventType: String) -> Unit) {
        eventListener = onEvent
        val currentToken = EduSyncApiClient.currentAccessToken()
        if (currentToken.isBlank()) return

        // Restart automatically if the signed-in user token changed (e.g. switch account).
        if (connectionJob?.isActive == true && !forceRestart && activeToken == currentToken) {
            return
        }
        stop()
        activeToken = currentToken
        connectionJob = scope.launch {
            var backoffMs = 2000L
            while (isActive && EduSyncApiClient.hasToken()) {
                val loopToken = EduSyncApiClient.currentAccessToken()
                if (loopToken.isBlank()) break
                activeToken = loopToken
                val connected = runCatching { connectAndReadLoop(loopToken) }.getOrDefault(false)
                backoffMs = if (connected) 2000L else (backoffMs * 2).coerceAtMost(30_000L)
                delay(backoffMs)
            }
        }
    }

    fun stop() {
        connectionJob?.cancel()
        connectionJob = null
        activeToken = ""
        _isConnected.value = false
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    private fun connectAndReadLoop(token: String): Boolean {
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
        // Backend sends a Ping every 25s; 70s timeout tolerates brief mobile radio stalls.
        socket.soTimeout = 70_000

        val out = socket.getOutputStream()
        val inp = BufferedInputStream(socket.getInputStream())

        val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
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
        synchronized(writeLock) {
            out.write(handshake.toByteArray(Charsets.UTF_8))
            out.flush()
        }

        val statusLine = readHttpHeaderBlock(inp)
        if (!statusLine.contains("101")) {
            _isConnected.value = false
            runCatching { socket.close() }
            return false
        }
        _isConnected.value = true

        try {
            while (true) {
                val frame = readFrame(inp, out) ?: break
                if (frame.isNotBlank() && frame != "pong") {
                    val parsedJson = MiniJson.parseObject(frame)
                    val eventType = parsedJson?.str("event_type").orEmpty()
                    if (eventType.isNotBlank() && eventType != "CONNECTED") {
                        val payloadObj = parsedJson?.obj("payload")
                        _notifications.tryEmit(
                            WsNotificationEvent(
                                eventType = eventType,
                                notifId = payloadObj?.str("notif_id").orEmpty(),
                                title = payloadObj?.str("title").orEmpty(),
                                message = payloadObj?.str("body").orEmpty().ifBlank { payloadObj?.str("message").orEmpty() },
                                kind = payloadObj?.str("category", "SYSTEM").orEmpty().ifBlank {
                                    payloadObj?.str("kind", "SYSTEM").orEmpty().ifBlank { "SYSTEM" }
                                },
                                type = payloadObj?.str("type").orEmpty(),
                                priority = payloadObj?.str("priority", "ROUTINE").orEmpty().ifBlank { "ROUTINE" },
                                actorName = payloadObj?.str("actor_name").orEmpty(),
                                targetType = payloadObj?.str("target_type").orEmpty(),
                                targetId = payloadObj?.str("target_id").orEmpty(),
                                domainEvent = payloadObj?.str("domain_event").orEmpty()
                            )
                        )
                        _events.tryEmit(eventType)
                        eventListener?.invoke(eventType)
                    }
                }
            }
        } finally {
            _isConnected.value = false
            runCatching { socket.close() }
        }
        return true
    }

    private fun readHttpHeaderBlock(inp: InputStream): String {
        val sb = StringBuilder()
        while (sb.length < 16_384) {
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
        if (len < 0L || len > MAX_FRAME_BYTES) return null

        val masked = (b2 and 0x80) != 0
        val mask = if (masked) ByteArray(4) { inp.read().toByte() } else null

        val payload = ByteArray(len.toInt())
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
            // RFC 6455 §5.3: Client-to-server control frames (Pong) MUST be masked.
            sendMaskedControlFrame(out, opcode = 0xA, payload = payload)
            return ""
        }
        if (opcode == 0xA) return "" // Server Pong

        return if (opcode == 0x1) String(payload, Charsets.UTF_8) else ""
    }

    private fun sendMaskedControlFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
        val safeLen = payload.size.coerceAtMost(125)
        val maskKey = ByteArray(4).also { rng.nextBytes(it) }
        val frame = ByteArrayOutputStream(6 + safeLen)
        frame.write(0x80 or (opcode and 0x0F))
        frame.write(0x80 or (safeLen and 0x7F))
        frame.write(maskKey)
        for (i in 0 until safeLen) {
            frame.write((payload[i].toInt() xor maskKey[i % 4].toInt()) and 0xFF)
        }
        val bytes = frame.toByteArray()
        synchronized(writeLock) {
            runCatching {
                out.write(bytes)
                out.flush()
            }
        }
    }
}
