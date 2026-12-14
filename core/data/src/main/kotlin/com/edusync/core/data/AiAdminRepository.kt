package com.edusync.core.data

import com.edusync.core.ai.AiConfig
import com.edusync.core.ai.AiRouteAttempt
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.model.AiBenchmarkCase
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiGuardrailPolicy
import com.edusync.core.model.AiRequest
import com.edusync.core.model.AiRoutingRule
import com.edusync.core.model.AiTierConfig
import com.edusync.core.model.RoutingStreamMode
import com.edusync.core.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.util.Locale

object AiAdminRepository {

    private var saveStore: ((String) -> Unit)? = null

    private fun seedTiers(): List<AiTierConfig> = AiConfig.defaultTiers()

    private fun seedRoutingRules(): List<AiRoutingRule> = listOf(
        AiRoutingRule("rr_chat", "Stage 1 • Fluency Chat", AiFeature.CHAT, AiConfig.TIER_CHATGPT_FREE, true, RoutingStreamMode.STREAM, 1024, true),
        AiRoutingRule("rr_writing", "Stage 1 • Writing & Speaking Eval", AiFeature.WRITING_GRADE, AiConfig.TIER_GEMINI_DIRECT, true, RoutingStreamMode.TEXT, 1536, true),
        AiRoutingRule("rr_code", "Stage 2 • Coding Arena Review", AiFeature.CODE_REVIEW, AiConfig.TIER_GEMINI_DIRECT, true, RoutingStreamMode.STREAM, 2048, true),
        AiRoutingRule("rr_idea", "Stage 3 • Project Idea & Briefs", AiFeature.IDEA_GEN, AiConfig.TIER_CHATGPT_FREE, true, RoutingStreamMode.TEXT, 1024, true),
        AiRoutingRule("rr_interview", "Stage 4 • Mock Interviewer", AiFeature.MOCK_INTERVIEW, AiConfig.TIER_GEMINI_DIRECT, true, RoutingStreamMode.STREAM, 1536, true),
        AiRoutingRule("rr_resume", "Stage 4 • Resume Scorer", AiFeature.RESUME_SCORER, AiConfig.TIER_LLM7, true, RoutingStreamMode.TEXT, 1280, true),
        AiRoutingRule("rr_faculty", "Faculty • Co-Pilot", AiFeature.FACULTY_COMMAND, AiConfig.TIER_CHATGPT_FREE, true, RoutingStreamMode.STREAM, 1536, true),
        AiRoutingRule("rr_hod", "HOD • Executive Analytics", AiFeature.HOD_COMMAND, AiConfig.TIER_GEMINI_DIRECT, true, RoutingStreamMode.STREAM, 2048, true),
        AiRoutingRule("rr_admin", "AI Admin • Studio Control", AiFeature.ADMIN_COMMAND, AiConfig.TIER_CHATGPT_FREE, true, RoutingStreamMode.STREAM, 2048, true)
    )

    private fun seedBenchmarks(): List<AiBenchmarkCase> = listOf(
        AiBenchmarkCase("bm_1", "Stage 1", AiFeature.WRITING_GRADE, UserRole.STUDENT, "Score a 3-sentence intro on leadership clarity and give 2 crisp tips."),
        AiBenchmarkCase("bm_2", "Stage 2", AiFeature.CODE_REVIEW, UserRole.STUDENT, "Review Two Sum HashMap O(n) Kotlin function for edge cases cleanly."),
        AiBenchmarkCase("bm_3", "Stage 4", AiFeature.MOCK_INTERVIEW, UserRole.STUDENT, "Ask one concise Android ViewBinding lifecycle interview question."),
        AiBenchmarkCase("bm_4", "Faculty", AiFeature.FACULTY_COMMAND, UserRole.FACULTY, "Suggest 2 rubric criteria for Distributed Systems Raft assignment."),
        AiBenchmarkCase("bm_5", "HOD", AiFeature.HOD_COMMAND, UserRole.HOD, "Summarize department approval backlog action plan in 3 bullets.")
    )

    private val _tiers = seedTiers().toMutableList()
    private val _rules = seedRoutingRules().toMutableList()
    private val _benchmarks = seedBenchmarks().toMutableList()
    private var _guardrails = AiGuardrailPolicy()

    private val _tiersState = MutableStateFlow(_tiers.toList())
    val tiersState: StateFlow<List<AiTierConfig>> = _tiersState.asStateFlow()

    private val _routingRulesState = MutableStateFlow(_rules.toList())
    val routingRulesState: StateFlow<List<AiRoutingRule>> = _routingRulesState.asStateFlow()

    private val _guardrailsState = MutableStateFlow(_guardrails)
    val guardrailsState: StateFlow<AiGuardrailPolicy> = _guardrailsState.asStateFlow()

    private val _benchmarksState = MutableStateFlow(_benchmarks.toList())
    val benchmarksState: StateFlow<List<AiBenchmarkCase>> = _benchmarksState.asStateFlow()

    private val _attemptsState = MutableStateFlow(AiConfig.recentAttempts())
    val attemptsState: StateFlow<List<AiRouteAttempt>> = _attemptsState.asStateFlow()

    init {
        pushToAiConfig()
    }

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        } else {
            pushToAiConfig()
            emitAll()
        }
    }

    fun isValidHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    @Synchronized
    fun tiers(): List<AiTierConfig> = _tiers.sortedBy { it.priority }

    @Synchronized
    fun activeTiersCount(): Int = _tiers.count { it.enabled }

    @Synchronized
    fun routingRules(): List<AiRoutingRule> = _rules.toList()

    @Synchronized
    fun guardrails(): AiGuardrailPolicy = _guardrails

    @Synchronized
    fun benchmarks(): List<AiBenchmarkCase> = _benchmarks.toList()

    fun recentAttempts(): List<AiRouteAttempt> {
        val live = AiConfig.recentAttempts()
        _attemptsState.value = live
        return live
    }

    @Synchronized
    fun setTierEnabled(tierId: String, enabled: Boolean) {
        val idx = _tiers.indexOfFirst { it.id == tierId }
        if (idx >= 0) {
            _tiers[idx] = _tiers[idx].copy(enabled = enabled)
            pushToAiConfig()
            emitAll()
            persist()
        }
    }

    @Synchronized
    fun updateTierConfig(
        tierId: String,
        endpoint: String,
        modelId: String,
        apiKey: String,
        priority: Int,
        timeoutMs: Int
    ): Boolean {
        val cleanUrl = endpoint.trim()
        val cleanModel = modelId.trim()
        if (!isValidHttpsUrl(cleanUrl) || cleanModel.isEmpty()) return false
        val idx = _tiers.indexOfFirst { it.id == tierId }
        if (idx < 0) return false
        _tiers[idx] = _tiers[idx].copy(
            endpoint = cleanUrl,
            modelId = cleanModel,
            apiKey = apiKey.trim(),
            priority = priority.coerceIn(1, 10),
            timeoutMs = timeoutMs.coerceIn(5000, 60000)
        )
        _tiers.sortBy { it.priority }
        pushToAiConfig()
        emitAll()
        persist()
        return true
    }

    @Synchronized
    fun moveTierPriority(tierId: String, delta: Int) {
        val sorted = _tiers.sortedBy { it.priority }.toMutableList()
        val idx = sorted.indexOfFirst { it.id == tierId }
        val target = (idx + delta).coerceIn(0, sorted.lastIndex.coerceAtLeast(0))
        if (idx < 0 || idx == target) return
        val item = sorted.removeAt(idx)
        sorted.add(target, item)
        sorted.forEachIndexed { pos, t -> sorted[pos] = t.copy(priority = pos + 1) }
        _tiers.clear()
        _tiers.addAll(sorted)
        pushToAiConfig()
        emitAll()
        persist()
    }

    @Synchronized
    fun updateRoutingRule(
        ruleId: String,
        preferredTierId: String,
        fallbackEnabled: Boolean,
        mode: RoutingStreamMode,
        maxTokens: Int,
        guardrailStrict: Boolean
    ) {
        val idx = _rules.indexOfFirst { it.id == ruleId }
        if (idx < 0) return
        _rules[idx] = _rules[idx].copy(
            preferredTierId = preferredTierId,
            fallbackEnabled = fallbackEnabled,
            mode = mode,
            maxTokens = maxTokens.coerceIn(128, 8192),
            guardrailStrict = guardrailStrict
        )
        pushToAiConfig()
        emitAll()
        persist()
    }

    @Synchronized
    fun updateGuardrails(updated: AiGuardrailPolicy) {
        _guardrails = updated
        pushToAiConfig()
        emitAll()
        persist()
    }

    @Synchronized
    fun resetDefaults() {
        _tiers.apply { clear(); addAll(seedTiers()) }
        _rules.apply { clear(); addAll(seedRoutingRules()) }
        _benchmarks.apply { clear(); addAll(seedBenchmarks()) }
        _guardrails = AiGuardrailPolicy()
        pushToAiConfig()
        emitAll()
        persist()
    }

    suspend fun probeTier(tierId: String): AiRouteAttempt? {
        val tier = tiers().find { it.id == tierId } ?: return null
        val gw = AiServiceLocator.gateway
        val attempt = if (gw is MultiTierAiGateway) {
            gw.probeTier(tier)
        } else {
            val res = gw.generate(
                AiRequest("Admin Probe", AiFeature.ADMIN_COMMAND, UserRole.AI_ADMIN, "Ping")
            )
            AiRouteAttempt(
                tier = "${tier.name} (Probe)",
                model = tier.modelId,
                endpoint = tier.endpoint,
                success = res.isConfigured,
                detail = res.message.take(120),
                latencyMs = res.latencyMs
            ).also { AiConfig.recordAttempt(it) }
        }
        _attemptsState.value = AiConfig.recentAttempts()
        return attempt
    }

    suspend fun runBenchmarkCase(caseId: String): AiBenchmarkCase? {
        val target = synchronized(this) { _benchmarks.find { it.id == caseId } } ?: return null
        val res = AiServiceLocator.gateway.generate(
            AiRequest(
                stage = target.stage,
                feature = target.feature,
                role = target.role,
                prompt = target.prompt
            )
        )
        val updated = target.copy(
            lastModelUsed = res.modelLabel,
            lastLatencyMs = res.latencyMs,
            lastStatus = if (res.isConfigured) "Passed" else "Failed"
        )
        synchronized(this) {
            val idx = _benchmarks.indexOfFirst { it.id == caseId }
            if (idx >= 0) _benchmarks[idx] = updated
            emitAll()
            persist()
        }
        return updated
    }

    fun clearAttempts() {
        AiConfig.resetRecentAttempts()
        _attemptsState.value = emptyList()
    }

    fun successRatePercent(): Int {
        val list = AiConfig.recentAttempts()
        if (list.isEmpty()) return 100
        return (list.count { it.success } * 100) / list.size
    }

    fun medianLatencyMs(): Long {
        val latencies = AiConfig.recentAttempts().map { it.latencyMs }.sorted()
        if (latencies.isEmpty()) return 0L
        return latencies[latencies.size / 2]
    }

    fun p95LatencyMs(): Long {
        val latencies = AiConfig.recentAttempts().map { it.latencyMs }.sorted()
        if (latencies.isEmpty()) return 0L
        val idx = ((latencies.size - 1) * 0.95).toInt().coerceIn(0, latencies.lastIndex)
        return latencies[idx]
    }

    fun latencySeries(): Pair<List<Float>, String> {
        val latencies = AiConfig.recentAttempts().take(7).reversed().map { it.latencyMs.toFloat().coerceAtLeast(10f) }
        if (latencies.isEmpty()) {
            return listOf(180f, 195f, 170f, 210f, 190f, 185f, 180f) to "Idle"
        }
        val padded = if (latencies.size < 7) {
            List(7 - latencies.size) { latencies.first() } + latencies
        } else {
            latencies
        }
        val rate = successRatePercent()
        return padded to "$rate% OK"
    }

    fun exportSanitizedTelemetryReport(): String = buildString {
        appendLine("EduSync INIXA Gateway Telemetry Report")
        appendLine("Active Tiers: ${activeTiersCount()}/${_tiers.size} | Success Rate: ${successRatePercent()}%")
        appendLine("Latency: P50=${medianLatencyMs()}ms | P95=${p95LatencyMs()}ms")
        appendLine()
        appendLine("Configured Tiers:")
        tiers().forEach { t ->
            val keyMask = if (t.apiKey.isBlank()) "None" else AiConfig.maskSecret(t.apiKey)
            appendLine("- [${if (t.enabled) "ON" else "OFF"}] #${t.priority} ${t.name} | Model=${t.modelId} | Key=$keyMask | ${AiConfig.sanitizeEndpoint(t.endpoint)}")
        }
        appendLine()
        val recent = AiConfig.recentAttempts()
        appendLine("Recent Route Attempts (${recent.size}):")
        if (recent.isEmpty()) {
            appendLine("- No inference requests recorded yet.")
        } else {
            recent.take(20).forEach { a ->
                appendLine("- [${if (a.success) "OK" else "ERR"}] ${a.tier} (${a.model}) · ${a.latencyMs}ms · ${AiConfig.sanitizeDetail(a.detail)}")
            }
        }
    }

    fun buildAiAdminSnapshotContext(): String {
        val attempts = AiConfig.recentAttempts()
        val enabledList = tiers().filter { it.enabled }.joinToString(", ") { "${it.name} (${it.modelId})" }.ifBlank { "None" }
        val disabledList = tiers().filterNot { it.enabled }.joinToString(", ") { it.name }.ifBlank { "None" }
        val recentErrs = attempts.filterNot { it.success }.take(3).joinToString("; ") { "${it.tier}: ${AiConfig.sanitizeDetail(it.detail)}" }.ifBlank { "None" }
        return buildString {
            appendLine("Live INIXA AI Admin Control Plane Snapshot:")
            appendLine("- Active Tiers (${activeTiersCount()}/${_tiers.size}): $enabledList")
            appendLine("- Disabled Tiers: $disabledList")
            appendLine("- Routing Rules: ${_rules.size} | Benchmarks Tracked: ${_benchmarks.size}")
            appendLine("- Guardrails: StrictPrivacy=${_guardrails.strictPrivacyFilter}, MaskLogs=${_guardrails.maskKeysInLogs}, AutoFailover=${_guardrails.autoFailoverOnTimeout}")
            appendLine("- Telemetry (${attempts.size} calls): Success=${successRatePercent()}%, P50=${medianLatencyMs()}ms, P95=${p95LatencyMs()}ms")
            appendLine("- Recent Failures: $recentErrs")
            appendLine("Answer using ONLY these live gateway metrics cleanly and concisely.")
        }
    }

    private fun pushToAiConfig() {
        AiConfig.syncTiers(_tiers.toList())
        AiConfig.syncRoutingRules(_rules.toList())
        AiConfig.updateGuardrails(_guardrails)
    }

    private fun emitAll() {
        _tiersState.value = _tiers.sortedBy { it.priority }
        _routingRulesState.value = _rules.toList()
        _guardrailsState.value = _guardrails
        _benchmarksState.value = _benchmarks.toList()
        _attemptsState.value = AiConfig.recentAttempts()
    }

    private fun persist() {
        saveStore?.let { save ->
            runCatching { save(serializeState()) }
        }
    }

    internal fun serializeState(): String = buildString {
        _tiers.forEach { t ->
            appendLine(joinFields("TR", t.id, t.name, t.providerLabel, t.endpoint, t.modelId, t.apiKey, t.priority, t.enabled, t.isImageTier, t.timeoutMs))
        }
        _rules.forEach { r ->
            appendLine(joinFields("RR", r.id, r.stageLabel, r.feature.name, r.preferredTierId, r.fallbackEnabled, r.mode.name, r.maxTokens, r.guardrailStrict))
        }
        _benchmarks.forEach { b ->
            appendLine(joinFields("BM", b.id, b.stage, b.feature.name, b.role.name, b.prompt, b.lastModelUsed, b.lastLatencyMs, b.lastStatus))
        }
        appendLine(joinFields("GP", _guardrails.strictPrivacyFilter, _guardrails.maskKeysInLogs, _guardrails.blockUnsafePrompts, _guardrails.autoFailoverOnTimeout))
    }

    internal fun restoreState(raw: String) {
        val tiers = mutableListOf<AiTierConfig>()
        val rules = mutableListOf<AiRoutingRule>()
        val benches = mutableListOf<AiBenchmarkCase>()
        var parsedGuard: AiGuardrailPolicy? = null

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = splitFields(line)
                when (p.firstOrNull()) {
                    "TR" -> if (p.size >= 11) {
                        tiers += AiTierConfig(p[1], p[2], p[3], p[4], p[5], p[6], p[7].toInt(), p[8].toBoolean(), p[9].toBoolean(), p[10].toInt())
                    }
                    "RR" -> if (p.size >= 9) {
                        rules += AiRoutingRule(p[1], p[2], AiFeature.valueOf(p[3]), p[4], p[5].toBoolean(), RoutingStreamMode.valueOf(p[6]), p[7].toInt(), p[8].toBoolean())
                    }
                    "BM" -> if (p.size >= 9) {
                        benches += AiBenchmarkCase(p[1], p[2], AiFeature.valueOf(p[3]), UserRole.valueOf(p[4]), p[5], p[6], p[7].toLong(), p[8])
                    }
                    "GP" -> if (p.size >= 5) {
                        parsedGuard = AiGuardrailPolicy(p[1].toBoolean(), p[2].toBoolean(), p[3].toBoolean(), p[4].toBoolean())
                    }
                }
            }
        }
        if (tiers.isNotEmpty()) _tiers.apply { clear(); addAll(tiers.sortedBy { it.priority }) }
        if (rules.isNotEmpty()) _rules.apply { clear(); addAll(rules) }
        if (benches.isNotEmpty()) _benchmarks.apply { clear(); addAll(benches) }
        parsedGuard?.let { _guardrails = it }
        pushToAiConfig()
        emitAll()
    }

    private fun joinFields(vararg values: Any): String =
        values.joinToString("|") { escapeField(it.toString()) }

    private fun escapeField(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun splitFields(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                when (line[i + 1]) {
                    '\\' -> current.append('\\')
                    'p' -> current.append('|')
                    'n' -> current.append('\n')
                    'r' -> current.append('\r')
                    else -> current.append(line[i + 1])
                }
                i += 2
            } else if (ch == '|') {
                result.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        result.add(current.toString())
        return result
    }
}
