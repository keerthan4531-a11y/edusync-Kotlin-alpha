package com.edusync.feature.aiadmin.models

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AiGuardrailPolicy
import com.edusync.core.model.AiTierConfig
import com.edusync.feature.aiadmin.common.AiAdminUiHelpers
import com.edusync.feature.aiadmin.common.AiAdminUiLogic
import com.edusync.feature.aiadmin.databinding.FragmentAiAdminModelsBinding
import com.edusync.feature.aiadmin.databinding.LayoutAiAdminModelsBelowFoldBinding
import com.edusync.feature.aiadmin.studio.AiAdminStudioFragment
import kotlinx.coroutines.launch

class AiAdminModelsFragment : Fragment() {

    private var _binding: FragmentAiAdminModelsBinding? = null
    private val binding get() = _binding!!

    private var _belowFoldBinding: LayoutAiAdminModelsBelowFoldBinding? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiAdminModelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        val session = SessionRepository.session.value
        binding.tvAdminGreeting.text = "Model Gateway"
        binding.tvAdminSubtitle.text = "${session?.name ?: "INIXA Admin"} · Multi-Tier Control Plane"

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = AiAdminUiHelpers.dp(ctx, 106),
            minBottomPad = AiAdminUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)

        binding.btnOpenAdminStudio.setOnClickListener {
            Haptics.nav(it, dragging = false)
            AiAdminUiHelpers.navigateTo(this, AiAdminStudioFragment())
        }

        AiAdminUiHelpers.bindPullToRefresh(binding.pullToRefresh) {
            AiAdminRepository.recentAttempts()
            renderTopTelemetry()
            renderBelowFoldTiers()
            GlassToast.show(requireContext(), "Gateway telemetry refreshed")
        }

        renderTopTelemetry()

        LazySectionInflator.inflateAfterFirstFrame(
            hostRoot = binding.root,
            stub = binding.stubAdminBelowFold
        ) { inflated ->
            if (_binding == null) return@inflateAfterFirstFrame
            val below = LayoutAiAdminModelsBelowFoldBinding.bind(inflated)
            _belowFoldBinding = below

            below.quickAdminPing.setOnClickListener {
                Haptics.nav(it, dragging = false)
                pingFirstActiveTier()
            }
            below.quickAdminGuardrails.setOnClickListener {
                Haptics.nav(it, dragging = false)
                showGuardrailsSheet()
            }
            below.quickAdminExport.setOnClickListener {
                Haptics.nav(it, dragging = false)
                shareTelemetryReport()
            }
            below.quickAdminReset.setOnClickListener {
                Haptics.nav(it, dragging = false)
                showResetConfirmationSheet()
            }
            renderBelowFoldTiers()
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            renderTopTelemetry()
            renderBelowFoldTiers()
        }
    }

    private fun renderTopTelemetry() {
        val tiers = AiAdminRepository.tiers()
        val active = AiAdminRepository.activeTiersCount()
        val attempts = AiAdminRepository.recentAttempts()
        val successRate = AiAdminRepository.successRatePercent()
        val p50 = AiAdminRepository.medianLatencyMs()

        binding.tvStatActiveTiers.text = "$active / ${tiers.size}"
        binding.tvStatSuccessRate.text = "$successRate%"
        binding.tvStatP50.text = "${p50} ms"
        binding.tvStatCalls.text = attempts.size.toString()

        val (series, deltaLabel) = AiAdminRepository.latencySeries()
        binding.sparklineGateway.setData(
            points = series,
            xLabels = listOf("T-6", "T-5", "T-4", "T-3", "T-2", "T-1", "Now"),
            accentColorRes = DesignR.color.edusync_accent
        )
        binding.tvTelemetryDelta.text = deltaLabel
    }

    private fun renderBelowFoldTiers() {
        val below = _belowFoldBinding ?: return
        val ctx = requireContext()
        below.tiersContainer.removeAllViews()

        val tiers = AiAdminRepository.tiers()
        tiers.forEach { tier ->
            val card = AiAdminUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showTierActionsSheet(tier) }
            }
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(AiAdminUiHelpers.titleText(ctx, "#${tier.priority}  ${tier.name}", 15f))
            titleCol.addView(AiAdminUiHelpers.subtitleText(ctx, "${tier.providerLabel}  •  Model: ${tier.modelId}", 2))

            val statusLabel = if (tier.enabled) "ACTIVE" else "DISABLED"
            val statusColor = if (tier.enabled) DesignR.color.stage_1_color else DesignR.color.stage_4_color
            topRow.addView(titleCol)
            topRow.addView(AiAdminUiHelpers.statusChip(ctx, statusLabel, statusColor, endMarginDp = 0))
            card.addView(topRow)

            val maskedKey = AiAdminUiLogic.maskApiKey(tier.apiKey).ifEmpty { "Zero-Auth / Public" }
            card.addView(
                AiAdminUiHelpers.subtitleText(
                    ctx,
                    "Endpoint: ${tier.endpoint}\nTimeout: ${tier.timeoutMs} ms  •  Key: $maskedKey  •  Tap to manage",
                    6
                )
            )
            below.tiersContainer.addView(card)
        }
        AiAdminUiHelpers.applyLuxuryMaterial(below.tiersContainer)
    }

    private fun showTierActionsSheet(tier: AiTierConfig) {
        val ctx = requireContext()
        val toggleLabel = if (tier.enabled) "Disable Tier" else "Enable Tier"
        AiAdminUiHelpers.showChoiceSheet(
            context = ctx,
            title = tier.name,
            subtitle = "Priority #${tier.priority} · ${tier.modelId}",
            options = listOf(
                "Ping / Test Tier" to "Send a live health probe to verify connectivity & latency",
                "Edit Endpoint, Model & Key" to "Update HTTPS endpoint URL, model ID, API key, or timeout",
                toggleLabel to "Enable or bypass this provider during multi-tier failover",
                "Move Higher Priority" to "Promote tier earlier in fallback sequence",
                "Move Lower Priority" to "Demote tier later in fallback sequence"
            ),
            destructiveIndex = if (tier.enabled) 2 else -1
        ) { idx ->
            when (idx) {
                0 -> probeSingleTier(tier)
                1 -> showEditTierSheet(tier)
                2 -> {
                    AiAdminRepository.setTierEnabled(tier.id, !tier.enabled)
                    renderTopTelemetry()
                    renderBelowFoldTiers()
                    GlassToast.show(ctx, "${tier.name} ${if (!tier.enabled) "enabled" else "disabled"}")
                }
                3 -> {
                    AiAdminRepository.moveTierPriority(tier.id, -1)
                    renderBelowFoldTiers()
                }
                4 -> {
                    AiAdminRepository.moveTierPriority(tier.id, 1)
                    renderBelowFoldTiers()
                }
            }
        }
    }

    private fun probeSingleTier(tier: AiTierConfig) {
        val ctx = requireContext()
        GlassToast.show(ctx, "Probing ${tier.name}...")
        viewLifecycleOwner.lifecycleScope.launch {
            val result = AiAdminRepository.probeTier(tier.id)
            if (_binding == null || !isAdded) return@launch
            renderTopTelemetry()
            if (result == null) {
                GlassToast.show(requireContext(), "Tier not found")
            } else if (result.success) {
                GlassToast.show(requireContext(), "${tier.name}: OK (${result.latencyMs}ms)")
            } else {
                GlassToast.show(requireContext(), "${tier.name}: ${result.detail}")
            }
        }
    }

    private fun pingFirstActiveTier() {
        val active = AiAdminRepository.tiers().filter { it.enabled && !it.isImageTier }
        if (active.isEmpty()) {
            GlassToast.show(requireContext(), "No active text tiers enabled")
            return
        }
        GlassToast.show(requireContext(), "Probing ${active.size} active tier(s)...")
        viewLifecycleOwner.lifecycleScope.launch {
            var okCount = 0
            for (tier in active) {
                val res = AiAdminRepository.probeTier(tier.id)
                if (res?.success == true) okCount++
            }
            if (_binding == null || !isAdded) return@launch
            renderTopTelemetry()
            GlassToast.show(requireContext(), "Health Probe: $okCount/${active.size} active tiers responded OK")
        }
    }

    private fun showEditTierSheet(tier: AiTierConfig) {
        val ctx = requireContext()
        AiAdminUiHelpers.showFormSheet(
            context = ctx,
            title = "Edit ${tier.name}",
            subtitle = "Requires HTTPS endpoint URL. Existing API keys are masked in logs.",
            confirmLabel = "Save Config",
            fields = listOf(
                AiAdminUiHelpers.ModalField.Text("endpoint", "HTTPS Endpoint", "https://...", tier.endpoint, InputType.TYPE_TEXT_VARIATION_URI),
                AiAdminUiHelpers.ModalField.Text("model", "Model ID", "Model identifier", tier.modelId),
                AiAdminUiHelpers.ModalField.Text("apiKey", "API Key (optional)", "Leave blank for zero-auth", tier.apiKey),
                AiAdminUiHelpers.ModalField.Text("priority", "Priority (1–10)", "1..10", tier.priority.toString(), InputType.TYPE_CLASS_NUMBER),
                AiAdminUiHelpers.ModalField.Text("timeout", "Timeout (ms, 5000–60000)", "20000", tier.timeoutMs.toString(), InputType.TYPE_CLASS_NUMBER)
            )
        ) { values ->
            val endpoint = values["endpoint"].orEmpty()
            if (!AiAdminUiLogic.validateHttpsEndpoint(endpoint)) {
                GlassToast.show(ctx, "Endpoint must be a valid https:// URL")
                return@showFormSheet false
            }
            val model = values["model"].orEmpty()
            if (model.isEmpty()) {
                GlassToast.show(ctx, "Enter a model ID")
                return@showFormSheet false
            }
            val prio = AiAdminUiLogic.parseIntInRange(values["priority"].orEmpty(), 1, 10)
            if (prio == null) {
                GlassToast.show(ctx, "Priority must be 1–10")
                return@showFormSheet false
            }
            val timeout = AiAdminUiLogic.parseIntInRange(values["timeout"].orEmpty(), 5000, 60000)
            if (timeout == null) {
                GlassToast.show(ctx, "Timeout must be 5000–60000 ms")
                return@showFormSheet false
            }
            val ok = AiAdminRepository.updateTierConfig(
                tierId = tier.id,
                endpoint = endpoint,
                modelId = model,
                apiKey = values["apiKey"].orEmpty(),
                priority = prio,
                timeoutMs = timeout
            )
            if (!ok) {
                GlassToast.show(ctx, "Failed to update tier config")
                return@showFormSheet false
            }
            renderTopTelemetry()
            renderBelowFoldTiers()
            GlassToast.show(ctx, "Saved ${tier.name}")
            true
        }
    }

    private fun showGuardrailsSheet() {
        val ctx = requireContext()
        val cur = AiAdminRepository.guardrails()
        AiAdminUiHelpers.showFormSheet(
            context = ctx,
            title = "Gateway Guardrails & Failover",
            subtitle = "Applies immediately across MultiTierAiGateway & Telemetry logs.",
            confirmLabel = "Apply Policy",
            fields = listOf(
                AiAdminUiHelpers.ModalField.Options("privacy", "Strict Student Privacy Filter", listOf("ON", "OFF"), if (cur.strictPrivacyFilter) 0 else 1),
                AiAdminUiHelpers.ModalField.Options("maskKeys", "Mask API Keys in Logs", listOf("ON", "OFF"), if (cur.maskKeysInLogs) 0 else 1),
                AiAdminUiHelpers.ModalField.Options("blockUnsafe", "Block Blank / Unsafe Prompts", listOf("ON", "OFF"), if (cur.blockUnsafePrompts) 0 else 1),
                AiAdminUiHelpers.ModalField.Options("failover", "Auto Failover on Timeout", listOf("ON", "OFF"), if (cur.autoFailoverOnTimeout) 0 else 1)
            )
        ) { values ->
            AiAdminRepository.updateGuardrails(
                AiGuardrailPolicy(
                    strictPrivacyFilter = values["privacy"] == "ON",
                    maskKeysInLogs = values["maskKeys"] == "ON",
                    blockUnsafePrompts = values["blockUnsafe"] == "ON",
                    autoFailoverOnTimeout = values["failover"] == "ON"
                )
            )
            GlassToast.show(ctx, "Guardrail policy updated")
            true
        }
    }

    private fun showResetConfirmationSheet() {
        val ctx = requireContext()
        AiAdminUiHelpers.showChoiceSheet(
            context = ctx,
            title = "Reset Gateway Defaults?",
            subtitle = "Restores default 4-tier cloud routing, image tier, rules, and guardrails.",
            options = listOf(
                "Restore Default Config" to "Overwrites custom tier endpoints and routing edits"
            ),
            destructiveIndex = 0
        ) {
            AiAdminRepository.resetDefaults()
            renderTopTelemetry()
            renderBelowFoldTiers()
            GlassToast.show(ctx, "Restored default AI Admin configuration")
        }
    }

    private fun shareTelemetryReport() {
        val ctx = requireContext()
        val report = AiAdminRepository.exportSanitizedTelemetryReport()
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "INIXA AI Gateway Telemetry Report")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(intent, "Share Sanitized Telemetry"))
        }.onFailure {
            GlassToast.show(ctx, "No share handler available")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _belowFoldBinding = null
        _binding = null
    }
}
