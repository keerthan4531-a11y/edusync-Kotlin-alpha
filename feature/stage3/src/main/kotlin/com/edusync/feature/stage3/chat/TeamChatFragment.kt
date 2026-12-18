package com.edusync.feature.stage3.chat

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.feature.stage3.databinding.FragmentTeamChatBinding
import kotlinx.coroutines.launch

class TeamChatFragment : Fragment() {

    private var _binding: FragmentTeamChatBinding? = null
    private val binding get() = _binding!!
    private var selectedProjectId: String = "proj-1"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTeamChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackTeamChat)
        selectedProjectId = Stage3Repository.projects.value.firstOrNull()?.id ?: "proj-1"
        Stage3Repository.connectLiveChat(selectedProjectId)

        binding.btnSendTeamChat.setOnClickListener {
            val text = binding.etTeamChatInput.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                Stage3Repository.sendTeamMessage(selectedProjectId, text)
                binding.etTeamChatInput.text?.clear()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage3Repository.teamMessages.collect { renderMessages() }
            }
        }
    }

    private fun renderMessages() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.teamChatContainer.removeAllViews()

        // Project Switcher Pills
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, (10 * density).toInt())
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        Stage3Repository.projects.value.forEach { proj ->
            val selected = proj.id == selectedProjectId
            row.addView(TextView(ctx).apply {
                text = proj.name
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(
                    if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                    else com.edusync.core.designsystem.R.drawable.bg_glass_pill
                )
                setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    selectedProjectId = proj.id
                    Stage3Repository.connectLiveChat(selectedProjectId)
                    renderMessages()
                }
            })
        }
        scroll.addView(row)
        binding.teamChatContainer.addView(scroll)

        val filtered = Stage3Repository.teamMessages.value.filter { it.projectId == selectedProjectId }
        filtered.forEachIndexed { idx, msg ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
            }
            card.addView(TextView(ctx).apply {
                text = "${msg.senderName} • ${msg.timeLabel}"
                textSize = 11.5f
                setTextColor(secondary)
            })
            card.addView(TextView(ctx).apply {
                text = msg.content
                textSize = 14f
                setTextColor(onSurface)
            })
            binding.teamChatContainer.addView(card)
            if (idx == filtered.lastIndex) {
                PageMotionBlueprint.animateChatBubblePopIn(card)
            }
        }
    }

    override fun onDestroyView() {
        Stage3Repository.disconnectLiveChat()
        super.onDestroyView()
        _binding = null
    }
}
