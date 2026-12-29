package com.edusync.core.designsystem.voice

import android.content.Context

/**
 * Local SharedPreferences store for AI Voice Assistant & TTS engine settings.
 */
object VoicePreferences {
    private const val PREFS_NAME = "edusync_voice_prefs"
    private const val KEY_VOICE = "selected_voice"
    private const val KEY_USE_OPENAI_FM = "use_openai_fm_tts"
    private const val KEY_AUTO_SPEAK = "auto_speak_ai_replies"
    private const val KEY_LANGUAGE = "speech_language"
    private const val KEY_VOICE_BANNER_DISMISSED = "voice_assistant_promo_dismissed"
    private const val KEY_STT_ENGINE = "stt_engine"
    private const val KEY_SARVAM_API_KEY = "stt_sarvam_api_key"
    private const val KEY_GEMINI_API_KEY = "stt_gemini_api_key"
    private const val KEY_GROQ_API_KEY = "stt_groq_api_key"

    const val LANG_AUTO = "auto"
    const val LANG_TAMIL = "ta-IN"
    const val LANG_ENGLISH = "en-IN"

    const val ENGINE_AUTO = "auto"
    const val ENGINE_GOOGLE_TA_IN = "google_ta_in"
    const val ENGINE_FREE_CLOUD = "free_cloud"
    const val ENGINE_SARVAM = "sarvam"
    const val ENGINE_GEMINI = "gemini"
    const val ENGINE_GROQ = "groq"

    val SUPPORTED_STT_ENGINES: List<Pair<String, String>> = listOf(
        ENGINE_AUTO to "Auto",
        ENGINE_GOOGLE_TA_IN to "Google ta-IN",
        ENGINE_FREE_CLOUD to "Free Cloud",
        ENGINE_SARVAM to "Sarvam",
        ENGINE_GEMINI to "Gemini",
        ENGINE_GROQ to "Groq"
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedVoice(context: Context): String {
        val raw = prefs(context).getString(KEY_VOICE, OpenAiFmTtsEngine.DEFAULT_VOICE)
        return OpenAiFmTtsEngine.resolveVoice(raw)
    }

    fun setSelectedVoice(context: Context, voice: String) {
        prefs(context).edit()
            .putString(KEY_VOICE, OpenAiFmTtsEngine.resolveVoice(voice))
            .apply()
    }

    fun isOpenAiFmEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_USE_OPENAI_FM, true)

    fun setOpenAiFmEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_USE_OPENAI_FM, enabled).apply()
    }

    fun isAutoSpeakEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SPEAK, true)

    fun setAutoSpeakEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SPEAK, enabled).apply()
    }

    fun getLanguageSetting(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, LANG_ENGLISH) ?: LANG_ENGLISH

    fun setLanguageSetting(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_LANGUAGE, lang).apply()
    }

    fun getLanguageDisplayLabel(lang: String): String = when (lang) {
        LANG_TAMIL -> "தமிழ் (ta-IN)"
        LANG_ENGLISH -> "English (en-IN)"
        LANG_AUTO -> "Auto"
        else -> lang
    }

    /**
     * Resolves the BCP-47 language tag to pass into SpeechRecognizer / RecognizerIntent.
     */
    fun resolveSttLanguageTag(context: Context): String {
        val engine = getSttEngine(context)
        if (engine == ENGINE_GOOGLE_TA_IN) return LANG_TAMIL
        return when (val lang = getLanguageSetting(context)) {
            LANG_TAMIL -> LANG_TAMIL
            LANG_ENGLISH -> LANG_ENGLISH
            LANG_AUTO -> java.util.Locale.getDefault().toLanguageTag().ifBlank { LANG_ENGLISH }
            else -> lang
        }
    }

    fun getSttEngine(context: Context): String =
        prefs(context).getString(KEY_STT_ENGINE, ENGINE_AUTO) ?: ENGINE_AUTO

    fun setSttEngine(context: Context, engine: String) {
        prefs(context).edit().putString(KEY_STT_ENGINE, engine).apply()
    }

    fun getSttEngineLabel(engine: String): String =
        SUPPORTED_STT_ENGINES.firstOrNull { it.first == engine }?.second ?: "Auto"

    /**
     * Returns the currently active STT provider label (resolving Auto against saved keys & language).
     */
    fun getActiveSttProviderLabel(context: Context): String {
        val engine = getSttEngine(context)
        if (engine != ENGINE_AUTO) return getSttEngineLabel(engine)
        return when {
            getSarvamApiKey(context).isNotBlank() -> "Sarvam (Auto)"
            getGeminiApiKey(context).isNotBlank() -> "Gemini (Auto)"
            getGroqApiKey(context).isNotBlank() -> "Groq (Auto)"
            getLanguageSetting(context) == LANG_TAMIL -> "Google ta-IN (Auto)"
            else -> "Free Cloud (Auto)"
        }
    }

    fun getSarvamApiKey(context: Context): String =
        prefs(context).getString(KEY_SARVAM_API_KEY, "")?.trim().orEmpty()

    fun setSarvamApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_SARVAM_API_KEY, key.trim()).apply()
    }

    fun getGeminiApiKey(context: Context): String =
        prefs(context).getString(KEY_GEMINI_API_KEY, "")?.trim().orEmpty()

    fun setGeminiApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_GEMINI_API_KEY, key.trim()).apply()
    }

    fun getGroqApiKey(context: Context): String =
        prefs(context).getString(KEY_GROQ_API_KEY, "")?.trim().orEmpty()

    fun setGroqApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_GROQ_API_KEY, key.trim()).apply()
    }

    fun isVoicePromoDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOICE_BANNER_DISMISSED, false)

    fun setVoicePromoDismissed(context: Context, dismissed: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOICE_BANNER_DISMISSED, dismissed).apply()
    }
}
