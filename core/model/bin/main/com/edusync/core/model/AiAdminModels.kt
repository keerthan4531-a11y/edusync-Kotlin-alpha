package com.edusync.core.model

enum class RoutingStreamMode {
    TEXT,
    STREAM,
    IMAGE
}

data class AiTierConfig(
    val id: String,
    val name: String,
    val providerLabel: String,
    val endpoint: String,
    val modelId: String,
    val apiKey: String = "",
    val priority: Int,
    val enabled: Boolean = true,
    val isImageTier: Boolean = false,
    val timeoutMs: Int = 20000
)

data class AiRoutingRule(
    val id: String,
    val stageLabel: String,
    val feature: AiFeature,
    val preferredTierId: String,
    val fallbackEnabled: Boolean = true,
    val mode: RoutingStreamMode = RoutingStreamMode.STREAM,
    val maxTokens: Int = 1024,
    val guardrailStrict: Boolean = true
)

data class AiGuardrailPolicy(
    val strictPrivacyFilter: Boolean = true,
    val maskKeysInLogs: Boolean = true,
    val blockUnsafePrompts: Boolean = true,
    val autoFailoverOnTimeout: Boolean = true
)

data class AiBenchmarkCase(
    val id: String,
    val stage: String,
    val feature: AiFeature,
    val role: UserRole,
    val prompt: String,
    val lastModelUsed: String = "Not run",
    val lastLatencyMs: Long = 0L,
    val lastStatus: String = "Pending"
)
