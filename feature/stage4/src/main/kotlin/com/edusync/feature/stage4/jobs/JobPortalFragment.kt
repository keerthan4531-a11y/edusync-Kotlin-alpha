package com.edusync.feature.stage4.jobs

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.feature.stage4.common.Stage4MotionHelper
import com.edusync.feature.stage4.databinding.FragmentStage4ListBinding
import kotlinx.coroutines.launch

class JobPortalFragment : Fragment() {

    private var _binding: FragmentStage4ListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage4ListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvStage4ListTitle.text = "Job Portal"
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackStage4List)
        binding.emptyStage4State.configure(
            badge = "Stage 4 • Jobs",
            title = "No open roles right now",
            subtitle = "New placement drives & internships will show up here as soon as they're published."
        )
        binding.ptrStage4List.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val showSkeleton = Stage4Repository.jobs.value.isEmpty()
                if (showSkeleton) {
                    Stage4MotionHelper.setSkeletonLoading(
                        binding.stage4SkeletonOverlay.root,
                        loading = true,
                        contentView = binding.stage4ListContainer
                    )
                }
                runCatching { Stage4Repository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    Stage4MotionHelper.setSkeletonLoading(
                        binding.stage4SkeletonOverlay.root,
                        loading = false,
                        contentView = binding.stage4ListContainer
                    )
                    binding.ptrStage4List.finishRefreshing()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage4Repository.jobs.collect { jobs ->
                val ctx = requireContext()
                val density = resources.displayMetrics.density
                val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
                val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
                val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

                binding.stage4ListContainer.removeAllViews()
                binding.emptyStage4State.setEmptyVisible(jobs.isEmpty())
                binding.stage4ListContainer.visibility = if (jobs.isEmpty()) View.GONE else View.VISIBLE
                jobs.forEach { job ->
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                        setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = (10 * density).toInt()
                        }
                    }
                    card.addView(TextView(ctx).apply {
                        text = "${job.role} • ${job.company}"
                        textSize = 15.5f
                        setTextColor(onSurface)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    card.addView(TextView(ctx).apply {
                        text = "${job.location} • ${job.packageLpa} • Skills: ${job.skillsRequired.joinToString(", ")}"
                        textSize = 13f
                        setTextColor(secondary)
                        setPadding(0, (4 * density).toInt(), 0, (10 * density).toInt())
                    })
                    card.addView(TextView(ctx).apply {
                        text = if (job.applied) "Applied" else "Apply Now (+40 XP)"
                        textSize = 12.5f
                        setTextColor(if (job.applied) onSurface else onInverse)
                        setBackgroundResource(
                            if (job.applied) com.edusync.core.designsystem.R.drawable.bg_glass_pill
                            else com.edusync.core.designsystem.R.drawable.bg_primary_pill
                        )
                        setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        setOnClickListener {
                            if (!job.applied) {
                                Stage4Repository.applyJob(job.id)
                                GlassToast.show(ctx, "Applied to ${job.company}! +40 XP")
                            }
                        }
                    })
                    binding.stage4ListContainer.addView(card)
                }
                Stage4MotionHelper.animateCardsStaggered(binding.stage4ListContainer)
            }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
