package com.edusync.core.designsystem.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer

/**
 * Shared, lifecycle-safe inline SpeechRecognizer session manager for all EduSync screens.
 *
 * Fixes OEM / Android 10–16 real-device failures (including `not connected to the recognition service`):
 * - Waits briefly after stopping TTS or destroying a prior recognizer so AudioManager frees the mic.
 * - Uses [SpeechErrorHelper.createSafeSpeechRecognizer] (explicit Google RecognitionService priority).
 * - Uses [SpeechErrorHelper.buildRecognizeIntent] with EXTRA_CALLING_PACKAGE & generous silence timeouts.
 * - Tracks [hasReceivedReady] and [hasEndedSpeech] so `stopListening()` is never called on an unconnected
 *   or already-ended recognizer.
 * - Adds a 2.4s ready watchdog: if `onReadyForSpeech()` never fires, automatically falls back to the
 *   system `RecognizerIntent` prompt which reliably connects on every Android device.
 * - Adds a 3.0s finalize watchdog after `stop()` / `onEndOfSpeech()` so the UI can never hang forever.
 * - Preserves partial results so a pause or early stop never discards captured speech.
 */
class EduSyncSpeechSession(
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onListeningStarted() {}
        fun onTranscribing() {}
        fun onRmsChanged(rmsDb: Float) {}
        fun onPartialResult(text: String) {}
        fun onFinalResult(text: String)
        fun onError(message: String, isPermissionError: Boolean)
        fun onFallbackToSystemPrompt() {}
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var pendingStartRunnable: Runnable? = null
    private var readyWatchdog: Runnable? = null
    private var finalizeWatchdog: Runnable? = null

    private var isActive = false
    private var hasReceivedReady = false
    private var hasEndedSpeech = false
    private var hasDeliveredResult = false
    private var lastPartialText = ""

    fun isListening(): Boolean = isActive

    fun start(
        context: Context,
        languageOverride: String? = null,
        prompt: String? = null,
        settleDelayMs: Long = 180L
    ) {
        val appCtx = context.applicationContext
        cancel()
        lastPartialText = ""
        hasDeliveredResult = false
        hasReceivedReady = false
        hasEndedSpeech = false
        isActive = true
        callbacks.onListeningStarted()

        val runnable = Runnable {
            if (!isActive) return@Runnable
            val sr = SpeechErrorHelper.createSafeSpeechRecognizer(appCtx)
            if (sr == null) {
                isActive = false
                callbacks.onFallbackToSystemPrompt()
                return@Runnable
            }
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    hasReceivedReady = true
                    cancelReadyWatchdog()
                }

                override fun onBeginningOfSpeech() {
                    hasReceivedReady = true
                    cancelReadyWatchdog()
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (isActive) callbacks.onRmsChanged(rmsdB)
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    if (isActive && !hasDeliveredResult && !hasEndedSpeech) {
                        hasEndedSpeech = true
                        callbacks.onTranscribing()
                        startFinalizeWatchdog()
                    }
                }

                override fun onError(error: Int) {
                    if (!isActive || hasDeliveredResult) return
                    val partial = lastPartialText.trim()
                    val wasReady = hasReceivedReady
                    clearAllWatchdogs()
                    isActive = false
                    destroyRecognizerOnly()

                    // Never lose valid speech already heard before timeout / no-match / stop!
                    if (partial.isNotEmpty()) {
                        hasDeliveredResult = true
                        callbacks.onFinalResult(partial)
                        return
                    }

                    val outcome = SpeechErrorHelper.handleError(appCtx, error, "")
                    if (outcome.shouldTrySystemFallback || !wasReady) {
                        callbacks.onFallbackToSystemPrompt()
                    } else {
                        callbacks.onError(outcome.message, outcome.isPermissionError)
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (hasDeliveredResult) return
                    val best = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }
                        ?.trim()
                        .orEmpty()
                        .ifBlank { lastPartialText.trim() }
                    clearAllWatchdogs()
                    isActive = false
                    destroyRecognizerOnly()

                    if (best.isNotEmpty()) {
                        hasDeliveredResult = true
                        callbacks.onFinalResult(best)
                    } else {
                        callbacks.onError(
                            "Didn't catch clear speech — speak closer to the mic or tap again.",
                            false
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty() && isActive) {
                        hasReceivedReady = true
                        cancelReadyWatchdog()
                        lastPartialText = partial
                        callbacks.onPartialResult(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            try {
                val intent = SpeechErrorHelper.buildRecognizeIntent(
                    context = appCtx,
                    prompt = prompt,
                    languageOverride = languageOverride
                )
                sr.startListening(intent)
                startReadyWatchdog()
            } catch (_: Throwable) {
                clearAllWatchdogs()
                isActive = false
                destroyRecognizerOnly()
                callbacks.onFallbackToSystemPrompt()
            }
        }
        pendingStartRunnable = runnable
        if (settleDelayMs > 0L) {
            handler.postDelayed(runnable, settleDelayMs)
        } else {
            handler.post(runnable)
        }
    }

    fun stop() {
        pendingStartRunnable?.let { handler.removeCallbacks(it) }
        pendingStartRunnable = null
        cancelReadyWatchdog()

        val sr = recognizer
        if (sr == null || !hasReceivedReady) {
            val partial = lastPartialText.trim()
            clearAllWatchdogs()
            isActive = false
            destroyRecognizerOnly()
            if (partial.isNotEmpty() && !hasDeliveredResult) {
                hasDeliveredResult = true
                callbacks.onFinalResult(partial)
            } else {
                callbacks.onError("Stopped listening — tap the mic to try again.", false)
            }
            return
        }

        if (hasEndedSpeech) {
            callbacks.onTranscribing()
            startFinalizeWatchdog()
            return
        }

        hasEndedSpeech = true
        callbacks.onTranscribing()
        startFinalizeWatchdog()
        try {
            sr.stopListening()
        } catch (_: Throwable) {
            finishFromWatchdog()
        }
    }

    fun cancel() {
        clearAllWatchdogs()
        pendingStartRunnable?.let { handler.removeCallbacks(it) }
        pendingStartRunnable = null
        isActive = false
        hasReceivedReady = false
        hasEndedSpeech = false
        hasDeliveredResult = false
        lastPartialText = ""
        destroyRecognizerOnly()
    }

    private fun startReadyWatchdog() {
        cancelReadyWatchdog()
        val r = Runnable {
            if (isActive && !hasReceivedReady && !hasDeliveredResult) {
                isActive = false
                destroyRecognizerOnly()
                callbacks.onFallbackToSystemPrompt()
            }
        }
        readyWatchdog = r
        handler.postDelayed(r, READY_TIMEOUT_MS)
    }

    private fun cancelReadyWatchdog() {
        readyWatchdog?.let { handler.removeCallbacks(it) }
        readyWatchdog = null
    }

    private fun startFinalizeWatchdog() {
        cancelFinalizeWatchdog()
        val r = Runnable {
            if (isActive && !hasDeliveredResult) {
                finishFromWatchdog()
            }
        }
        finalizeWatchdog = r
        handler.postDelayed(r, FINALIZE_TIMEOUT_MS)
    }

    private fun cancelFinalizeWatchdog() {
        finalizeWatchdog?.let { handler.removeCallbacks(it) }
        finalizeWatchdog = null
    }

    private fun finishFromWatchdog() {
        val partial = lastPartialText.trim()
        clearAllWatchdogs()
        isActive = false
        destroyRecognizerOnly()
        if (partial.isNotEmpty() && !hasDeliveredResult) {
            hasDeliveredResult = true
            callbacks.onFinalResult(partial)
        } else if (!hasDeliveredResult) {
            callbacks.onError("Didn't catch clear speech — tap the mic to try again.", false)
        }
    }

    private fun clearAllWatchdogs() {
        cancelReadyWatchdog()
        cancelFinalizeWatchdog()
    }

    private fun destroyRecognizerOnly() {
        val sr = recognizer
        recognizer = null
        val wasReady = hasReceivedReady
        hasReceivedReady = false
        if (sr != null) {
            if (wasReady) {
                runCatching { sr.cancel() }
            }
            runCatching { sr.destroy() }
        }
    }

    companion object {
        private const val READY_TIMEOUT_MS = 2400L
        private const val FINALIZE_TIMEOUT_MS = 3000L
    }
}
