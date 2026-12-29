package com.edusync.feature.stage1.listening

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.edusync.core.designsystem.voice.OpenAiFmTtsEngine
import com.edusync.core.designsystem.voice.VoicePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Dedicated Listening Lab audio engine:
 * - Synthesizes studio WAV audio via OpenAiFmTtsEngine upfront for instant Play / Pause / Resume / Replay
 * - Tracks exact elapsed/total milliseconds on WAV clips (and smooth estimated progress on device TTS fallback)
 * - Request-ID guarded so stale audio from a previous exercise can NEVER play after "New Exercise"
 */
class ListeningAudioPlayer(context: Context) {

    interface Listener {
        fun onProgress(elapsedMs: Long, totalMs: Long)
        fun onPlaybackStateChanged(isPlaying: Boolean, isPaused: Boolean, completed: Boolean)
    }

    private val appContext = context.applicationContext
    private val engine = OpenAiFmTtsEngine()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val activeRequestId = AtomicInteger(0)
    private val activeTrack = AtomicReference<AudioTrack?>(null)
    private val pauseRequested = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)

    private var playbackJob: Job? = null
    private var preparedWav: OpenAiFmTtsEngine.PreparedWav? = null
    private var fallbackScript: String = ""
    private var fallbackDurationMs: Long = 0L
    private var currentByteOffset: Int = 0
    private var usingFallbackTts: Boolean = false

    private var systemTts: TextToSpeech? = null
    @Volatile
    private var systemTtsReady: Boolean = false
    private var listener: Listener? = null

    fun setListener(l: Listener?) {
        listener = l
    }

    fun totalDurationMs(): Long =
        if (usingFallbackTts) fallbackDurationMs else (preparedWav?.durationMs ?: 0L)

    fun isUsingFallback(): Boolean = usingFallbackTts

    fun hasAudioReady(): Boolean =
        (!usingFallbackTts && preparedWav != null) || (usingFallbackTts && fallbackScript.isNotBlank())

    /**
     * Clears any previous audio and prepares a fresh clip for [script].
     * Returns duration in ms on success, or failure only if script is empty.
     */
    suspend fun prepare(script: String, requestId: Int): Result<Long> {
        stopAndReset()
        activeRequestId.set(requestId)
        val cleanScript = OpenAiFmTtsEngine.sanitizeForSpeech(script)
        if (cleanScript.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty audio script"))
        }

        val useOpenAi = VoicePreferences.isOpenAiFmEnabled(appContext)
        val voice = VoicePreferences.getSelectedVoice(appContext)
        val lang = VoicePreferences.getLanguageSetting(appContext)

        if (useOpenAi) {
            val wavResult = engine.synthesizeToWav(cleanScript, voice, lang)
            if (activeRequestId.get() != requestId) {
                return Result.failure(CancellationException("Stale audio request"))
            }
            val wav = wavResult.getOrNull()
            if (wav != null) {
                usingFallbackTts = false
                preparedWav = wav
                fallbackScript = ""
                currentByteOffset = wav.wavInfo.dataOffset
                return Result.success(wav.durationMs)
            }
        }

        // Graceful fallback to on-device TTS so students aren't blocked offline
        if (activeRequestId.get() != requestId) {
            return Result.failure(CancellationException("Stale audio request"))
        }
        val ttsOk = ensureSystemTtsInitialized()
        if (!ttsOk) {
            return Result.failure(IllegalStateException("Audio synthesis unavailable"))
        }
        usingFallbackTts = true
        preparedWav = null
        fallbackScript = cleanScript
        val words = cleanScript.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        fallbackDurationMs = (words * 420L).coerceIn(3000L, 45000L)
        return Result.success(fallbackDurationMs)
    }

    fun playFromCurrent() {
        if (!hasAudioReady()) return
        if (usingFallbackTts) {
            playFallbackTts()
            return
        }
        val wav = preparedWav ?: return
        if (currentByteOffset >= wav.wavInfo.dataOffset + wav.wavInfo.dataLength) {
            currentByteOffset = wav.wavInfo.dataOffset
        }
        startWavPlayback(wav, currentByteOffset)
    }

    fun pause() {
        if (usingFallbackTts) {
            stopPlaybackOnly()
            listener?.onPlaybackStateChanged(isPlaying = false, isPaused = true, completed = false)
            return
        }
        pauseRequested.set(true)
        try {
            activeTrack.get()?.pause()
        } catch (_: Throwable) {
            // Safe pause
        }
    }

    fun resume() {
        if (!hasAudioReady()) return
        if (usingFallbackTts) {
            playFallbackTts()
            return
        }
        val wav = preparedWav ?: return
        startWavPlayback(wav, currentByteOffset)
    }

    fun replay() {
        stopPlaybackOnly()
        if (usingFallbackTts) {
            listener?.onProgress(0L, fallbackDurationMs)
            playFallbackTts()
            return
        }
        val wav = preparedWav ?: return
        currentByteOffset = wav.wavInfo.dataOffset
        listener?.onProgress(0L, wav.durationMs)
        startWavPlayback(wav, currentByteOffset)
    }

    fun stopPlaybackOnly() {
        stopRequested.set(true)
        pauseRequested.set(false)
        playbackJob?.cancel()
        playbackJob = null
        releaseTrack(activeTrack.getAndSet(null))
        try {
            systemTts?.stop()
        } catch (_: Throwable) {
            // Ignore
        }
    }

    fun stopAndReset() {
        activeRequestId.incrementAndGet()
        stopPlaybackOnly()
        preparedWav = null
        fallbackScript = ""
        fallbackDurationMs = 0L
        currentByteOffset = 0
        usingFallbackTts = false
    }

    fun release() {
        stopAndReset()
        listener = null
        try {
            systemTts?.shutdown()
        } catch (_: Throwable) {
            // Ignore
        }
        systemTts = null
        systemTtsReady = false
    }

    private fun startWavPlayback(wav: OpenAiFmTtsEngine.PreparedWav, startOffset: Int) {
        val reqId = activeRequestId.get()
        stopPlaybackOnly()
        stopRequested.set(false)
        pauseRequested.set(false)

        val info = wav.wavInfo
        val bytesPerSec = (info.sampleRate.toLong() * info.channels.toLong() * 2L).coerceAtLeast(1L)
        val channelConfig = if (info.channels <= 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            info.sampleRate,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = try {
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
                        .setSampleRate(info.sampleRate)
                        .setChannelMask(channelConfig)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            listener?.onPlaybackStateChanged(isPlaying = false, isPaused = false, completed = false)
            return
        }

        releaseTrack(activeTrack.getAndSet(track))
        listener?.onPlaybackStateChanged(isPlaying = true, isPaused = false, completed = false)

        playbackJob = scope.launch {
            var completed = false
            var paused = false
            try {
                withContext(Dispatchers.IO) {
                    track.play()
                    var offset = startOffset.coerceIn(info.dataOffset, info.dataOffset + info.dataLength)
                    val end = (info.dataOffset + info.dataLength).coerceAtMost(wav.bytes.size)
                    val chunkSize = minBuf.coerceAtLeast(2048)
                    var lastReportMs = -1L

                    while (offset < end && !stopRequested.get()) {
                        currentCoroutineContext().ensureActive()
                        if (pauseRequested.get()) {
                            paused = true
                            currentByteOffset = offset
                            break
                        }
                        val toWrite = (end - offset).coerceAtMost(chunkSize)
                        val written = track.write(wav.bytes, offset, toWrite)
                        if (written <= 0) break
                        offset += written
                        currentByteOffset = offset
                        val elapsedMs = ((offset - info.dataOffset).toLong() * 1000L) / bytesPerSec
                        if (elapsedMs - lastReportMs >= 80L || offset >= end) {
                            lastReportMs = elapsedMs
                            val safeElapsed = elapsedMs.coerceAtMost(wav.durationMs)
                            scope.launch {
                                if (activeRequestId.get() == reqId) {
                                    listener?.onProgress(safeElapsed, wav.durationMs)
                                }
                            }
                        }
                    }

                    if (!paused && !stopRequested.get() && offset >= end) {
                        val frameBytes = (info.channels * 2).coerceAtLeast(2)
                        val totalFrames = (offset - info.dataOffset) / frameBytes
                        val deadline = System.currentTimeMillis() + 600L
                        while (!paused && !stopRequested.get() && System.currentTimeMillis() < deadline) {
                            currentCoroutineContext().ensureActive()
                            val head = runCatching { track.playbackHeadPosition }.getOrDefault(totalFrames)
                            if (head >= totalFrames) break
                            delay(25L)
                        }
                        if (!paused && !stopRequested.get()) {
                            completed = true
                            currentByteOffset = info.dataOffset
                        }
                    }
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Throwable) {
                // Safe stop
            } finally {
                activeTrack.compareAndSet(track, null)
                releaseTrack(track)
            }

            if (activeRequestId.get() == reqId && !stopRequested.get()) {
                if (completed) {
                    listener?.onProgress(wav.durationMs, wav.durationMs)
                }
                listener?.onPlaybackStateChanged(isPlaying = false, isPaused = paused, completed = completed)
            }
        }
    }

    private fun playFallbackTts() {
        val tts = systemTts ?: return
        val reqId = activeRequestId.get()
        stopPlaybackOnly()
        stopRequested.set(false)
        pauseRequested.set(false)

        val text = fallbackScript
        val total = fallbackDurationMs
        val targetLocale = if (OpenAiFmTtsEngine.containsTamilScript(text)) {
            Locale.forLanguageTag("ta-IN")
        } else {
            Locale.forLanguageTag("en-IN")
        }
        val res = tts.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.US
        }

        val utteranceId = UUID.randomUUID().toString()
        listener?.onPlaybackStateChanged(isPlaying = true, isPaused = false, completed = false)

        val timerJob = scope.launch {
            val start = System.currentTimeMillis()
            while (!stopRequested.get() && activeRequestId.get() == reqId) {
                val elapsed = (System.currentTimeMillis() - start).coerceAtMost(total)
                listener?.onProgress(elapsed, total)
                delay(120L)
            }
        }
        playbackJob = timerJob

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                if (id != utteranceId) return
                scope.launch {
                    if (activeRequestId.get() != reqId) return@launch
                    timerJob.cancel()
                    listener?.onProgress(total, total)
                    listener?.onPlaybackStateChanged(isPlaying = false, isPaused = false, completed = true)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id != utteranceId) return
                scope.launch {
                    if (activeRequestId.get() != reqId) return@launch
                    timerJob.cancel()
                    listener?.onPlaybackStateChanged(isPlaying = false, isPaused = false, completed = false)
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id != utteranceId) return
                scope.launch {
                    if (activeRequestId.get() != reqId) return@launch
                    timerJob.cancel()
                    listener?.onPlaybackStateChanged(isPlaying = false, isPaused = false, completed = false)
                }
            }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    private suspend fun ensureSystemTtsInitialized(): Boolean = withContext(Dispatchers.Main) {
        if (systemTts != null && systemTtsReady) return@withContext true
        val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
        systemTts = TextToSpeech(appContext) { status ->
            systemTtsReady = (status == TextToSpeech.SUCCESS)
            done.complete(systemTtsReady)
        }
        val ok = runCatching {
            kotlinx.coroutines.withTimeout(3000L) { done.await() }
        }.getOrDefault(false)
        ok
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            track.stop()
        } catch (_: Throwable) {
            // Safe stop
        } finally {
            try {
                track.release()
            } catch (_: Throwable) {
                // Ignore
            }
        }
    }

    companion object {
        fun formatTime(ms: Long): String {
            val totalSecs = (ms / 1000L).coerceAtLeast(0L)
            val mins = totalSecs / 60L
            val secs = totalSecs % 60L
            return String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }
}
