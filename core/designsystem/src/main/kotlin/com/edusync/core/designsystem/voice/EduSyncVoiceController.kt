package com.edusync.core.designsystem.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Unified voice output controller used by AI Assistant and Settings "Test Voice".
 *
 * - Interrupts any previous playback immediately when speak() or stop() is called.
 * - Tries OpenAiFmTtsEngine (zero-API-key natural voices) first when enabled.
 * - Gracefully falls back to Android on-device TextToSpeech on network/API/WAV failure.
 */
object EduSyncVoiceController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val openAiEngine = OpenAiFmTtsEngine()
    private var activeSpeakJob: Job? = null

    @Volatile
    private var systemTts: TextToSpeech? = null
    @Volatile
    private var systemTtsReady = false
    private var pendingFallbackCompletion: (() -> Unit)? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _statusText = MutableStateFlow("Idle")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    fun speak(
        context: Context,
        text: String,
        voiceOverride: String? = null,
        onStatusChanged: ((String) -> Unit)? = null,
        onFinished: (() -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        val sanitized = OpenAiFmTtsEngine.sanitizeForSpeech(text)
        if (sanitized.isBlank()) {
            onFinished?.invoke()
            return
        }

        // Always interrupt previous playback first
        stop()

        val voice = OpenAiFmTtsEngine.resolveVoice(
            voiceOverride ?: VoicePreferences.getSelectedVoice(appContext)
        )
        val useOpenAi = VoicePreferences.isOpenAiFmEnabled(appContext)
        val lang = VoicePreferences.getLanguageSetting(appContext)

        _isSpeaking.value = true
        val reportStatus: (String) -> Unit = { s ->
            _statusText.value = s
            onStatusChanged?.invoke(s)
        }

        activeSpeakJob = scope.launch {
            try {
                if (useOpenAi) {
                    reportStatus("Connecting ($voice)...")
                    val result = openAiEngine.synthesizeAndPlay(
                        text = sanitized,
                        voice = voice,
                        languageSetting = lang,
                        onStatusChanged = { s ->
                            scope.launch { reportStatus(s) }
                        }
                    )
                    if (result.isSuccess) {
                        _isSpeaking.value = false
                        reportStatus("Ready")
                        onFinished?.invoke()
                        return@launch
                    }
                    // Graceful fallback to on-device TTS
                    reportStatus("Fallback to device voice...")
                }

                speakWithSystemTts(
                    context = appContext,
                    text = sanitized,
                    languageSetting = lang,
                    onFinished = {
                        scope.launch {
                            _isSpeaking.value = false
                            reportStatus("Ready")
                            onFinished?.invoke()
                        }
                    }
                )
            } catch (_: CancellationException) {
                // Interrupted cleanly
            } catch (_: Throwable) {
                _isSpeaking.value = false
                reportStatus("Ready")
                onFinished?.invoke()
            }
        }
    }

    fun stop() {
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        openAiEngine.stop()
        pendingFallbackCompletion = null
        try {
            systemTts?.stop()
        } catch (_: Throwable) {
            // Safe stop
        }
        _isSpeaking.value = false
        _statusText.value = "Idle"
    }

    private fun speakWithSystemTts(
        context: Context,
        text: String,
        languageSetting: String,
        onFinished: () -> Unit
    ) {
        val invokeSpeak: (TextToSpeech) -> Unit = { tts ->
            try {
                val targetLocale = when {
                    OpenAiFmTtsEngine.containsTamilScript(text) ||
                        languageSetting.equals("ta-IN", ignoreCase = true) -> Locale("ta", "IN")
                    else -> Locale("en", "IN")
                }
                val res = tts.setLanguage(targetLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.US)
                }
                pendingFallbackCompletion = onFinished
                val utteranceId = UUID.randomUUID().toString()
                val params = Bundle()
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            } catch (_: Throwable) {
                onFinished()
            }
        }

        val existing = systemTts
        if (existing != null && systemTtsReady) {
            invokeSpeak(existing)
            return
        }

        systemTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                systemTtsReady = true
                systemTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _statusText.value = "Speaking (Device TTS)..."
                    }

                    override fun onDone(utteranceId: String?) {
                        val cb = pendingFallbackCompletion
                        pendingFallbackCompletion = null
                        cb?.invoke()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val cb = pendingFallbackCompletion
                        pendingFallbackCompletion = null
                        cb?.invoke()
                    }
                })
                systemTts?.let(invokeSpeak)
            } else {
                systemTtsReady = false
                onFinished()
            }
        }
    }
}
