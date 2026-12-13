package com.edusync.feature.hod.resources

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.HodResourceItem
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodListBinding
import kotlinx.coroutines.launch

class HodResourcesFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: String = "All"
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Department Resources"
        binding.tvSubtitle.text = "Lab equipment, inventory & maintenance tracker"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Asset"
        binding.btnAction.setOnClickListener { showAddResourceDialog() }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search equipment or serial number..."
        ) { query ->
            searchQuery = query
            renderResources(HodRepository.resources())
        }

        binding.btnBack.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrList) {
            HodRepository.refreshFromSync()
        }

        renderTabs()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                HodRepository.resourcesState.collect { resources ->
                    renderResources(resources)
                }
            }
        }
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Available", "In Use", "Maintenance").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == selectedTab) {
                    selectedTab = tab
                    renderTabs()
                    renderResources(HodRepository.resources())
                }
            )
        }
    }

    private fun renderResources(allResources: List<HodResourceItem> = HodRepository.resources()) {
        if (_binding == null) return
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val list = HodUiLogic.filterResources(allResources, selectedTab, searchQuery)

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyListState,
            isEmpty = list.isEmpty(),
            badge = "LAB INVENTORY",
            title = "No Resources Found",
            subtitle = "No lab assets match \"$selectedTab\" or your search query.",
            actionLabel = if (selectedTab != "All" || searchQuery.isNotEmpty()) "Reset Filters" else "+ Add Asset"
        ) {
            if (selectedTab != "All" || searchQuery.isNotEmpty()) {
                selectedTab = "All"
                searchQuery = ""
                binding.etSearch.setText("")
                renderTabs()
                renderResources()
            } else {
                showAddResourceDialog()
            }
        }
        if (list.isEmpty()) return

        list.forEach { res ->
            val card = HodUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showUpdateResourceStatusDialog(res) }
            }
            card.addView(HodUiHelpers.titleText(ctx, "${res.name} (${res.serial})", 15f))
            card.addView(HodUiHelpers.subtitleText(ctx, "${res.model}  •  ${res.category}  •  ${res.location}", 2))
            card.addView(HodUiHelpers.subtitleText(ctx, "Status: ${res.status}  •  Last Maintenance: ${res.lastMaintenance}  •  Tap to update", 6))
            binding.listContainer.addView(card)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showUpdateResourceStatusDialog(res: com.edusync.core.model.HodResourceItem) {
        val ctx = requireContext()
        val options = listOf(
            "Available" to "Ready for faculty and lab allocation",
            "In Use" to "Currently assigned to ${res.location}",
            "Maintenance" to "Flag for repair and calibration"
        )
        HodUiHelpers.showChoiceSheet(
            context = ctx,
            title = res.name,
            subtitle = "Serial: ${res.serial} · Current: ${res.status}",
            options = options,
            selectedTitle = res.status
        ) { idx ->
            val chosen = options[idx].first
            val maintenance = if (chosen == "Maintenance" || chosen == "Available") "Today" else res.lastMaintenance
            HodRepository.updateResourceStatus(res.id, chosen, maintenance)
            GlassToast.show(ctx, "${res.name} marked $chosen")
        }
    }

    private fun showAddResourceDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Add New Resource",
            subtitle = "Register lab equipment or department inventory",
            confirmLabel = "Add Asset",
            fields = listOf(
                HodUiHelpers.ModalField.Text("name", "Asset Name", "e.g., HP Z4 Workstation"),
                HodUiHelpers.ModalField.Text("model", "Specs / Model", "e.g., Xeon W, 32GB RAM"),
                HodUiHelpers.ModalField.Text(
                    key = "serial",
                    label = "Serial Number (optional)",
                    hint = "Leave blank to auto-assign serial"
                ),
                HodUiHelpers.ModalField.Options(
                    key = "category",
                    label = "Category",
                    options = listOf("Lab Equipment", "Computers", "Networking", "Other")
                ),
                HodUiHelpers.ModalField.Text("location", "Location", "e.g., AI Lab", initialValue = "Lab 101")
            )
        ) { values ->
            val name = values["name"].orEmpty()
            if (name.isEmpty()) {
                GlassToast.show(ctx, "Enter an asset name")
                return@showFormSheet false
            }
            val model = values["model"].orEmpty().ifEmpty { "Standard" }
            val serial = values["serial"].orEmpty().ifEmpty { "SN-${System.currentTimeMillis() % 10000}" }
            val category = values["category"].orEmpty().ifEmpty { "Lab Equipment" }
            val loc = values["location"].orEmpty().ifEmpty { "Lab 101" }
            if (!HodRepository.addResource(name, model, serial, category, loc)) {
                GlassToast.show(ctx, "Serial number $serial is already registered")
                return@showFormSheet false
            }
            GlassToast.show(ctx, "Added $name")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
