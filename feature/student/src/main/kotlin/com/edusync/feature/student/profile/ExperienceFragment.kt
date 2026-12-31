package com.edusync.feature.student.profile

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.remote.ProfilePortfolioRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassFormBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ExperienceItem
import com.edusync.feature.student.databinding.FragmentPortfolioListBinding
import kotlinx.coroutines.launch

class ExperienceFragment : Fragment() {

    private var _binding: FragmentPortfolioListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPortfolioListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.scrollPortfolio)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollPortfolio,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )
        binding.btnAddPortfolioItem.visibility = View.VISIBLE
        binding.btnAddPortfolioItem.text = "+ Add Experience"
        binding.btnAddPortfolioItem.setOnClickListener { openAddDialog() }

        binding.emptyPortfolioState.configure(
            badge = "",
            title = "No experience added yet",
            subtitle = "Record internships, part-time roles, or club leadership positions.",
            actionLabel = "+ Add Experience",
            onAction = { openAddDialog() }
        )
        binding.ptrPortfolio.setOnRefreshListener { loadItems(finishPtr = true) }
        loadItems()
    }

    private fun openAddDialog() {
        val ctx = context ?: return
        GlassFormBottomSheet.newInstance(
            title = "Add Experience",
            fields = listOf(
                GlassFormBottomSheet.FieldSpec("role", "Role title (e.g. Android Intern)"),
                GlassFormBottomSheet.FieldSpec("org", "Organization / Company"),
                GlassFormBottomSheet.FieldSpec("duration", "Duration (e.g. May 2026 - Jul 2026)"),
                GlassFormBottomSheet.FieldSpec("desc", "Highlights (optional)")
            ),
            primaryLabel = "Save"
        ).apply {
            onSubmit = { values ->
                val role = values["role"].orEmpty().trim()
                val org = values["org"].orEmpty().trim()
                val duration = values["duration"].orEmpty().trim()
                val desc = values["desc"].orEmpty().trim()
                if (role.isEmpty() || org.isEmpty()) {
                    GlassToast.show(ctx, "Role and organization are required")
                    false
                } else {
                    viewLifecycleOwner.lifecycleScope.launch {
                        ProfilePortfolioRemoteApi.createExperience(role, org, duration, desc)
                            .onSuccess {
                                GlassToast.show(ctx, "Experience added")
                                binding.ptrPortfolio.setOnRefreshListener { loadItems(finishPtr = true) }
        loadItems()
                            }
                            .onFailure { err ->
                                GlassToast.show(ctx, err.message ?: "Unable to save")
                            }
                    }
                    true
                }
            }
        }.show(parentFragmentManager, "add_experience")
    }

    private fun loadItems(finishPtr: Boolean = false) {
        binding.pbPortfolioLoading.visibility = View.VISIBLE
        binding.emptyPortfolioState.setEmptyVisible(false)
        binding.portfolioItemsContainer.removeAllViews()

        viewLifecycleOwner.lifecycleScope.launch {
            val res = ProfilePortfolioRemoteApi.fetchExperiences()
            if (_binding == null) return@launch
            if (finishPtr) binding.ptrPortfolio.finishRefreshing()
            binding.pbPortfolioLoading.visibility = View.GONE
            val items = res.getOrDefault(emptyList())
            if (items.isEmpty()) {
                binding.portfolioStateContainer.visibility = View.VISIBLE
                binding.emptyPortfolioState.setEmptyVisible(true)
            } else {
                binding.portfolioStateContainer.visibility = View.GONE
                renderItems(items)
            }
        }
    }

    private fun renderItems(items: List<ExperienceItem>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val danger = ContextCompat.getColor(ctx, DesignR.color.color_danger_action)

        binding.portfolioItemsContainer.removeAllViews()
        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(ctx).apply {
                text = item.roleTitle
                textSize = 14.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
            })
            val meta = listOf(item.organization, item.duration).filter { it.isNotBlank() }.joinToString(" • ")
            info.addView(TextView(ctx).apply {
                text = meta
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, (2 * density).toInt(), 0, 0)
            })
            val delBtn = TextView(ctx).apply {
                text = "Remove"
                textSize = 11.5f
                setTextColor(danger)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (2 * density).toInt(), (4 * density).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    viewLifecycleOwner.lifecycleScope.launch {
                        ProfilePortfolioRemoteApi.deleteExperience(item.id)
                            .onSuccess { loadItems() }
                            .onFailure { err -> GlassToast.show(ctx, err.message ?: "Delete failed") }
                    }
                }
            }
            top.addView(info)
            top.addView(delBtn)
            card.addView(top)
            if (item.description.isNotBlank()) {
                card.addView(TextView(ctx).apply {
                    text = item.description
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (8 * density).toInt(), 0, 0)
                })
            }
            binding.portfolioItemsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
