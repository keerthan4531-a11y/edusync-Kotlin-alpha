package com.edusync.feature.student.profile

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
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
import com.edusync.core.model.StudentProjectItem
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.FragmentPortfolioListBinding
import kotlinx.coroutines.launch

class StudentProjectsFragment : Fragment() {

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
        binding.btnAddPortfolioItem.text = "+ Add Project"
        binding.btnAddPortfolioItem.setOnClickListener { openAddDialog() }

        binding.emptyPortfolioState.configure(
            badge = "",
            title = "No projects added yet",
            subtitle = "Add personal, academic, or hackathon builds with links and tech stack.",
            actionLabel = "+ Add Project",
            onAction = { openAddDialog() }
        )
        binding.ptrPortfolio.setOnRefreshListener { loadItems(finishPtr = true) }
        loadItems()
    }

    private fun openAddDialog() {
        val ctx = context ?: return
        GlassFormBottomSheet.newInstance(
            title = "Add Project",
            fields = listOf(
                GlassFormBottomSheet.FieldSpec("title", "Project title"),
                GlassFormBottomSheet.FieldSpec("tech", "Tech stack (e.g. Kotlin, Rust, MongoDB)"),
                GlassFormBottomSheet.FieldSpec("summary", "Short summary (optional)"),
                GlassFormBottomSheet.FieldSpec("url", "Repo / demo URL (optional, https://...)")
            ),
            primaryLabel = "Save"
        ).apply {
            onSubmit = { values ->
                val title = values["title"].orEmpty().trim()
                val tech = values["tech"].orEmpty().trim()
                val summary = values["summary"].orEmpty().trim()
                val url = values["url"].orEmpty().trim()
                when {
                    title.isEmpty() -> {
                        GlassToast.show(ctx, "Project title is required")
                        false
                    }
                    !StudentUiLogic.isValidOptionalHttpsUrl(url) -> {
                        GlassToast.show(ctx, "URL must start with https://")
                        false
                    }
                    else -> {
                        viewLifecycleOwner.lifecycleScope.launch {
                            ProfilePortfolioRemoteApi.createProject(title, tech, summary, url)
                                .onSuccess {
                                    GlassToast.show(ctx, "Project added")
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
            }
        }.show(parentFragmentManager, "add_student_project")
    }

    private fun loadItems(finishPtr: Boolean = false) {
        binding.pbPortfolioLoading.visibility = View.VISIBLE
        binding.emptyPortfolioState.setEmptyVisible(false)
        binding.portfolioItemsContainer.removeAllViews()

        viewLifecycleOwner.lifecycleScope.launch {
            val res = ProfilePortfolioRemoteApi.fetchProjects()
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

    private fun renderItems(items: List<StudentProjectItem>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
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
                if (item.projectUrl.isNotBlank() && StudentUiLogic.isValidOptionalHttpsUrl(item.projectUrl)) {
                    setOnClickListener {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.projectUrl))) }
                    }
                }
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
                text = item.title
                textSize = 14.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
            })
            if (item.techStack.isNotBlank()) {
                info.addView(TextView(ctx).apply {
                    text = item.techStack
                    textSize = 12f
                    setTextColor(accent)
                    setPadding(0, (2 * density).toInt(), 0, 0)
                })
            }
            val delBtn = TextView(ctx).apply {
                text = "Remove"
                textSize = 11.5f
                setTextColor(danger)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (2 * density).toInt(), (4 * density).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    viewLifecycleOwner.lifecycleScope.launch {
                        ProfilePortfolioRemoteApi.deleteProject(item.id)
                            .onSuccess { loadItems() }
                            .onFailure { err -> GlassToast.show(ctx, err.message ?: "Delete failed") }
                    }
                }
            }
            top.addView(info)
            top.addView(delBtn)
            card.addView(top)
            if (item.summary.isNotBlank()) {
                card.addView(TextView(ctx).apply {
                    text = item.summary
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
