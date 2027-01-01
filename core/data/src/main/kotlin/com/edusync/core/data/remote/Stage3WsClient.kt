package com.edusync.core.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import kotlin.random.Random

/**
 * Modular RFC 6455 WebSocket client for Stage 3 real-time project rooms (`/ws/projects/{projectId}`).
 *
 * Upgrades:
 * - Live connection state ([connectionState]) for UI indicators.
 * - Exponential backoff with jitter (1s -> 2s -> 4s -> 8s -> 16s -> max 30s).
 * - Masked RFC 6455 heartbeat `ping` every 25s to detect dead mobile sockets fast.
 * - Automatic [onReconnected] hook for delta-fetching missed messages/files after drops.
 * - Safe [eventType] extraction with zero throw on malformed frames.
 */
object Stage3WsClient {

    enum class ConnectionState { DISCONNECTED, CONNECTING, LIVE, RECONNECTING }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectionJob: Job? = null
    private var heartbeatJob: Job? = null
    private var activeSocket: Socket? = null
    private val rng = SecureRandom()
    private val writeLock = Any()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    @Volatile
    var activeProjectId: String? = null
        private set

    fun connectProject(projectId: String, onMessage: (rawJson: String) -> Unit) {
        connectProjectDetailed(
            projectId = projectId,
            onEvent = { _, raw -> onMessage(raw) },
            onReconnected = {}
        )
    }

    fun connectProjectDetailed(
        projectId: String,
        onEvent: (eventType: String, rawJson: String) -> Unit,
        onReconnected: () -> Unit = {}
    ) {
        stop()
        if (projectId.isBlank()) return
        activeProjectId = projectId
        _connectionState.value = ConnectionState.CONNECTING

        connectionJob = scope.launch {
            var backoffMs = 1000L
            var hasConnectedOnce = false
            while (isActive && EduSyncApiClient.hasToken()) {
                _connectionState.value = if (hasConnectedOnce) {
                    ConnectionState.RECONNECTING
                } else {
                    ConnectionState.CONNECTING
                }
                val wasConnected = runCatching {
                    listenProjectLoop(
                        projectId = projectId,
                        onOpen = {
                            if (hasConnectedOnce) {
                                onReconnected()
                            }
                            hasConnectedOnce = true
                            backoffMs = 1000L
                            _connectionState.value = ConnectionState.LIVE
                        },
                        onEvent = onEvent
                    )
                }.getOrDefault(false)

                if (!isActive) break
                _connectionState.value = ConnectionState.RECONNECTING
                val jitter = Random.nextLong(0L, 450L)
                backoffMs = if (wasConnected) 1500L else (backoffMs * 2).coerceAtMost(30_000L)
                delay(backoffMs + jitter)
            }
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }

    fun stop() {
        activeProjectId = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        connectionJob?.cancel()
        connectionJob = null
        runCatching { activeSocket?.close() }
        activeSocket = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    private fun listenProjectLoop(
        projectId: String,
        onOpen: () -> Unit,
        onEvent: (eventType: String, rawJson: String) -> Unit
    ): Boolean {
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
        socket.soTimeout = 55_000

        val out = socket.getOutputStream()
        val inp = BufferedInputStream(socket.getInputStream())
        val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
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
        synchronized(writeLock) {
            out.write(handshake.toByteArray(Charsets.UTF_8))
            out.flush()
        }

        val statusLine = readHeaderLine(inp)
        if (!statusLine.contains("101")) {
            runCatching { socket.close() }
            return false
        }
        while (readHeaderLine(inp).isNotEmpty()) { /* consume headers */ }

        onOpen()

        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !socket.isClosed) {
                delay(25_000L)
                val ok = runCatching { sendMaskedTextFrame(out, "ping") }.isSuccess
                if (!ok) {
                    runCatching { socket.close() }
                    break
                }
            }
        }

        try {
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
                if (payloadLen < 0L || payloadLen > 1_048_576L) break

                val payload = ByteArray(payloadLen.toInt())
                var read = 0
                while (read < payload.size) {
                    val n = inp.read(payload, read, payload.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < payload.size) break

                when (opcode) {
                    0x1 -> {
                        val text = String(payload, Charsets.UTF_8)
                        if (text == "pong" || text == "ping") continue
                        val eventType = extractEventType(text)
                        onEvent(eventType, text)
                    }
                    0x8 -> break
                    0x9 -> {
                        synchronized(writeLock) {
                            out.write(byteArrayOf(0x8A.toByte(), 0x80.toByte(), 0, 0, 0, 0))
                            out.flush()
                        }
                    }
                }
            }
        } finally {
            heartbeatJob?.cancel()
            heartbeatJob = null
            runCatching { socket.close() }
            if (activeSocket === socket) activeSocket = null
        }
        return true
    }

    private fun sendMaskedTextFrame(out: OutputStream, text: String) {
        val data = text.toByteArray(Charsets.UTF_8)
        val mask = ByteArray(4).also { rng.nextBytes(it) }
        val frame = ByteArray(2 + 4 + data.size)
        frame[0] = 0x81.toByte() // FIN + text frame
        frame[1] = (0x80 or data.size).toByte() // MASK bit set (safe for len < 126)
        System.arraycopy(mask, 0, frame, 2, 4)
        for (i in data.indices) {
            frame[6 + i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        synchronized(writeLock) {
            out.write(frame)
            out.flush()
        }
    }

    private fun extractEventType(json: String): String {
        val marker = "\"event_type\""
        val idx = json.indexOf(marker)
        if (idx == -1) return "UNKNOWN"
        val colon = json.indexOf(':', idx + marker.length)
        if (colon == -1) return "UNKNOWN"
        val q1 = json.indexOf('"', colon + 1)
        if (q1 == -1) return "UNKNOWN"
        val q2 = json.indexOf('"', q1 + 1)
        if (q2 == -1) return "UNKNOWN"
        return json.substring(q1 + 1, q2)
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
