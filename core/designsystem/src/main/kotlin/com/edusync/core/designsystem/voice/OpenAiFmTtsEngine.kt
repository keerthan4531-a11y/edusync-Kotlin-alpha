package com.edusync.core.designsystem.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Zero-API-key native Kotlin TTS engine backed by https://www.openai.fm/api/generate
 * with OkHttp and streaming PCM 16-bit AudioTrack playback.
 *
 * No personal cookies, no _ga identifiers, and no backend proxy required.
 */
class OpenAiFmTtsEngine(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    data class WavInfo(
        val channels: Int,
        val sampleRate: Int,
        val dataOffset: Int,
        val dataLength: Int
    ) {
        val durationMs: Long
            get() {
                val bytesPerSecond = sampleRate.toLong() * channels.toLong() * 2L
                return if (bytesPerSecond <= 0L) 0L else (dataLength.toLong() * 1000L) / bytesPerSecond
            }
    }

    data class PreparedWav(
        val bytes: ByteArray,
        val wavInfo: WavInfo,
        val durationMs: Long
    )

    private val activeTrack = AtomicReference<AudioTrack?>(null)
    private val playGeneration = AtomicInteger(0)

    suspend fun synthesizeToWav(
        text: String,
        voice: String = DEFAULT_VOICE,
        languageSetting: String = "en-US"
    ): Result<PreparedWav> = withContext(Dispatchers.IO) {
        val sanitized = sanitizeForSpeech(text)
        if (sanitized.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No speakable text"))
        }

        val resolvedVoice = resolveVoice(voice)
        val prompt = buildVoicePrompt(sanitized, languageSetting)
        val params = buildFormParams(
            input = sanitized,
            prompt = prompt,
            voice = resolvedVoice,
            generation = UUID.randomUUID().toString()
        )

        val formBuilder = FormBody.Builder(Charsets.UTF_8)
        params.forEach { (k, v) -> formBuilder.add(k, v) }

        val request = Request.Builder()
            .url(ENDPOINT_URL)
            .post(formBuilder.build())
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            .header("Origin", "https://www.openai.fm")
            .header("Priority", "u=1, i")
            .header("Referer", "https://www.openai.fm/")
            .header(
                "Sec-CH-UA",
                "\"Microsoft Edge\";v=\"159\", \"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"159\""
            )
            .header("Sec-CH-UA-Mobile", "?0")
            .header("Sec-CH-UA-Platform", "\"Windows\"")
            .header("Sec-Fetch-Dest", "empty")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Site", "same-origin")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36 Edg/159.0.0.0"
            )
            .build()

        val bytes = try {
            currentCoroutineContext().ensureActive()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("openai.fm HTTP ${response.code}")
                    )
                }
                response.body?.bytes()
                    ?: return@withContext Result.failure(IOException("Empty TTS response body"))
            }
        } catch (t: Throwable) {
            return@withContext Result.failure(t)
        }

        if (!isValidWav(bytes)) {
            return@withContext Result.failure(IOException("Invalid WAV payload (${bytes.size} bytes)"))
        }

        val wavInfo = parseWavHeader(bytes)
            ?: return@withContext Result.failure(IOException("Unable to parse WAV header"))

        Result.success(PreparedWav(bytes = bytes, wavInfo = wavInfo, durationMs = wavInfo.durationMs))
    }

    suspend fun synthesizeAndPlay(
        text: String,
        voice: String = DEFAULT_VOICE,
        languageSetting: String = "en-US",
        onStatusChanged: ((String) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val myGen = playGeneration.incrementAndGet()
        val sanitized = sanitizeForSpeech(text)
        if (sanitized.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No speakable text"))
        }

        val resolvedVoice = resolveVoice(voice)
        val prompt = buildVoicePrompt(sanitized, languageSetting)
        val params = buildFormParams(
            input = sanitized,
            prompt = prompt,
            voice = resolvedVoice,
            generation = UUID.randomUUID().toString()
        )

        onStatusChanged?.invoke("Synthesizing ($resolvedVoice)...")

        val formBuilder = FormBody.Builder(Charsets.UTF_8)
        params.forEach { (k, v) -> formBuilder.add(k, v) }

        val request = Request.Builder()
            .url(ENDPOINT_URL)
            .post(formBuilder.build())
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            .header("Origin", "https://www.openai.fm")
            .header("Priority", "u=1, i")
            .header("Referer", "https://www.openai.fm/")
            .header(
                "Sec-CH-UA",
                "\"Microsoft Edge\";v=\"159\", \"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"159\""
            )
            .header("Sec-CH-UA-Mobile", "?0")
            .header("Sec-CH-UA-Platform", "\"Windows\"")
            .header("Sec-Fetch-Dest", "empty")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Site", "same-origin")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36 Edg/159.0.0.0"
            )
            .build()

        val bytes = try {
            currentCoroutineContext().ensureActive()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("openai.fm HTTP ${response.code}")
                    )
                }
                response.body?.bytes()
                    ?: return@withContext Result.failure(IOException("Empty TTS response body"))
            }
        } catch (t: Throwable) {
            return@withContext Result.failure(t)
        }

        if (!isValidWav(bytes)) {
            return@withContext Result.failure(IOException("Invalid WAV payload (${bytes.size} bytes)"))
        }

        val wavInfo = parseWavHeader(bytes)
            ?: return@withContext Result.failure(IOException("Unable to parse WAV header"))

        if (playGeneration.get() != myGen) {
            return@withContext Result.success(Unit)
        }

        onStatusChanged?.invoke("Speaking...")
        return@withContext playPcm16(bytes, wavInfo, myGen)
    }

    private suspend fun playPcm16(wavBytes: ByteArray, wavInfo: WavInfo, myGen: Int): Result<Unit> {
        val channelConfig = if (wavInfo.channels <= 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            wavInfo.sampleRate,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(wavInfo.sampleRate)
                        .setChannelMask(channelConfig)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        // Release any stale track before assigning the new one
        stopAndRelease(activeTrack.getAndSet(audioTrack))

        return try {
            audioTrack.play()
            var offset = wavInfo.dataOffset
            val end = (wavInfo.dataOffset + wavInfo.dataLength).coerceAtMost(wavBytes.size)
            val chunkSize = minBuf.coerceAtLeast(2048)

            while (offset < end && playGeneration.get() == myGen) {
                currentCoroutineContext().ensureActive()
                val toWrite = (end - offset).coerceAtMost(chunkSize)
                val written = audioTrack.write(wavBytes, offset, toWrite)
                if (written < 0) {
                    return Result.failure(IOException("AudioTrack write error: $written"))
                }
                if (written == 0) break
                offset += written
            }

            // Drain final buffered frames so the last 100-300ms aren't cut off on release()
            if (playGeneration.get() == myGen && offset >= end) {
                val frameBytes = (wavInfo.channels * 2).coerceAtLeast(2)
                val totalFrames = (offset - wavInfo.dataOffset) / frameBytes
                val deadline = System.currentTimeMillis() + 600L
                while (playGeneration.get() == myGen && System.currentTimeMillis() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val head = runCatching { audioTrack.playbackHeadPosition }.getOrDefault(totalFrames)
                    if (head >= totalFrames) break
                    kotlinx.coroutines.delay(25L)
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            activeTrack.compareAndSet(audioTrack, null)
            stopAndRelease(audioTrack)
        }
    }

    /**
     * Thread-safe immediate interruption: bumps generation, pauses, flushes, stops, and releases active AudioTrack.
     */
    fun stop() {
        playGeneration.incrementAndGet()
        stopAndRelease(activeTrack.getAndSet(null))
    }

    private fun stopAndRelease(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            track.stop()
        } catch (_: Throwable) {
            // Safe teardown on race conditions
        } finally {
            try {
                track.release()
            } catch (_: Throwable) {
                // Ignore double release
            }
        }
    }

    companion object {
        const val ENDPOINT_URL = "https://www.openai.fm/api/generate"
        const val DEFAULT_VOICE = "marin"
        const val MAX_SPEECH_CHARS = 950

        val SUPPORTED_VOICES: List<String> = listOf(
            "marin",
            "coral",
            "alloy",
            "ash",
            "ballad",
            "cedar",
            "echo",
            "fable",
            "nova",
            "onyx",
            "sage",
            "shimmer",
            "verse"
        )

        private val URL_REGEX = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
        private val BULLET_PREFIX_REGEX = Regex("""(?m)^\s*[-*•+]\s+""")
        private val MARKDOWN_NOISE_REGEX = Regex("""\*\*|\*|`|#+""")
        private val WHITESPACE_REGEX = Regex("""\s+""")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()

        fun resolveVoice(voice: String?): String {
            val normalized = voice?.trim()?.lowercase().orEmpty()
            return if (normalized in SUPPORTED_VOICES) normalized else DEFAULT_VOICE
        }

        fun sanitizeForSpeech(raw: String): String {
            if (raw.isBlank()) return ""
            val cleaned = raw
                .replace(URL_REGEX, " ")
                .replace(BULLET_PREFIX_REGEX, "")
                .replace(MARKDOWN_NOISE_REGEX, "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            return if (cleaned.length <= MAX_SPEECH_CHARS) {
                cleaned
            } else {
                val slice = cleaned.substring(0, MAX_SPEECH_CHARS)
                val sentenceCut = slice.lastIndexOfAny(charArrayOf('.', '!', '?', '।'))
                val wordCut = slice.lastIndexOf(' ')
                when {
                    sentenceCut >= MAX_SPEECH_CHARS / 2 -> slice.substring(0, sentenceCut + 1).trimEnd()
                    wordCut > 0 -> slice.substring(0, wordCut).trimEnd()
                    else -> slice.trimEnd()
                }
            }
        }

        fun containsTamilScript(text: String): Boolean =
            text.any { it in '\u0B80'..'\u0BFF' }

        fun buildVoicePrompt(text: String, languageSetting: String = "en-US"): String {
            val useTamilGuidance = containsTamilScript(text) ||
                languageSetting.trim().equals("ta-IN", ignoreCase = true)
            return if (useTamilGuidance) {
                "Speak as a warm, clear, friendly AI assistant. Use natural Indian English with fluent Tamil and Tanglish pronunciation whenever Tamil words appear. Keep pacing smooth and conversational."
            } else {
                "Speak as a warm, clear, natural conversational AI assistant. Keep pacing smooth, articulate, and engaging."
            }
        }

        fun buildFormParams(
            input: String,
            prompt: String,
            voice: String,
            generation: String = UUID.randomUUID().toString()
        ): Map<String, String> = linkedMapOf(
            "input" to input,
            "prompt" to prompt,
            "voice" to resolveVoice(voice),
            "vibe" to "",
            "generation" to generation
        )

        fun isValidWav(bytes: ByteArray): Boolean {
            if (bytes.size < 44) return false
            return bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'A'.code.toByte() &&
                bytes[10] == 'V'.code.toByte() &&
                bytes[11] == 'E'.code.toByte()
        }

        fun parseWavHeader(bytes: ByteArray): WavInfo? {
            if (!isValidWav(bytes)) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = buffer.getShort(22).toInt().and(0xFFFF).coerceAtLeast(1)
            val sampleRate = buffer.getInt(24)
            if (sampleRate <= 0) return null

            var offset = 12
            while (offset + 8 <= bytes.size) {
                val id0 = bytes[offset].toInt().toChar()
                val id1 = bytes[offset + 1].toInt().toChar()
                val id2 = bytes[offset + 2].toInt().toChar()
                val id3 = bytes[offset + 3].toInt().toChar()
                val chunkSize = buffer.getInt(offset + 4).coerceAtLeast(0)
                val chunkDataStart = offset + 8

                if (id0 == 'd' && id1 == 'a' && id2 == 't' && id3 == 'a') {
                    val safeLen = chunkSize.coerceAtMost(bytes.size - chunkDataStart)
                    if (safeLen <= 0) return null
                    return WavInfo(
                        channels = channels,
                        sampleRate = sampleRate,
                        dataOffset = chunkDataStart,
                        dataLength = safeLen
                    )
                }

                // Chunks are word-aligned; skip odd padding byte
                val paddedSize = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
                offset = chunkDataStart + paddedSize
                if (offset < 0) return null
            }
            return null
        }
    }
}
