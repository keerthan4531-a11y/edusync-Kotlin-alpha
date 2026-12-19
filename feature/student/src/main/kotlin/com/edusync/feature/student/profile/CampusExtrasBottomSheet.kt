package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.remote.CampusExtrasRemoteApi
import com.edusync.core.data.remote.RemoteCampusEvent
import com.edusync.core.data.remote.RemotePollItem
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.BottomSheetCampusExtrasBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class CampusExtrasBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetCampusExtrasBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetCampusExtrasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        refreshData()
    }

    private fun refreshData() {
        viewLifecycleOwner.lifecycleScope.launch {
            val eventsRes = CampusExtrasRemoteApi.fetchEvents()
            val pollsRes = CampusExtrasRemoteApi.fetchPolls()
            if (_binding == null) return@launch

            renderEvents(eventsRes.getOrDefault(emptyList()))
            renderPolls(pollsRes.getOrDefault(emptyList()))
        }
    }

    private fun renderEvents(items: List<RemoteCampusEvent>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.eventsContainer.removeAllViews()
        if (items.isEmpty()) {
            binding.eventsContainer.addView(TextView(ctx).apply {
                text = "No upcoming campus events yet."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        items.forEach { ev ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = "${ev.title}  (${ev.kind})"
                textSize = 14.5f
                setTextColor(onSurface)
            })
            card.addView(TextView(ctx).apply {
                text = "${ev.location} • ${ev.startsAt.take(10)} • ${ev.registeredCount} registered"
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, (6 * density).toInt())
            })
            val btn = TextView(ctx).apply {
                text = "Register (+${ev.rewardXp} XP)"
                textSize = 12f
                setTextColor(onInverse)
                setBackgroundResource(DesignR.drawable.bg_primary_pill)
                setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener {
                    Haptics.confirm(it)
                    viewLifecycleOwner.lifecycleScope.launch {
                        CampusExtrasRemoteApi.registerEvent(ev.id)
                            .onSuccess {
                                GlassToast.show(ctx, "Registered for ${ev.title}!")
                                refreshData()
                            }
                            .onFailure { err ->
                                GlassToast.show(ctx, err.message ?: "Registration failed")
                            }
                    }
                }
            }
            card.addView(btn)
            binding.eventsContainer.addView(card)
        }
    }

    private fun renderPolls(polls: List<RemotePollItem>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        binding.pollsContainer.removeAllViews()
        if (polls.isEmpty()) {
            binding.pollsContainer.addView(TextView(ctx).apply {
                text = "No active polls right now."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        polls.forEach { poll ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = poll.question
                textSize = 14f
                setTextColor(onSurface)
                setPadding(0, 0, 0, (6 * density).toInt())
            })
            poll.options.forEachIndexed { idx, opt ->
                val votes = poll.counts.getOrElse(idx) { 0L }
                val optBtn = TextView(ctx).apply {
                    text = "$opt  •  $votes votes"
                    textSize = 12.5f
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (6 * density).toInt() }
                    setOnClickListener {
                        Haptics.confirm(it)
                        viewLifecycleOwner.lifecycleScope.launch {
                            CampusExtrasRemoteApi.votePoll(poll.id, idx)
                                .onSuccess {
                                    GlassToast.show(ctx, "Vote recorded!")
                                    refreshData()
                                }
                                .onFailure { err ->
                                    GlassToast.show(ctx, err.message ?: "Vote failed")
                                }
                        }
                    }
                }
                card.addView(optBtn)
            }
            binding.pollsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
