package com.edusync.feature.stage4.portfolio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.stage4.databinding.FragmentStage4ListBinding

class PortfolioFragment : Fragment() {

    private var _binding: FragmentStage4ListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage4ListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvStage4ListTitle.text = "Live Portfolio"
        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackStage4List)

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        val user = SessionRepository.session.value
        val acad = SessionRepository.academicProfile.value
        val projects = Stage3Repository.projects.value
        val portfolioUrl = "https://edusync.dev/u/${user?.id ?: "student"}"

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((18 * density).toInt(), (18 * density).toInt(), (18 * density).toInt(), (18 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = user?.name ?: "Student"
            textSize = 20f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(TextView(ctx).apply {
            text = "${acad.bio}\n\nSkills: ${acad.skills}\nProjects: ${projects.joinToString(", ") { it.name }}\nURL: $portfolioUrl"
            textSize = 13.5f
            setTextColor(secondary)
            setPadding(0, (8 * density).toInt(), 0, (14 * density).toInt())
        })
        card.addView(Button(ctx).apply {
            text = "Copy Portfolio Link"
            setTextColor(onInverse)
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setOnClickListener {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Portfolio URL", portfolioUrl))
                GlassToast.show(ctx, "Copied $portfolioUrl")
            }
        })
        binding.stage4ListContainer.addView(card)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
