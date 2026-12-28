package com.edusync.feature.stage1.common

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

class Stage1SpeechHelper(context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile var isReady = false
        private set
    private var englishFemaleVoice: Voice? = null
    private var tamilFemaleVoice: Voice? = null
    private var onReadyCallback: (() -> Unit)? = null
    private var onPlaybackStateListener: ((playing: Boolean) -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale.US
                englishFemaleVoice = pickBestFemaleVoice(
                    engine,
                    preferredLocales = listOf(Locale.forLanguageTag("en-IN"), Locale.US, Locale.UK),
                    preferredNames = listOf(
                        "en-in-x-ene-network", "en-in-x-ena-network", "en-in-x-ene-local",
                        "en-us-x-sfg-network", "en-us-x-tpf-network", "en-us-x-iog-network",
                        "en-us-x-sfg-local", "en-gb-x-gba-network"
                    )
                )
                tamilFemaleVoice = pickBestFemaleVoice(
                    engine,
                    preferredLocales = listOf(Locale.forLanguageTag("ta-IN")),
                    preferredNames = listOf("ta-in-x-tac-network", "ta-in-x-tac-local")
                )
                englishFemaleVoice?.let { engine.voice = it }
                engine.setSpeechRate(0.96f)
                engine.setPitch(1.03f)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { onPlaybackStateListener?.invoke(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { onPlaybackStateListener?.invoke(false) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { onPlaybackStateListener?.invoke(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { onPlaybackStateListener?.invoke(false) }
                    }
                })
                isReady = true
                mainHandler.post {
                    onReadyCallback?.invoke()
                    onReadyCallback = null
                }
            }
        }
    }

    fun setOnReadyListener(callback: () -> Unit) {
        if (isReady) {
            callback()
        } else {
            onReadyCallback = callback
        }
    }

    fun setOnPlaybackStateListener(listener: ((playing: Boolean) -> Unit)?) {
        onPlaybackStateListener = listener
    }

    fun speak(text: String) {
        if (!isReady) {
            onPlaybackStateListener?.invoke(false)
            return
        }
        val engine = tts ?: return
        val hasTamil = text.any { it in '\u0B80'..'\u0BFF' }
        if (hasTamil) {
            tamilFemaleVoice?.let { engine.voice = it } ?: run { engine.language = Locale.forLanguageTag("ta-IN") }
        } else {
            englishFemaleVoice?.let { engine.voice = it } ?: run { engine.language = Locale.US }
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "stage1_tts_${System.nanoTime()}")
    }

    fun stop() {
        tts?.stop()
        mainHandler.post { onPlaybackStateListener?.invoke(false) }
    }

    fun release() {
        onReadyCallback = null
        onPlaybackStateListener = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun pickBestFemaleVoice(
        engine: TextToSpeech,
        preferredLocales: List<Locale>,
        preferredNames: List<String>
    ): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        if (voices.isEmpty()) return null

        val langCodes = preferredLocales.map { it.language }.toSet()
        val candidates = voices.filter { v ->
            val loc = v.locale ?: return@filter false
            loc.language in langCodes && !v.isNetworkConnectionRequired
        }.ifEmpty {
            voices.filter { v -> v.locale?.language?.let { it in langCodes } == true }
        }
        if (candidates.isEmpty()) return null

        // 1. Exact preferred Google high-quality female voice name match
        for (name in preferredNames) {
            candidates.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
        }

        // 2. Score by female feature/hint + quality + locale preference
        return candidates.maxByOrNull { v ->
            var score = v.quality
            val lowerName = v.name.lowercase(Locale.US)
            val features = runCatching { v.features }.getOrNull().orEmpty().joinToString(" ").lowercase(Locale.US)
            if (features.contains("female") || lowerName.contains("female")) score += 500
            if (lowerName.contains("-ene-") || lowerName.contains("-ena-") ||
                lowerName.contains("-sfg-") || lowerName.contains("-tpf-") ||
                lowerName.contains("-tac-")
            ) score += 300
            if (features.contains("male") && !features.contains("female")) score -= 400
            if (v.locale == preferredLocales.firstOrNull()) score += 100
            score
        }
    }
}
