package com.edusync.core.ai

data class AiRouteAttempt(
    val tier: String,
    val model: String,
    val endpoint: String,
    val success: Boolean,
    val detail: String,
    val latencyMs: Long
)

object AiConfig {
    @Volatile
    var chatGptFreeUrl: String = "https://chatgpt-proxy-chi-five.vercel.app/v1/chat/completions"

    @Volatile
    var freeApiBaseUrl: String = "http://127.0.0.1:8787"

    @Volatile
    var freeApiKey: String = ""

    @Volatile
    var llm7Url: String = "https://api.llm7.io/v1/chat/completions"

    @Volatile
    var llm7ApiKey: String = ""

    @Volatile
    var kiloUrl: String = "https://api.kilo.ai/api/gateway/chat/completions"

    @Volatile
    var imageModel: String = "channel-snap"

    const val MODEL_CHATGPT_FREE = "auto"
    const val MODEL_GEMINI_NEXUS = "gemini-3.7-flash"
    const val MODEL_GPT_LUNA = "gpt-5.6-luna-b"
    const val MODEL_LLM7 = "default"
    const val MODEL_KILO = "kilo-auto/free"

    private val _recentAttempts = mutableListOf<AiRouteAttempt>()

    fun recordAttempt(attempt: AiRouteAttempt) {
        synchronized(_recentAttempts) {
            _recentAttempts.add(0, attempt)
            if (_recentAttempts.size > 40) {
                _recentAttempts.removeAt(_recentAttempts.lastIndex)
            }
        }
    }

    fun recentAttempts(): List<AiRouteAttempt> = synchronized(_recentAttempts) {
        _recentAttempts.toList()
    }
}
