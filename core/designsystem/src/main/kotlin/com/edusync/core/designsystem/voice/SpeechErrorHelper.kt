package com.edusync.core.designsystem.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Clean SpeechRecognizer error classifier, intent builder, service resolver, and fallback coordinator.
 * Fully compatible from Android 7.0 (API 24) through Android 16 (API 36), including OEM ROMs.
 */
object SpeechErrorHelper {

    // API 31+ constants mirrored as safe ints to avoid lint/field issues on Android 7–11 (API 24–30)
    private const val ERR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERR_LANGUAGE_UNAVAILABLE = 13

    private const val COMPLETE_SILENCE_MS = 3500L
    private const val POSSIBLY_COMPLETE_SILENCE_MS = 2500L
    private const val MINIMUM_SPEECH_MS = 1500L

    data class SpeechErrorOutcome(
        val message: String,
        val isPermissionError: Boolean = false,
        val isNetworkError: Boolean = false,
        val fellBackToFreeCloud: Boolean = false,
        val preservedText: String = "",
        val shouldRetryInLiveMode: Boolean = false,
        val shouldTrySystemFallback: Boolean = false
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
                message = "Language pack unavailable — switching to cloud voice input.",
                fellBackToFreeCloud = true,
                preservedText = preserved,
                shouldTrySystemFallback = preserved.isEmpty()
            )
        }

        return when (errorCode) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechErrorOutcome(
                message = "Microphone permission needed — tap to open app permissions.",
                isPermissionError = true,
                preservedText = preserved
            )

            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Network interrupted — kept what you said so far."
                } else {
                    "Network error during voice capture — check connection and retry."
                },
                isNetworkError = true,
                preservedText = preserved
            )

            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Stopped listening — kept what you said."
                } else {
                    "Didn't catch clear speech — speak closer to the mic or tap again."
                },
                preservedText = preserved,
                shouldRetryInLiveMode = preserved.isEmpty()
            )

            SpeechRecognizer.ERROR_AUDIO -> SpeechErrorOutcome(
                message = "Audio input issue — opening system voice capture.",
                preservedText = preserved,
                shouldTrySystemFallback = preserved.isEmpty()
            )

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechErrorOutcome(
                message = "Mic is resetting — try again in a moment.",
                preservedText = preserved,
                shouldTrySystemFallback = preserved.isEmpty()
            )

            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Voice capture ended — kept what you said."
                } else {
                    "Inline voice unavailable — opening system voice capture."
                },
                preservedText = preserved,
                shouldTrySystemFallback = preserved.isEmpty()
            )

            else -> SpeechErrorOutcome(
                message = if (preserved.isNotEmpty()) {
                    "Voice capture ended — kept what you said."
                } else {
                    "Couldn't capture speech — tap to retry or type below."
                },
                preservedText = preserved,
                shouldTrySystemFallback = preserved.isEmpty()
            )
        }
    }

    /**
     * Builds a rock-solid RecognizerIntent compatible with Android 7–16 and OEM ROMs:
     * includes EXTRA_CALLING_PACKAGE, EXTRA_PREFER_OFFLINE=false, and generous silence timeouts
     * so normal pauses don't abort with ERROR_NO_MATCH prematurely.
     */
    fun buildRecognizeIntent(
        context: Context,
        prompt: String? = null,
        languageOverride: String? = null
    ): Intent {
        val langTag = languageOverride?.takeIf { it.isNotBlank() }
            ?: VoicePreferences.resolveSttLanguageTag(context)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, COMPLETE_SILENCE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, POSSIBLY_COMPLETE_SILENCE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, MINIMUM_SPEECH_MS)
            if (!prompt.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            }
        }
    }

    /**
     * Resolves the best available RecognitionService ComponentName (preferring Google's service
     * if multiple apps register RecognitionService) and creates a safe SpeechRecognizer bound
     * to applicationContext so Activity/Fragment views never leak.
     */
    fun createSafeSpeechRecognizer(context: Context): SpeechRecognizer? {
        val appCtx = context.applicationContext
        if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) return null

        val preferredComponent = resolvePreferredRecognitionComponent(appCtx)
        if (preferredComponent != null) {
            val bound = runCatching {
                SpeechRecognizer.createSpeechRecognizer(appCtx, preferredComponent)
            }.getOrNull()
            if (bound != null) return bound
        }
        return runCatching { SpeechRecognizer.createSpeechRecognizer(appCtx) }.getOrNull()
    }

    private fun resolvePreferredRecognitionComponent(context: Context): ComponentName? {
        return runCatching {
            val defaultSetting = Settings.Secure.getString(
                context.contentResolver,
                "voice_recognition_service"
            )
            if (!defaultSetting.isNullOrBlank()) {
                ComponentName.unflattenFromString(defaultSetting)?.let { return it }
            }
            val queryIntent = Intent("android.speech.RecognitionService")
            @Suppress("DEPRECATION")
            val services = context.packageManager.queryIntentServices(queryIntent, 0)
            val googleSvc = services.firstOrNull {
                it.serviceInfo.packageName == "com.google.android.googlequicksearchbox"
            } ?: services.firstOrNull {
                it.serviceInfo.packageName.contains("google", ignoreCase = true)
            }
            googleSvc?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
        }.getOrNull()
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
