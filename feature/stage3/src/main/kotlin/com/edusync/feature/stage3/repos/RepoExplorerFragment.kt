package com.edusync.feature.stage3.repos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.stage3.databinding.FragmentRepoExplorerBinding
import kotlinx.coroutines.launch

class RepoExplorerFragment : Fragment() {

    private var _binding: FragmentRepoExplorerBinding? = null
    private val binding get() = _binding!!

    private var selectedProjectId: String? = null
    private var selectedFileId: String? = null
    private var showHistory = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRepoExplorerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackRepos)
        selectedProjectId = Stage3Repository.projects.value.firstOrNull()?.id
        selectedFileId = Stage3Repository.files.value.firstOrNull { it.projectId == selectedProjectId }?.id
        renderRepo()
    }

    private fun renderRepo() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.reposContainer.removeAllViews()

        // Project Selector Pills
        val projScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        val projRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        Stage3Repository.projects.value.forEach { proj ->
            val selected = proj.id == selectedProjectId
            projRow.addView(TextView(ctx).apply {
                text = proj.name
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (8 * density).toInt()
                }
                setOnClickListener {
                    selectedProjectId = proj.id
                    selectedFileId = Stage3Repository.files.value.firstOrNull { it.projectId == proj.id }?.id
                    renderRepo()
                }
            })
        }
        projScroll.addView(projRow)
        binding.reposContainer.addView(projScroll)

        val projFiles = Stage3Repository.files.value.filter { it.projectId == selectedProjectId }
        val fileScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
        }
        val fileRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        projFiles.forEach { file ->
            val selected = file.id == selectedFileId
            fileRow.addView(TextView(ctx).apply {
                text = file.path
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
                setPadding((12 * density).toInt(), (7 * density).toInt(), (12 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    selectedFileId = file.id
                    renderRepo()
                }
            })
        }
        fileScroll.addView(fileRow)
        binding.reposContainer.addView(fileScroll)

        val activeFile = projFiles.find { it.id == selectedFileId }
        if (activeFile != null) {
            val etCode = EditText(ctx).apply {
                setText(activeFile.content)
                textSize = 12.5f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(onSurface)
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (14 * density).toInt(), (14 * density).toInt(), (14 * density).toInt())
                minHeight = (160 * density).toInt()
            }
            binding.reposContainer.addView(etCode)

            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
            }
            btnRow.addView(Button(ctx).apply {
                text = "Save"
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener {
                    Stage3Repository.saveFileContent(activeFile.id, etCode.text?.toString().orEmpty())
                    GlassToast.show(ctx, "Saved ${activeFile.path}")
                    renderRepo()
                }
            })
            btnRow.addView(Button(ctx).apply {
                text = "▶ Run"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = AiServiceLocator.gateway.executeCodeStub(activeFile.language, etCode.text?.toString().orEmpty())
                        GlassToast.show(ctx, res.statusText)
                    }
                }
            })
            btnRow.addView(Button(ctx).apply {
                text = if (showHistory) "Hide Log" else "History"
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f)
                setOnClickListener {
                    showHistory = !showHistory
                    renderRepo()
                }
            })
            binding.reposContainer.addView(btnRow)
        }

        if (showHistory) {
            Stage3Repository.versions.value.forEach { ver ->
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                    setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * density).toInt()
                    }
                }
                card.addView(TextView(ctx).apply {
                    text = "Commit: ${ver.filePath} • ${ver.updatedBy} (${ver.timestamp})"
                    textSize = 12.5f
                    setTextColor(secondary)
                })
                binding.reposContainer.addView(card)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
