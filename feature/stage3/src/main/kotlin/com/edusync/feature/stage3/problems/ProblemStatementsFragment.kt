package com.edusync.feature.stage3.problems

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentProblemStatementsBinding
import com.edusync.feature.stage3.projects.NewProjectBottomSheet

class ProblemStatementsFragment : Fragment() {

    private var _binding: FragmentProblemStatementsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProblemStatementsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackProblems)

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.problemsContainer.removeAllViews()
        val statements = Stage3Repository.problemStatements
        binding.emptyProblemsState.configure(
            badge = "Stage 3 • Briefs",
            title = "No problem statements",
            subtitle = "New industry & faculty-curated briefs will appear here once published."
        )
        binding.emptyProblemsState.setEmptyVisible(statements.isEmpty())
        binding.problemsContainer.visibility = if (statements.isEmpty()) View.GONE else View.VISIBLE
        statements.forEach { ps ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * density).toInt()
                }
            }
            card.addView(TextView(ctx).apply {
                text = ps.domain
                textSize = 11f
                setTextColor(accent)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(ctx).apply {
                text = ps.title
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            card.addView(TextView(ctx).apply {
                text = ps.description
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, (10 * density).toInt())
            })

            val btnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(Button(ctx).apply {
                text = "New Project"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                layoutParams = LinearLayout.LayoutParams(0, (38 * density).toInt(), 1f).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener {
                    NewProjectBottomSheet.newInstance(ps.id, ps.title).show(parentFragmentManager, "ps_project")
                }
            })
            btnRow.addView(Button(ctx).apply {
                text = "Link Existing"
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                layoutParams = LinearLayout.LayoutParams(0, (38 * density).toInt(), 1f)
                setOnClickListener {
                    val projects = Stage3Repository.projects.value
                    if (projects.isEmpty()) {
                        GlassToast.show(ctx, "Create a project first")
                        return@setOnClickListener
                    }
                    GlassOptionPickerBottomSheet.newInstance(
                        title = "Link to Project",
                        subtitle = ps.title,
                        options = projects.map { it.name }
                    ).apply {
                        onOptionSelected = { idx, _ ->
                            val target = projects.getOrNull(idx)
                            if (target != null) {
                                Stage3Repository.linkProblemToProject(target.id, ps.id)
                                GlassToast.show(ctx, "Linked to ${target.name}")
                            }
                        }
                    }.show(parentFragmentManager, "link_project_picker")
                }
            })
            card.addView(btnRow)
            binding.problemsContainer.addView(card)
        }
        Stage3MotionHelper.animateCardsStaggered(binding.problemsContainer)
    }

    override fun onDestroyView() {
        Stage3MotionHelper.cancelContainerAnimations(_binding?.problemsContainer)
        super.onDestroyView()
        _binding = null
    }
}
