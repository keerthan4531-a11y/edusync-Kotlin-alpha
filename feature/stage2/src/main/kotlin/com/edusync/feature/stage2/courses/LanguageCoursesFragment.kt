package com.edusync.feature.stage2.courses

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
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.feature.stage2.databinding.FragmentLanguageCoursesBinding
import kotlinx.coroutines.launch

class LanguageCoursesFragment : Fragment() {

    private var _binding: FragmentLanguageCoursesBinding? = null
    private val binding get() = _binding!!

    private var selectedCourseId = "c"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLanguageCoursesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackCourses)
        binding.tabCourseC.setOnClickListener { selectCourse("c") }
        binding.tabCourseCpp.setOnClickListener { selectCourse("cpp") }
        binding.tabCoursePy.setOnClickListener { selectCourse("python") }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.courses.collect { renderCourse() }
            }
        }
        selectCourse("c")
    }

    private fun selectCourse(id: String) {
        selectedCourseId = id
        val ctx = requireContext()
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabCourseC to "c",
            binding.tabCourseCpp to "cpp",
            binding.tabCoursePy to "python"
        ).forEach { (tab, key) ->
            val selected = key == id
            tab.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else android.R.color.transparent
            )
            tab.setTextColor(if (selected) onInverse else secondary)
        }
        renderCourse()
    }

    private fun renderCourse() {
        val course = Stage2Repository.courses.value.find { it.id == selectedCourseId } ?: return
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val green = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color)

        binding.coursesContainer.removeAllViews()

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * density).toInt()
            }
        }
        header.addView(TextView(ctx).apply {
            text = course.title
            textSize = 17f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        header.addView(TextView(ctx).apply {
            text = "${course.description}\n${course.difficulty} • ${course.duration} • ${course.totalCredits} Credits"
            textSize = 12.5f
            setTextColor(secondary)
            setPadding(0, (4 * density).toInt(), 0, 0)
        })
        binding.coursesContainer.addView(header)

        course.modules.forEach { mod ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                alpha = if (mod.completed) 0.72f else 1f
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
                setOnClickListener {
                    Stage2Repository.toggleCourseModuleComplete(course.id, mod.id)
                    if (!mod.completed) GlassToast.show(ctx, "+${mod.credits} XP earned!")
                }
            }
            card.addView(TextView(ctx).apply {
                text = if (mod.completed) "${mod.title} ✓" else "${mod.title} (+${mod.credits} XP)"
                textSize = 14.5f
                setTextColor(if (mod.completed) green else onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(ctx).apply {
                text = mod.topics.joinToString(" • ")
                textSize = 12.5f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            binding.coursesContainer.addView(card)
        }
        binding.coursesContainer.post {
            if (_binding != null) {
                ThemeManager.applyAppearanceToTree(binding.coursesContainer)
                GlassRimHelper.applyToTree(binding.coursesContainer)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
