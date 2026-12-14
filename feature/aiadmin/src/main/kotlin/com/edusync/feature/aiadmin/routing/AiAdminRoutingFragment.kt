package com.edusync.feature.aiadmin.routing

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.AiGuardrailPolicy
import com.edusync.core.model.AiRoutingRule
import com.edusync.core.model.RoutingStreamMode
import com.edusync.feature.aiadmin.common.AiAdminUiHelpers
import com.edusync.feature.aiadmin.common.AiAdminUiLogic
import com.edusync.feature.aiadmin.databinding.FragmentAiAdminListBinding

class AiAdminRoutingFragment : Fragment() {

    private var _binding: FragmentAiAdminListBinding? = null
    private val binding get() = _binding!!

    private var modeFilter: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiAdminListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.tvTitle.text = "Routing Matrix"
        binding.tvSubtitle.text = "Per-stage provider priority, failover & token limits"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Guardrails"
        binding.btnAction.setOnClickListener { showGuardrailsSheet() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = AiAdminUiHelpers.dp(ctx, 6),
            minBottomPad = AiAdminUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        AiAdminUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search stage, feature or tier..."
        ) { query ->
            searchQuery = query
            renderList()
        }
        AiAdminUiHelpers.bindPullToRefresh(binding.pullToRefresh) { renderList() }

        renderFilters()
        renderList()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderList()
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Stream", "Text", "Image").forEach { filter ->
            binding.filterContainer.addView(
                AiAdminUiHelpers.createPill(ctx, filter, selected = filter == modeFilter) {
                    modeFilter = filter
                    renderFilters()
                    renderList()
                }
            )
        }
    }

    private fun renderList() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val tiersById = AiAdminRepository.tiers().associateBy { it.id }
        val rules = AiAdminUiLogic.filterRoutingRules(
            rules = AiAdminRepository.routingRules(),
            modeFilter = modeFilter,
            query = searchQuery
        )

        AiAdminUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = rules.isEmpty(),
            badge = "ROUTING",
            title = "No Routing Rules Match",
            subtitle = "Try resetting mode filter or search text.",
            actionLabel = if (modeFilter != "All" || searchQuery.isNotEmpty()) "Show All" else null
        ) {
            modeFilter = "All"
            searchQuery = ""
            binding.etSearch.setText("")
            renderFilters()
            renderList()
        }

        rules.forEach { rule ->
            val card = AiAdminUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showEditRuleSheet(rule) }
            }
            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(AiAdminUiHelpers.titleText(ctx, rule.stageLabel, 15f))
            titleCol.addView(AiAdminUiHelpers.subtitleText(ctx, "Feature: ${rule.feature.label}", 2))

            val modeColor = when (rule.mode) {
                RoutingStreamMode.STREAM -> DesignR.color.edusync_accent
                RoutingStreamMode.TEXT -> DesignR.color.stage_1_color
                RoutingStreamMode.IMAGE -> DesignR.color.stage_3_color
            }
            topRow.addView(titleCol)
            topRow.addView(AiAdminUiHelpers.statusChip(ctx, rule.mode.name, modeColor, endMarginDp = 0))
            card.addView(topRow)

            val tierName = tiersById[rule.preferredTierId]?.name ?: rule.preferredTierId
            val failover = if (rule.fallbackEnabled) "Failover ON" else "Strict Single-Tier"
            val guard = if (rule.guardrailStrict) "Strict Guardrail" else "Standard"
            card.addView(
                AiAdminUiHelpers.subtitleText(
                    ctx,
                    "Primary: $tierName\n$failover  •  Max ${rule.maxTokens} tokens  •  $guard",
                    6
                )
            )
            binding.listContainer.addView(card)
        }
        AiAdminUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showEditRuleSheet(rule: AiRoutingRule) {
        val ctx = requireContext()
        val tiers = AiAdminRepository.tiers().filter { !it.isImageTier }
        val tierOptions = tiers.map { it.name }
        val currentTierIdx = tiers.indexOfFirst { it.id == rule.preferredTierId }.coerceAtLeast(0)
        val modes = RoutingStreamMode.entries.map { it.name }
        val modeIdx = RoutingStreamMode.entries.indexOf(rule.mode).coerceAtLeast(0)

        AiAdminUiHelpers.showFormSheet(
            context = ctx,
            title = rule.stageLabel,
            subtitle = "Feature: ${rule.feature.label}",
            confirmLabel = "Save Rule",
            fields = listOf(
                AiAdminUiHelpers.ModalField.Options("tier", "Preferred Primary Tier", tierOptions, currentTierIdx),
                AiAdminUiHelpers.ModalField.Options("mode", "Transport Mode", modes, modeIdx),
                AiAdminUiHelpers.ModalField.Options("failover", "Multi-Tier Fallback", listOf("ON", "OFF"), if (rule.fallbackEnabled) 0 else 1),
                AiAdminUiHelpers.ModalField.Options("guardrail", "Strict Guardrail", listOf("ON", "OFF"), if (rule.guardrailStrict) 0 else 1),
                AiAdminUiHelpers.ModalField.Text("tokens", "Max Tokens (128–8192)", "1024", rule.maxTokens.toString(), InputType.TYPE_CLASS_NUMBER)
            )
        ) { values ->
            val selectedTierName = values["tier"].orEmpty()
            val selectedTier = tiers.firstOrNull { it.name == selectedTierName } ?: tiers.firstOrNull()
            val tokens = AiAdminUiLogic.parseIntInRange(values["tokens"].orEmpty(), 128, 8192)
            if (tokens == null) {
                GlassToast.show(ctx, "Max tokens must be between 128 and 8192")
                return@showFormSheet false
            }
            val mode = RoutingStreamMode.entries.firstOrNull { it.name == values["mode"] } ?: rule.mode
            AiAdminRepository.updateRoutingRule(
                ruleId = rule.id,
                preferredTierId = selectedTier?.id ?: rule.preferredTierId,
                fallbackEnabled = values["failover"] == "ON",
                mode = mode,
                maxTokens = tokens,
                guardrailStrict = values["guardrail"] == "ON"
            )
            renderList()
            GlassToast.show(ctx, "Updated routing for ${rule.stageLabel}")
            true
        }
    }

    private fun showGuardrailsSheet() {
        val ctx = requireContext()
        val cur = AiAdminRepository.guardrails()
        AiAdminUiHelpers.showFormSheet(
            context = ctx,
            title = "Gateway Guardrails",
            subtitle = "Configure prompt safety, key masking & timeout failover.",
            confirmLabel = "Apply",
            fields = listOf(
                AiAdminUiHelpers.ModalField.Options("privacy", "Strict Privacy Filter", listOf("ON", "OFF"), if (cur.strictPrivacyFilter) 0 else 1),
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
            GlassToast.show(ctx, "Guardrails updated")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
