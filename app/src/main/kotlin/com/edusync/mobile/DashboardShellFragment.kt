package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.model.LearningStage
import com.edusync.core.model.UserRole
import com.edusync.mobile.databinding.FragmentDashboardShellBinding

class DashboardShellFragment : Fragment() {

    private var _binding: FragmentDashboardShellBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardShellBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val session = SessionRepository.session.value ?: return
        val tabName = arguments?.getString(ARG_TAB) ?: "Home"

        binding.tvWelcomeTitle.text = "Hi, ${session.name}"
        binding.tvRoleSubtitle.text = "${session.role.displayName} Portal • $tabName"
        binding.statsRow.visibility = View.GONE

        binding.cardAiBanner.setOnClickListener {
            AiStubBottomSheet().show(parentFragmentManager, "ai_stub")
        }

        populatePortalCards(session.role)
    }

    private fun populatePortalCards(role: UserRole) {
        binding.modulesContainer.removeAllViews()
        val items: List<Pair<String, String>> = when (role) {
            UserRole.STUDENT -> LearningStage.entries.map { stage ->
                "Stage ${stage.number}: ${stage.title}" to "${stage.subtitle} (Unlocks at ${stage.unlockXp} XP)"
            }
            UserRole.FACULTY -> listOf(
                "Classrooms & Stream" to "Manage announcements, assignments & student invites",
                "Grades & Submissions" to "Review student code submissions & assign grades",
                "Attendance & Schedule" to "Mark daily attendance & manage timetable"
            )
            UserRole.HOD -> listOf(
                "Department Analytics" to "Track student XP, stage completion & faculty load",
                "Curriculum & Syllabus" to "Manage department courses and syllabus units",
                "Approvals & Resources" to "Review pending requests, labs & software licenses"
            )
            UserRole.AI_ADMIN -> listOf(
                "E:\\free api Gateway" to "Status: Waiting for API config (Phase 6)",
                "Model Routing Matrix" to "Configure primary & fallback models per stage",
                "Request Logs" to "Latency, token usage & error tracking"
            )
        }

        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val density = resources.displayMetrics.density

        items.forEach { (title, subtitle) ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((18 * density).toInt(), (16 * density).toInt(), (18 * density).toInt(), (16 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (10 * density).toInt()
                }
            }
            val tvTitle = TextView(ctx).apply {
                text = title
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(ctx).apply {
                text = subtitle
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, 0)
            }
            card.addView(tvTitle)
            card.addView(tvSub)
            binding.modulesContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TAB = "arg_tab"
        fun newInstance(tabName: String) = DashboardShellFragment().apply {
            arguments = bundleOf(ARG_TAB to tabName)
        }
    }
}
