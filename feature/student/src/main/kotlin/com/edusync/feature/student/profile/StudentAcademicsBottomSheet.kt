package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.RemoteStudentAttendanceSummary
import com.edusync.core.data.remote.RemoteStudentInternalMark
import com.edusync.core.data.remote.RemoteStudentLeave
import com.edusync.core.data.remote.StudentAcademicsRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.BottomSheetStudentAcademicsBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class StudentAcademicsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetStudentAcademicsBinding? = null
    private val binding get() = _binding!!
    private var selectedTab: Int = 0 // 0=Attendance, 1=Marks, 2=Leave/OD

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetStudentAcademicsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        selectedTab = arguments?.getInt(ARG_INITIAL_TAB, 0) ?: 0
        renderTabs()
        loadCurrentTab()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                EduSyncWsClient.events.collect { eventType ->
                    if (eventType == "ATTENDANCE_MARKED" || eventType == "MARK_UPDATED" || eventType == "LEAVE_REVIEWED") {
                        loadCurrentTab()
                    }
                }
            }
        }
    }

    private fun renderTabs() {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.academicsTabRow.removeAllViews()
        listOf("Attendance", "Internal Marks", "Leave / OD").forEachIndexed { idx, label ->
            val selected = idx == selectedTab
            binding.academicsTabRow.addView(TextView(ctx).apply {
                text = label
                textSize = 12f
                setTextColor(if (selected) onInverse else onSurface)
                setBackgroundResource(if (selected) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    selectedTab = idx
                    renderTabs()
                    loadCurrentTab()
                }
            })
        }
    }

    private fun loadCurrentTab() {
        viewLifecycleOwner.lifecycleScope.launch {
            when (selectedTab) {
                0 -> {
                    val res = StudentAcademicsRemoteApi.fetchAttendance()
                    if (_binding == null) return@launch
                    renderAttendance(res.getOrNull(), res.exceptionOrNull()?.message)
                }
                1 -> {
                    val res = StudentAcademicsRemoteApi.fetchMarks()
                    if (_binding == null) return@launch
                    renderMarks(res.getOrDefault(emptyList()), res.exceptionOrNull()?.message)
                }
                else -> {
                    val res = StudentAcademicsRemoteApi.fetchMyLeaves()
                    if (_binding == null) return@launch
                    renderLeaves(res.getOrDefault(emptyList()), res.exceptionOrNull()?.message)
                }
            }
        }
    }

    private fun renderAttendance(summary: RemoteStudentAttendanceSummary?, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val danger = ContextCompat.getColor(ctx, DesignR.color.color_danger_action)

        binding.academicsContentContainer.removeAllViews()
        if (summary == null) {
            binding.academicsContentContainer.addView(TextView(ctx).apply {
                text = error ?: "Sign in to view live attendance."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        val overallCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        overallCard.addView(TextView(ctx).apply {
            text = "Overall Attendance: ${summary.overallPercent}%"
            textSize = 16f
            setTextColor(if (summary.overallTotal > 0 && summary.overallPercent < 75.0) danger else onSurface)
        })
        overallCard.addView(TextView(ctx).apply {
            text = "${summary.overallAttended} / ${summary.overallTotal} sessions attended"
            textSize = 12f
            setTextColor(secondary)
        })
        binding.academicsContentContainer.addView(overallCard)

        if (summary.classrooms.isEmpty()) {
            binding.academicsContentContainer.addView(TextView(ctx).apply {
                text = "Join a classroom to see live subject-wise attendance."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        summary.classrooms.forEach { c ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(TextView(ctx).apply {
                text = c.classroomName
                textSize = 14f
                setTextColor(onSurface)
            })
            left.addView(TextView(ctx).apply {
                text = "${c.attended} / ${c.total} classes"
                textSize = 12f
                setTextColor(secondary)
            })
            val badge = TextView(ctx).apply {
                text = "${c.percent}% (${c.status})"
                textSize = 12f
                setTextColor(if (c.status == "LOW") danger else onSurface)
            }
            card.addView(left)
            card.addView(badge)
            binding.academicsContentContainer.addView(card)
        }
    }

    private fun renderMarks(marks: List<RemoteStudentInternalMark>, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)

        binding.academicsContentContainer.removeAllViews()
        if (marks.isEmpty()) {
            binding.academicsContentContainer.addView(TextView(ctx).apply {
                text = error ?: "No internal marks published yet."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        marks.forEach { m ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(TextView(ctx).apply {
                text = m.examType
                textSize = 14f
                setTextColor(onSurface)
            })
            left.addView(TextView(ctx).apply {
                text = "Updated ${m.updatedAt}"
                textSize = 11.5f
                setTextColor(secondary)
            })
            card.addView(left)
            card.addView(TextView(ctx).apply {
                text = "${m.marks} / ${m.maxMarks}"
                textSize = 14f
                setTextColor(onSurface)
            })
            binding.academicsContentContainer.addView(card)
        }
    }

    private fun renderLeaves(leaves: List<RemoteStudentLeave>, error: String?) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.academicsContentContainer.removeAllViews()

        // Submit Leave / OD Form
        val form = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(DesignR.drawable.bg_glass_card)
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * density).toInt() }
        }
        val etType = EditText(ctx).apply {
            hint = "Type: OD / MEDICAL / CASUAL"
            setText("OD")
            setTextColor(onSurface)
            setHintTextColor(secondary)
            textSize = 13f
        }
        val etDates = EditText(ctx).apply {
            hint = "Dates (e.g. Dec 22 - Dec 23)"
            setTextColor(onSurface)
            setHintTextColor(secondary)
            textSize = 13f
        }
        val etReason = EditText(ctx).apply {
            hint = "Reason for leave / OD"
            setTextColor(onSurface)
            setHintTextColor(secondary)
            textSize = 13f
        }
        val submitBtn = TextView(ctx).apply {
            text = "Submit Leave / OD Request"
            textSize = 12.5f
            setTextColor(onInverse)
            setBackgroundResource(DesignR.drawable.bg_primary_pill)
            gravity = android.view.Gravity.CENTER
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            setOnClickListener {
                Haptics.confirm(it)
                val type = etType.text?.toString()?.trim().orEmpty().ifBlank { "OD" }
                val dates = etDates.text?.toString()?.trim().orEmpty()
                val reason = etReason.text?.toString()?.trim().orEmpty()
                if (dates.isBlank() || reason.isBlank()) {
                    GlassToast.show(ctx, "Enter dates and reason")
                    return@setOnClickListener
                }
                viewLifecycleOwner.lifecycleScope.launch {
                    StudentAcademicsRemoteApi.submitLeave(type, dates, reason)
                        .onSuccess {
                            GlassToast.show(ctx, "Leave / OD request submitted!")
                            loadCurrentTab()
                        }
                        .onFailure { err ->
                            GlassToast.show(ctx, err.message ?: "Submit failed")
                        }
                }
            }
        }
        form.addView(etType)
        form.addView(etDates)
        form.addView(etReason)
        form.addView(submitBtn)
        binding.academicsContentContainer.addView(form)

        if (leaves.isEmpty()) {
            binding.academicsContentContainer.addView(TextView(ctx).apply {
                text = error ?: "No leave requests submitted yet."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        leaves.forEach { l ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = "${l.leaveType} • ${l.dates}  [${l.status}]"
                textSize = 13.5f
                setTextColor(onSurface)
            })
            card.addView(TextView(ctx).apply {
                text = if (l.remarks.isNotBlank()) "${l.reason} — Remarks: ${l.remarks}" else l.reason
                textSize = 12f
                setTextColor(secondary)
            })
            binding.academicsContentContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_INITIAL_TAB = "arg_initial_tab"

        fun newInstance(initialTab: Int = 0): StudentAcademicsBottomSheet =
            StudentAcademicsBottomSheet().apply {
                arguments = Bundle().apply { putInt(ARG_INITIAL_TAB, initialTab) }
            }
    }
}
