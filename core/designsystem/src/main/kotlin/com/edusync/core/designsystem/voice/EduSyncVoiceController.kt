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
import java.util.concurrent.atomic.AtomicInteger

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
    private val speakGeneration = AtomicInteger(0)

    @Volatile
    private var systemTts: TextToSpeech? = null
    @Volatile
    private var systemTtsReady = false
    @Volatile
    private var pendingUtteranceId: String? = null
    @Volatile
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
        val myGen = speakGeneration.incrementAndGet()

        val voice = OpenAiFmTtsEngine.resolveVoice(
            voiceOverride ?: VoicePreferences.getSelectedVoice(appContext)
        )
        val useOpenAi = VoicePreferences.isOpenAiFmEnabled(appContext)
        val lang = VoicePreferences.getLanguageSetting(appContext)

        _isSpeaking.value = true
        val reportStatus: (String) -> Unit = { s ->
            if (speakGeneration.get() == myGen) {
                _statusText.value = s
                onStatusChanged?.invoke(s)
            }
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
                    if (speakGeneration.get() != myGen) return@launch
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
                    myGen = myGen,
                    onFinished = {
                        scope.launch {
                            if (speakGeneration.get() != myGen) return@launch
                            _isSpeaking.value = false
                            reportStatus("Ready")
                            onFinished?.invoke()
                        }
                    }
                )
            } catch (_: CancellationException) {
                // Interrupted cleanly
            } catch (_: Throwable) {
                if (speakGeneration.get() == myGen) {
                    _isSpeaking.value = false
                    reportStatus("Ready")
                    onFinished?.invoke()
                }
            }
        }
    }

    fun stop() {
        speakGeneration.incrementAndGet()
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        openAiEngine.stop()
        pendingUtteranceId = null
        pendingFallbackCompletion = null
        try {
            systemTts?.stop()
        } catch (_: Throwable) {
            // Safe stop
        }
        _isSpeaking.value = false
        _statusText.value = "Idle"
    }

    private fun finishFallbackUtterance(utteranceId: String?) {
        val expected = pendingUtteranceId ?: return
        if (utteranceId != null && utteranceId != expected) return
        pendingUtteranceId = null
        val cb = pendingFallbackCompletion
        pendingFallbackCompletion = null
        cb?.invoke()
    }

    private fun speakWithSystemTts(
        context: Context,
        text: String,
        languageSetting: String,
        myGen: Int,
        onFinished: () -> Unit
    ) {
        val invokeSpeak: (TextToSpeech) -> Unit = { tts ->
            if (speakGeneration.get() == myGen) {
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
                    val utteranceId = UUID.randomUUID().toString()
                    pendingUtteranceId = utteranceId
                    pendingFallbackCompletion = onFinished
                    val params = Bundle()
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                } catch (_: Throwable) {
                    onFinished()
                }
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
                        finishFallbackUtterance(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        finishFallbackUtterance(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        finishFallbackUtterance(utteranceId)
                    }
                })
                if (speakGeneration.get() == myGen) {
                    systemTts?.let(invokeSpeak)
                }
            } else {
                systemTtsReady = false
                if (speakGeneration.get() == myGen) {
                    onFinished()
                }
            }
        }
    }
}
