package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.RemoteDeviceSession
import com.edusync.core.data.remote.SessionRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.BottomSheetActiveSessionsBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class ActiveSessionsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetActiveSessionsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetActiveSessionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnRevokeAllSessions.setOnClickListener {
            Haptics.confirm(it)
            viewLifecycleOwner.lifecycleScope.launch {
                SessionRemoteApi.revokeAllSessions()
                    .onSuccess { count ->
                        GlassToast.show(requireContext(), "Signed out of $count session(s)")
                        dismiss()
                        SessionRepository.signOut()
                    }
                    .onFailure { err ->
                        GlassToast.show(requireContext(), err.message ?: "Failed to revoke sessions")
                    }
            }
        }
        refreshSessions()
    }

    private fun refreshSessions() {
        viewLifecycleOwner.lifecycleScope.launch {
            val res = SessionRemoteApi.fetchActiveSessions()
            if (_binding == null) return@launch
            renderSessions(res.getOrDefault(emptyList()))
        }
    }

    private fun renderSessions(items: List<RemoteDeviceSession>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        binding.sessionsContainer.removeAllViews()
        if (items.isEmpty()) {
            binding.sessionsContainer.addView(TextView(ctx).apply {
                text = "No active sessions recorded yet."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        items.forEach { sess ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(ctx).apply {
                text = sess.deviceLabel
                textSize = 14f
                setTextColor(onSurface)
            })
            info.addView(TextView(ctx).apply {
                text = "Last active: ${sess.lastSeenAt}"
                textSize = 11.5f
                setTextColor(secondary)
            })
            val revokeBtn = TextView(ctx).apply {
                text = "Log Out"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.color_danger_action))
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setPadding((12 * density).toInt(), (7 * density).toInt(), (12 * density).toInt(), (7 * density).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    viewLifecycleOwner.lifecycleScope.launch {
                        SessionRemoteApi.revokeSession(sess.id)
                            .onSuccess {
                                GlassToast.show(ctx, "Device logged out")
                                refreshSessions()
                            }
                            .onFailure { err ->
                                GlassToast.show(ctx, err.message ?: "Failed")
                            }
                    }
                }
            }
            card.addView(info)
            card.addView(revokeBtn)
            binding.sessionsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
