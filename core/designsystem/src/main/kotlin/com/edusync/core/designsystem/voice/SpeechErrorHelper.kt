package com.edusync.core.designsystem.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Clean SpeechRecognizer error classifier, fallback coordinator, and permission settings launcher.
 * Fully compatible from Android 7.0 (API 24) through Android 16 (API 36).
 */
object SpeechErrorHelper {

    // API 31+ constants mirrored as safe ints to avoid lint/field issues on Android 7–11 (API 24–30)
    private const val ERR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERR_LANGUAGE_UNAVAILABLE = 13

    data class SpeechErrorOutcome(
        val message: String,
        val isPermissionError: Boolean = false,
        val isNetworkError: Boolean = false,
        val fellBackToFreeCloud: Boolean = false,
        val preservedText: String = "",
        val shouldRetryInLiveMode: Boolean = false
    )

    fun handleError(
        context: Context,
        errorCode: Int,
        lastPartialText: String
    ): SpeechErrorOutcome {
        val preserved = lastPartialText.trim()
        val isLanguageUnavailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                errorCode == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
        } else {
            errorCode == ERR_LANGUAGE_UNAVAILABLE ||
                errorCode == ERR_LANGUAGE_NOT_SUPPORTED
        }

        if (isLanguageUnavailable) {
            VoicePreferences.setSttEngine(context, VoicePreferences.ENGINE_FREE_CLOUD)
            return SpeechErrorOutcome(
                message = "Language pack unavailable — switched to Free Cloud fallback.",
                fellBackToFreeCloud = true,
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )
        }

        return when (errorCode) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechErrorOutcome(
                message = "Microphone permission needed — tap to open app permissions.",
                isPermissionError = true,
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )

            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Network interrupted — kept what you said so far."
                } else {
                    "Network error during voice capture — check connection and retry."
                },
                isNetworkError = true,
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )

            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Stopped listening — kept what you said."
                } else {
                    "Didn't catch clear speech — tap to speak again or type."
                },
                preservedText = preserved,
                shouldRetryInLiveMode = preserved.isEmpty()
            )

            SpeechRecognizer.ERROR_AUDIO -> SpeechErrorOutcome(
                message = "Audio recording issue — tap to try again.",
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechErrorOutcome(
                message = "Mic is busy — wait a moment and tap again.",
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )

            else -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Voice capture ended — kept what you said."
                } else {
                    "Couldn't capture speech — tap to retry or type below."
                },
                preservedText = preserved,
                shouldRetryInLiveMode = false
            )
        }
    }

    /**
     * Builds a RecognizerIntent compatible with Android 7.0 (API 24) through Android 16 (API 36),
     * including OEM ROMs (Samsung/Xiaomi/OnePlus) that require EXTRA_CALLING_PACKAGE.
     */
    fun buildRecognizeIntent(context: Context, prompt: String? = null): Intent {
        val langTag = VoicePreferences.resolveSttLanguageTag(context)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (!prompt.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            }
        }
    }

    /**
     * Safely creates a SpeechRecognizer across API 24–36 devices, returning null if unavailable.
     */
    fun createSafeSpeechRecognizer(context: Context): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        return runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
    }

    fun openAppPermissionSettings(context: Context) {
        val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(appSettings) }.isSuccess
        if (!launched) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
