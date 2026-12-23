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
        prefs(context).getString(KEY_LANGUAGE, "en-IN") ?: "en-IN"

    fun setLanguageSetting(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_LANGUAGE, lang).apply()
    }

    fun isVoicePromoDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOICE_BANNER_DISMISSED, false)

    fun setVoicePromoDismissed(context: Context, dismissed: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOICE_BANNER_DISMISSED, dismissed).apply()
    }
}
