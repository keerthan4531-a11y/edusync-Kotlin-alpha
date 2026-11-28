package com.edusync.feature.student.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.student.databinding.FragmentClassroomDetailBinding
import kotlinx.coroutines.launch

class ClassroomDetailFragment : Fragment() {

    private var _binding: FragmentClassroomDetailBinding? = null
    private val binding get() = _binding!!
    private var activeTab = "stream"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentClassroomDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val classroomId = arguments?.getString(ARG_ID).orEmpty()
        val classroomName = arguments?.getString(ARG_NAME).orEmpty()

        binding.tvDetailTitle.text = classroomName
        binding.btnBackClassrooms.setOnClickListener { parentFragmentManager.popBackStack() }

        binding.tabStream.setOnClickListener { selectTab("stream", classroomId) }
        binding.tabClasswork.setOnClickListener { selectTab("classwork", classroomId) }
        binding.tabPeople.setOnClickListener { selectTab("people", classroomId) }

        selectTab("stream", classroomId)
    }

    private fun selectTab(tab: String, classroomId: String) {
        activeTab = tab
        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabStream to "stream",
            binding.tabClasswork to "classwork",
            binding.tabPeople to "people"
        ).forEach { (view, key) ->
            val selected = key == tab
            view.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            view.setTextColor(if (selected) onInverse else onSurface)
        }

        when (tab) {
            "stream" -> renderStream(classroomId)
            "classwork" -> renderClasswork(classroomId)
            "people" -> renderPeople(classroomId)
        }
    }

    private fun renderStream(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)

        binding.detailTabContent.removeAllViews()
        val items = ClassroomRepository.announcements.value.filter { it.classroomId == classroomId }
        if (items.isEmpty()) {
            binding.detailTabContent.addView(TextView(ctx).apply {
                text = "No announcements yet."
                setTextColor(secondary)
            })
            return
        }
        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = item.content
                textSize = 14f
                setTextColor(onSurface)
            })
            card.addView(TextView(ctx).apply {
                text = item.createdAt
                textSize = 11.5f
                setTextColor(secondary)
                setPadding(0, (6 * density).toInt(), 0, 0)
            })
            binding.detailTabContent.addView(card)
        }
    }

    private fun renderClasswork(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.detailTabContent.removeAllViews()
        val items = ClassroomRepository.assignments.value.filter { it.classroomId == classroomId }
        items.forEach { asg ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = asg.title
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(ctx).apply {
                text = "${asg.description}\n${asg.dueDate} • +${asg.xpReward} XP • Max ${asg.maxPoints} pts"
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, (8 * density).toInt())
            })

            if (asg.submission != null) {
                card.addView(TextView(ctx).apply {
                    val gradeText = asg.submission?.grade?.let { "Grade: $it/${asg.maxPoints}" } ?: "Submitted (Pending review)"
                    text = "${asg.submission?.status} • $gradeText"
                    textSize = 12.5f
                    setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color))
                })
            } else {
                val etCode = EditText(ctx).apply {
                    hint = "Paste solution code..."
                    textSize = 13f
                    setTextColor(onSurface)
                    setHintTextColor(secondary)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                    setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                }
                val btnRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, (10 * density).toInt(), 0, 0)
                }
                val btnHint = TextView(ctx).apply {
                    text = "AI Hint"
                    textSize = 12.5f
                    setTextColor(onSurface)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                    setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                    setOnClickListener {
                        viewLifecycleOwner.lifecycleScope.launch {
                            val res = AiServiceLocator.gateway.generate(
                                AiRequest("stage-2", AiFeature.CODE_REVIEW, UserRole.STUDENT, asg.title)
                            )
                            GlassToast.show(ctx, res.message)
                        }
                    }
                }
                val btnSubmit = TextView(ctx).apply {
                    text = "Submit (+${asg.xpReward} XP)"
                    textSize = 12.5f
                    setTextColor(onInverse)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                    setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (8 * density).toInt() }
                    setOnClickListener {
                        ClassroomRepository.submitAssignment(asg.id, etCode.text?.toString().orEmpty().ifEmpty { "// submitted" })
                        GlassToast.show(ctx, "Assignment submitted! +${asg.xpReward} XP")
                        renderClasswork(classroomId)
                    }
                }
                btnRow.addView(btnHint)
                btnRow.addView(btnSubmit)
                card.addView(etCode)
                card.addView(btnRow)
            }
            binding.detailTabContent.addView(card)
        }
    }

    private fun renderPeople(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val cls = ClassroomRepository.classrooms.value.find { it.id == classroomId }

        binding.detailTabContent.removeAllViews()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = "Faculty: ${cls?.facultyName ?: "Instructor"}"
            textSize = 15f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(TextView(ctx).apply {
            text = "Enrolled Students: ${cls?.studentCount ?: 0}"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, (6 * density).toInt(), 0, 0)
        })
        binding.detailTabContent.addView(card)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_NAME = "arg_name"
        fun newInstance(id: String, name: String) = ClassroomDetailFragment().apply {
            arguments = bundleOf(ARG_ID to id, ARG_NAME to name)
        }
    }
}
