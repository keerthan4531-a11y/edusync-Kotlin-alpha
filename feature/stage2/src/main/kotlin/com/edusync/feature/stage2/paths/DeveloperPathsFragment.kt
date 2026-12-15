package com.edusync.feature.stage2.paths

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.feature.stage2.databinding.FragmentDeveloperPathsBinding
import kotlinx.coroutines.launch

class DeveloperPathsFragment : Fragment() {

    private var _binding: FragmentDeveloperPathsBinding? = null
    private val binding get() = _binding!!

    private var selectedKey = "python"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDeveloperPathsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackDevPaths)
        renderPathPills()
        renderLessons()
    }

    private fun renderPathPills() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.devPathPills.removeAllViews()
        Stage2Repository.devPaths.forEach { path ->
            val selected = path.key == selectedKey
            val pill = TextView(ctx).apply {
                text = path.title.substringBefore(" ")
                textSize = 12.5f
                setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setOnClickListener {
                    selectedKey = path.key
                    renderPathPills()
                    renderLessons()
                }
            }
            binding.devPathPills.addView(pill)
            ThemeManager.applySelectableTab(pill, selected = selected)
        }
    }

    private fun renderLessons() {
        val course = Stage2Repository.devPaths.find { it.key == selectedKey } ?: return
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)
        val bossColor = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent)

        binding.devPathLessonsContainer.removeAllViews()

        course.lessons.forEach { lesson ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * density).toInt()
                }
            }
            card.addView(TextView(ctx).apply {
                text = lesson.title
                textSize = 15.5f
                setTextColor(if (lesson.isBoss) bossColor else onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(ctx).apply {
                text = "${lesson.theory}\n\nHint: ${lesson.hint}"
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, (10 * density).toInt())
            })
            card.addView(Button(ctx).apply {
                text = if (lesson.isBoss) "Run Boss Code" else "▶ Run Lesson"
                setTextColor(onInverse)
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                setOnClickListener {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = AiServiceLocator.gateway.executeCodeStub(lesson.language, lesson.initialCode)
                        if (_binding != null && isAdded) {
                            GlassToast.show(requireContext(), res.statusText)
                        }
                    }
                }
            })
            binding.devPathLessonsContainer.addView(card)
        }
        binding.devPathLessonsContainer.post {
            if (_binding != null && isAdded) {
                ThemeManager.reapplyAppearance(binding.devPathLessonsContainer)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
