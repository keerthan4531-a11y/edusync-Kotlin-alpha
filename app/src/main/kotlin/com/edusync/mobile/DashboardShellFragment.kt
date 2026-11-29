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
import com.edusync.core.designsystem.GlassToast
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
        val tabName = arguments?.getString(ARG_TAB) ?: "Models"

        binding.tvWelcomeTitle.text = tabName
        binding.tvRoleSubtitle.text = "${session.name} • ${session.role.displayName} Workspace"
        binding.statsRow.visibility = View.VISIBLE

        binding.cardAiBanner.setOnClickListener {
            AiStubBottomSheet().show(parentFragmentManager, "ai_stub")
        }

        populatePortalCards(session.role, tabName)
    }

    private fun populatePortalCards(role: UserRole, tabName: String) {
        binding.modulesContainer.removeAllViews()
        val items: List<Pair<String, String>> = when (role) {
            UserRole.STUDENT -> LearningStage.entries.map { stage ->
                "Stage ${stage.number}: ${stage.title}" to "${stage.subtitle} • Unlocks at ${stage.unlockXp} XP"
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
            UserRole.AI_ADMIN -> when (tabName) {
                "Routing" -> listOf(
                    "Stage 1 Fluency Routing" to "Low-latency speech & conversational rubric pipeline",
                    "Stage 2 Coding Arena Engine" to "Deterministic syntax, complexity & hint synthesis",
                    "Fallback Resilience Policy" to "Zero-downtime cascading failover across 4 inference tiers"
                )
                "Telemetry" -> listOf(
                    "Token Budget & Efficiency" to "Real-time prompt caching & concise rubric optimization",
                    "Latency Distribution (P50 / P95)" to "210 ms median • 480 ms tail across active sessions",
                    "Guardrail & Safety Audits" to "100% policy compliance across student coaching prompts"
                )
                "Studio" -> listOf(
                    "Live Prompt Sandbox" to "Launch interactive INIXA session to test persona accuracy",
                    "Role Persona Profiles" to "Inspect Student Coach, Faculty Co-Pilot & HOD Strategist presets",
                    "Evaluation Benchmarks" to "Verify scoring consistency across Stage 1–4 rubrics"
                )
                else -> listOf(
                    "Multi-Tier Inference Gateway" to "Primary cloud models with automatic resilience fallback",
                    "Model Routing Matrix" to "Stage-specific model selection for optimal speed & quality",
                    "Observability & Health" to "Continuous latency, token efficiency & error monitoring"
                )
            }
        }

        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val density = resources.displayMetrics.density

        items.forEach { (title, subtitle) ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((20 * density).toInt(), (18 * density).toInt(), (20 * density).toInt(), (18 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (14 * density).toInt()
                }
                setOnClickListener {
                    if (title.contains("Sandbox", ignoreCase = true) || title.contains("Gateway", ignoreCase = true)) {
                        AiStubBottomSheet().show(parentFragmentManager, "ai_stub")
                    } else {
                        GlassToast.show(ctx, "$title active & synced")
                    }
                }
            }
            val tvTitle = TextView(ctx).apply {
                text = title
                textSize = 16f
                letterSpacing = -0.015f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(ctx).apply {
                text = subtitle
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (5 * density).toInt(), 0, 0)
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
