package com.edusync.feature.stage4.alumni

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

class AlumniNetworkFragment : Fragment() {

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

        binding.tvStage4ListTitle.text = "Alumni Network"
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackStage4List)
        binding.emptyStage4State.configure(
            badge = "Stage 4 • Alumni",
            title = "No alumni profiles yet",
            subtitle = "Verified mentors and graduates will appear here once added to your campus network."
        )
        binding.ptrStage4List.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val showSkeleton = Stage4Repository.alumni.value.isEmpty()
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
                Stage4Repository.alumni.collect { list ->
                val ctx = requireContext()
                val density = resources.displayMetrics.density
                val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
                val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
                val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

                binding.stage4ListContainer.removeAllViews()
                binding.emptyStage4State.setEmptyVisible(list.isEmpty())
                binding.stage4ListContainer.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
                list.forEach { al ->
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                        setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = (8 * density).toInt()
                        }
                    }
                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(TextView(ctx).apply {
                        text = al.name
                        textSize = 15f
                        setTextColor(onSurface)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    col.addView(TextView(ctx).apply {
                        text = "${al.role} at ${al.company} • Batch ${al.batch}"
                        textSize = 12.5f
                        setTextColor(secondary)
                    })
                    val btnConnect = TextView(ctx).apply {
                        text = if (al.connected) "Connected" else "Connect"
                        textSize = 12f
                        setTextColor(if (al.connected) onSurface else onInverse)
                        setBackgroundResource(
                            if (al.connected) com.edusync.core.designsystem.R.drawable.bg_glass_pill
                            else com.edusync.core.designsystem.R.drawable.bg_primary_pill
                        )
                        setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                        setOnClickListener {
                            Stage4Repository.toggleAlumniConnect(al.id)
                            GlassToast.show(ctx, if (!al.connected) "Connected with ${al.name}" else "Disconnected")
                        }
                    }
                    card.addView(col)
                    card.addView(btnConnect)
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
