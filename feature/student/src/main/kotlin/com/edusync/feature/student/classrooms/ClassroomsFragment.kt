package com.edusync.feature.student.classrooms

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
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.PendingClassroomInvite
import com.edusync.feature.student.databinding.FragmentClassroomsBinding
import kotlinx.coroutines.launch

class ClassroomsFragment : Fragment() {

    private var _binding: FragmentClassroomsBinding? = null
    private val binding get() = _binding!!

    private val adapter = ClassroomAdapter { classroom ->
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, ClassroomDetailFragment.newInstance(classroom.id, classroom.name))
            .addToBackStack("classroom_detail")
            .commit()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentClassroomsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        binding.rvClassrooms.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@ClassroomsFragment.adapter
        }

        binding.emptyClassroomsState.configure(
            badge = "CLASSROOMS",
            title = "No items in this view",
            subtitle = "Join a classroom with your faculty invite code or switch filter tabs.",
            actionLabel = "+ Join Code"
        ) {
            JoinClassroomBottomSheet().show(parentFragmentManager, "join_classroom")
        }

        var filterIndex = 0
        val syncEmptyState: () -> Unit = {
            val enrolledCount = ClassroomRepository.classrooms.value.size
            val inviteCount = ClassroomRepository.pendingInvites.value.size
            val isEmpty = when (filterIndex) {
                1 -> enrolledCount == 0
                2 -> inviteCount == 0
                else -> enrolledCount == 0 && inviteCount == 0
            }
            binding.emptyClassroomsState.setEmptyVisible(isEmpty)
        }

        binding.ptrClassrooms.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { ClassroomRepository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    syncEmptyState()
                    binding.ptrClassrooms.finishRefreshing()
                    GlassToast.show(requireContext(), "Classrooms refreshed")
                }
            }
        }

        binding.btnJoinClass.setOnClickListener {
            Haptics.nav(it, dragging = false)
            JoinClassroomBottomSheet().show(parentFragmentManager, "join_classroom")
        }

        binding.chipTrackClassrooms.setChips(listOf("All", "Enrolled", "Invitations"), 0) { idx ->
            filterIndex = idx
            binding.invitesSection.visibility = if (idx == 0 || idx == 2) View.VISIBLE else View.GONE
            val showEnrolled = idx == 0 || idx == 1
            binding.tvEnrolledHeader.visibility = if (showEnrolled) View.VISIBLE else View.GONE
            binding.rvClassrooms.visibility = if (showEnrolled) View.VISIBLE else View.GONE
            if (idx == 2) {
                viewLifecycleOwner.lifecycleScope.launch {
                    runCatching { ClassroomRepository.syncFromBackend() }
                }
            }
            syncEmptyState()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ClassroomRepository.classrooms.collect { list ->
                        adapter.submitList(list)
                        val inv = ClassroomRepository.pendingInvites.value.size
                        binding.tvClassroomsSummary.text = "${list.size} Enrolled  •  $inv Pending Invite"
                        syncEmptyState()
                    }
                }
                launch {
                    ClassroomRepository.pendingInvites.collect { invites ->
                        renderPendingInvites(invites)
                        val cls = ClassroomRepository.classrooms.value.size
                        binding.tvClassroomsSummary.text = "$cls Enrolled  •  ${invites.size} Pending Invite"
                        if (filterIndex == 2) binding.invitesSection.visibility = View.VISIBLE
                        syncEmptyState()
                    }
                }
            }
        }
    }

    private fun renderPendingInvites(invites: List<PendingClassroomInvite>) {
        binding.invitesSection.removeAllViews()
        if (invites.isEmpty()) return

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val header = TextView(ctx).apply {
            text = "PENDING INVITATIONS (${invites.size})"
            textSize = 10.5f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(secondary)
            setPadding((4 * density).toInt(), 0, 0, (10 * density).toInt())
        }
        binding.invitesSection.addView(header)

        invites.forEach { invite ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((18 * density).toInt(), (16 * density).toInt(), (18 * density).toInt(), (16 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * density).toInt() }
            }

            val title = TextView(ctx).apply {
                text = "${invite.classroomName} (${invite.classroomCode})"
                textSize = 15.5f
                letterSpacing = -0.015f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val sub = TextView(ctx).apply {
                text = "Invited by ${invite.facultyName}  •  ${invite.createdAt}"
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, (12 * density).toInt())
            }

            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val btnAccept = TextView(ctx).apply {
                text = "Accept"
                textSize = 12.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    ClassroomRepository.respondInvite(invite.requestId, true)
                    GlassToast.show(ctx, "Joined ${invite.classroomName}")
                }
            }
            val btnReject = TextView(ctx).apply {
                text = "Decline"
                textSize = 12.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(onSurface)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (10 * density).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    ClassroomRepository.respondInvite(invite.requestId, false)
                    GlassToast.show(ctx, "Invitation declined")
                }
            }
            actions.addView(btnAccept)
            actions.addView(btnReject)

            card.addView(title)
            card.addView(sub)
            card.addView(actions)
            binding.invitesSection.addView(card)
        }

        binding.invitesSection.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.invitesSection)
                GlassRimHelper.applyToTree(binding.invitesSection)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { ClassroomRepository.syncFromBackend() }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
