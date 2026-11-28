package com.edusync.feature.hod.resources

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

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
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search equipment or serial number..."
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Asset"
        binding.btnAction.setOnClickListener { showAddResourceDialog() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderResources()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderTabs()
        renderResources()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Available", "In Use", "Maintenance").forEach { tab ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, tab, selected = tab == selectedTab) {
                    selectedTab = tab
                    renderTabs()
                    renderResources()
                }
            )
        }
    }

    private fun renderResources() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val list = HodRepository.resources().filter { res ->
            val matchTab = selectedTab == "All" || res.status.equals(selectedTab, ignoreCase = true)
            val matchSearch = searchQuery.isEmpty() ||
                res.name.contains(searchQuery, ignoreCase = true) ||
                res.serial.contains(searchQuery, ignoreCase = true)
            matchTab && matchSearch
        }

        list.forEach { res ->
            val card = HodUiHelpers.createGlassCard(ctx)
            card.addView(HodUiHelpers.titleText(ctx, "${res.name} (${res.serial})", 15f))
            card.addView(HodUiHelpers.subtitleText(ctx, "${res.model}  •  ${res.category}  •  ${res.location}", 2))
            card.addView(HodUiHelpers.subtitleText(ctx, "Status: ${res.status}  •  Last Maintenance: ${res.lastMaintenance}", 6))
            binding.listContainer.addView(card)
        }
    }

    private fun showAddResourceDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(ctx).apply { hint = "Asset Name (e.g., HP Z4 Workstation)" }
        val etModel = EditText(ctx).apply { hint = "Specs / Model" }
        val etSerial = EditText(ctx).apply { hint = "Serial Number (e.g., HPZ4-009)" }
        val etLocation = EditText(ctx).apply { hint = "Location (e.g., AI Lab)" }
        layout.addView(etName)
        layout.addView(etModel)
        layout.addView(etSerial)
        layout.addView(etLocation)

        AlertDialog.Builder(ctx)
            .setTitle("Add New Resource")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val name = etName.text.toString().trim()
                val model = etModel.text.toString().trim().ifEmpty { "Standard" }
                val serial = etSerial.text.toString().trim().ifEmpty { "SN-${System.currentTimeMillis() % 1000}" }
                val loc = etLocation.text.toString().trim().ifEmpty { "Lab 101" }
                if (name.isNotEmpty()) {
                    HodRepository.addResource(name, model, serial, "Lab Equipment", loc)
                    renderResources()
                    GlassToast.show(ctx, "Added $name")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
