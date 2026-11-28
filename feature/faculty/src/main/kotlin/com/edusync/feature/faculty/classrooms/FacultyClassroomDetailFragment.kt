package com.edusync.feature.faculty.classrooms

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyClassroomDetailBinding

class FacultyClassroomDetailFragment : Fragment() {

    private var _binding: FragmentFacultyClassroomDetailBinding? = null
    private val binding get() = _binding!!

    private var classroomId: String = ""
    private var selectedTab: Int = 0 // 0=Stream, 1=Classwork, 2=Grades, 3=People

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        classroomId = arguments?.getString(ARG_ID).orEmpty()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyClassroomDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        val cls = FacultyRepository.getClassroom(classroomId)
        binding.tvClassName.text = cls?.name ?: "Classroom"
        binding.tvClassMeta.text = "Code: ${cls?.code ?: "-"}  •  ${cls?.studentCount ?: 0} Students"

        renderTabs()
        renderContent()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.tabContainer.removeAllViews()
        val tabs = listOf("Stream", "Classwork", "Grades", "People")
        tabs.forEachIndexed { idx, label ->
            binding.tabContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.btnTabAction.text = when (selectedTab) {
            0 -> "+ Announce"
            1 -> "+ Assignment"
            2 -> "Pending"
            else -> "+ Add Student"
        }
        binding.btnTabAction.setOnClickListener {
            when (selectedTab) {
                0 -> showAnnouncementDialog()
                1 -> showCreateAssignmentDialog()
                2 -> GlassToast.show(ctx, "Tap any submission card to grade")
                else -> showAddStudentDialog()
            }
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.contentContainer.removeAllViews()
        when (selectedTab) {
            0 -> {
                val posts = FacultyRepository.announcementsFor(classroomId)
                if (posts.isEmpty()) {
                    binding.contentContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No announcements yet. Tap + Announce to post."))
                }
                posts.forEach { post ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, post.author, 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, post.timestamp, 2))
                    card.addView(TextView(ctx).apply {
                        text = post.message
                        textSize = 13f
                        setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = FacultyUiHelpers.dp(ctx, 8) }
                    })
                    binding.contentContainer.addView(card)
                }
            }
            1 -> {
                val assignments = FacultyRepository.assignmentsFor(classroomId)
                if (assignments.isEmpty()) {
                    binding.contentContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No classwork assignments yet."))
                }
                assignments.forEach { asg ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, asg.title, 15f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Due: ${asg.dueDate}  •  Max Marks: ${asg.maxMarks}  •  ${asg.submissionCount} turned in", 4))
                    binding.contentContainer.addView(card)
                }
            }
            2 -> {
                val subs = FacultyRepository.submissionsFor(classroomId)
                if (subs.isEmpty()) {
                    binding.contentContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No student submissions in this classroom yet."))
                }
                subs.forEach { sub ->
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showGradeDialog(sub.id, sub.studentName, sub.grade, sub.feedback) }
                    }
                    card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14f))
                    val gradeText = if (sub.grade != null) "Graded: ${sub.grade}/100" else "Pending Review"
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "$gradeText  •  ${sub.submittedAt}", 4))
                    if (sub.feedback.isNotEmpty()) {
                        card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 4))
                    }
                    binding.contentContainer.addView(card)
                }
            }
            else -> {
                val students = FacultyRepository.studentsFor(classroomId)
                if (students.isEmpty()) {
                    binding.contentContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No students enrolled yet. Tap + Add Student."))
                }
                students.forEach { st ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, "${st.name} (${st.rollNumber})", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${st.email}  •  Attendance: ${st.attendancePercent}%", 4))
                    binding.contentContainer.addView(card)
                }
            }
        }
    }

    private fun showAnnouncementDialog() {
        val ctx = requireContext()
        val input = EditText(ctx).apply { hint = "Write announcement for students..." }
        AlertDialog.Builder(ctx)
            .setTitle("Post Announcement")
            .setView(input)
            .setPositiveButton("Post") { _, _ ->
                val msg = input.text.toString().trim()
                if (msg.isNotEmpty()) {
                    val author = SessionRepository.session.value?.name ?: "Faculty"
                    FacultyRepository.postAnnouncement(classroomId, author, msg)
                    renderContent()
                    GlassToast.show(ctx, "Announcement posted")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCreateAssignmentDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etTitle = EditText(ctx).apply { hint = "Assignment Title" }
        val etDue = EditText(ctx).apply { hint = "Due Date (e.g., Dec 10)" }
        layout.addView(etTitle)
        layout.addView(etDue)

        AlertDialog.Builder(ctx)
            .setTitle("New Assignment")
            .setView(layout)
            .setPositiveButton("Create") { _, _ ->
                val title = etTitle.text.toString().trim()
                val due = etDue.text.toString().trim().ifEmpty { "Dec 10" }
                if (title.isNotEmpty()) {
                    FacultyRepository.createAssignment(classroomId, title, due, 100)
                    renderContent()
                    GlassToast.show(ctx, "Assignment created")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showGradeDialog(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etGrade = EditText(ctx).apply {
            hint = "Marks (0-100)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            if (currentGrade != null) setText(currentGrade.toString())
        }
        val etFeedback = EditText(ctx).apply {
            hint = "Feedback comment"
            setText(currentFeedback)
        }
        layout.addView(etGrade)
        layout.addView(etFeedback)

        AlertDialog.Builder(ctx)
            .setTitle("Grade $studentName")
            .setView(layout)
            .setPositiveButton("Save Grade") { _, _ ->
                val grade = etGrade.text.toString().toIntOrNull()
                if (grade != null) {
                    FacultyRepository.gradeSubmission(subId, grade, etFeedback.text.toString().trim())
                    renderContent()
                    GlassToast.show(ctx, "Saved grade $grade/100")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddStudentDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(ctx).apply { hint = "Student Name" }
        val etRoll = EditText(ctx).apply { hint = "Roll Number (e.g., 22CS041)" }
        val etEmail = EditText(ctx).apply { hint = "Email" }
        layout.addView(etName)
        layout.addView(etRoll)
        layout.addView(etEmail)

        AlertDialog.Builder(ctx)
            .setTitle("Add Student")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val name = etName.text.toString().trim()
                val roll = etRoll.text.toString().trim().ifEmpty { "22CS099" }
                val email = etEmail.text.toString().trim().ifEmpty { "student@edusync.edu" }
                if (name.isNotEmpty()) {
                    FacultyRepository.addStudentToClassroom(classroomId, name, email, roll)
                    renderContent()
                    GlassToast.show(ctx, "Added $name")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "classroom_id"
        fun newInstance(classroomId: String) = FacultyClassroomDetailFragment().apply {
            arguments = Bundle().apply { putString(ARG_ID, classroomId) }
        }
    }
}
