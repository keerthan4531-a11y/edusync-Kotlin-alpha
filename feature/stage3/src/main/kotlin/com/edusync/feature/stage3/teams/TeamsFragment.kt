package com.edusync.feature.stage3.teams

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
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentTeamsBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TeamsFragment : Fragment() {

    private var _binding: FragmentTeamsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTeamsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackTeams)
        binding.emptyTeamsState.configure(
            badge = "Stage 3 • Teams",
            title = "No active squads",
            subtitle = "Create a project or join an open team to collaborate in real-time chat."
        )
        binding.ptrTeams.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val showSkeleton = Stage3Repository.projects.value.isEmpty() && Stage3Repository.discoverTeams.value.isEmpty()
                if (showSkeleton) {
                    Stage3MotionHelper.setSkeletonLoading(
                        binding.teamsSkeletonOverlay.root,
                        loading = true,
                        contentView = binding.teamsContainer
                    )
                }
                runCatching { Stage3Repository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    Stage3MotionHelper.setSkeletonLoading(
                        binding.teamsSkeletonOverlay.root,
                        loading = false,
                        contentView = binding.teamsContainer
                    )
                    binding.ptrTeams.finishRefreshing()
                }
            }
        }
        binding.btnInviteMember.setOnClickListener {
            val name = binding.etInviteMember.text?.toString()?.trim().orEmpty()
            val firstProj = Stage3Repository.projects.value.firstOrNull() ?: return@setOnClickListener
            if (name.isNotEmpty()) {
                Stage3Repository.addTeamMember(firstProj.id, name)
                binding.etInviteMember.text?.clear()
                GlassToast.show(requireContext(), "Added $name to ${firstProj.teamName}")
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(Stage3Repository.projects, Stage3Repository.discoverTeams) { projs, discover ->
                    projs to discover
                }.collect { (projs, discover) ->
                val ctx = requireContext()
                val density = resources.displayMetrics.density
                val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
                val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
                val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

                binding.teamsContainer.removeAllViews()
                val isEmpty = projs.isEmpty() && discover.isEmpty()
                binding.emptyTeamsState.setEmptyVisible(isEmpty)
                binding.teamsContainer.visibility = if (isEmpty) View.GONE else View.VISIBLE
                projs.firstOrNull()?.let { proj ->
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                        setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = (12 * density).toInt()
                        }
                    }
                    card.addView(TextView(ctx).apply {
                        text = "My Team: ${proj.teamName}"
                        textSize = 16f
                        setTextColor(onSurface)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    card.addView(TextView(ctx).apply {
                        text = proj.members.joinToString("\n") { "• ${it.name} (${it.roleInTeam})" }
                        textSize = 13f
                        setTextColor(secondary)
                        setPadding(0, (6 * density).toInt(), 0, 0)
                    })
                    binding.teamsContainer.addView(card)
                }

                discover.forEach { team ->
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
                        text = team.name
                        textSize = 15f
                        setTextColor(onSurface)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    col.addView(TextView(ctx).apply {
                        text = "${team.projectTitle} • ${team.memberCount} members"
                        textSize = 12.5f
                        setTextColor(secondary)
                    })
                    val btnJoin = TextView(ctx).apply {
                        text = if (team.joined) "Joined" else "Join"
                        textSize = 12.5f
                        setTextColor(if (team.joined) onSurface else onInverse)
                        setBackgroundResource(
                            if (team.joined) com.edusync.core.designsystem.R.drawable.bg_glass_pill
                            else com.edusync.core.designsystem.R.drawable.bg_primary_pill
                        )
                        setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                        setOnClickListener {
                            if (!team.joined) {
                                Stage3Repository.joinDiscoverTeam(team.id)
                                GlassToast.show(ctx, "Joined ${team.name}")
                            }
                        }
                    }
                    card.addView(col)
                    card.addView(btnJoin)
                    binding.teamsContainer.addView(card)
                }
                Stage3MotionHelper.animateCardsStaggered(binding.teamsContainer)
            }
            }
        }
    }

    override fun onDestroyView() {
        Stage3MotionHelper.cancelContainerAnimations(_binding?.teamsContainer)
        super.onDestroyView()
        _binding = null
    }
}
