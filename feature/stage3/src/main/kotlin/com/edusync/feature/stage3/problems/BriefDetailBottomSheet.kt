package com.edusync.feature.stage3.problems

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.feature.stage3.databinding.BottomSheetBriefDetailBinding
import com.edusync.feature.stage3.projects.NewProjectBottomSheet
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Full untruncated detail reader for a Stage 3 Problem Statement.
 * Renders strictly real model fields (`source`, `domain`, `title`, `description`) — zero invented fields.
 */
class BriefDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetBriefDetailBinding? = null
    private val binding get() = _binding!!

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetBriefDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { _binding != null && isAdded }

        val id = arguments?.getString(ARG_ID).orEmpty()
        val title = arguments?.getString(ARG_TITLE).orEmpty()
        val description = arguments?.getString(ARG_DESC).orEmpty()
        val source = arguments?.getString(ARG_SOURCE).orEmpty()
        val domain = arguments?.getString(ARG_DOMAIN).orEmpty()

        if (source.isNotEmpty()) {
            binding.tvDetailSourcePill.text = source
            binding.tvDetailSourcePill.visibility = View.VISIBLE
        } else {
            binding.tvDetailSourcePill.visibility = View.GONE
        }

        if (domain.isNotEmpty()) {
            binding.tvDetailDomainPill.text = domain
            binding.tvDetailDomainPill.visibility = View.VISIBLE
        } else {
            binding.tvDetailDomainPill.visibility = View.GONE
        }

        binding.tvDetailTitle.text = title
        binding.tvDetailDescription.text = description

        binding.btnDetailLinkProject.setOnClickListener {
            val ctx = requireContext()
            val fm = parentFragmentManager
            val projects = Stage3Repository.projects.value
            if (projects.isEmpty()) {
                GlassToast.show(ctx, "Create a project first")
                return@setOnClickListener
            }
            dismiss()
            GlassOptionPickerBottomSheet.newInstance(
                title = "Link to Project",
                subtitle = title,
                options = projects.map { it.name }
            ).apply {
                onOptionSelected = { idx, _ ->
                    val target = projects.getOrNull(idx)
                    if (target != null) {
                        Stage3Repository.linkProblemToProject(target.id, id)
                        GlassToast.show(ctx, "Linked to ${target.name}")
                    }
                }
            }.show(fm, "link_project_picker")
        }

        binding.btnDetailNewProject.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            NewProjectBottomSheet.newInstance(id, title).show(fm, "ps_project")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_TITLE = "arg_title"
        private const val ARG_DESC = "arg_desc"
        private const val ARG_SOURCE = "arg_source"
        private const val ARG_DOMAIN = "arg_domain"

        fun newInstance(
            id: String,
            title: String,
            description: String,
            source: String,
            domain: String
        ) = BriefDetailBottomSheet().apply {
            arguments = bundleOf(
                ARG_ID to id,
                ARG_TITLE to title,
                ARG_DESC to description,
                ARG_SOURCE to source,
                ARG_DOMAIN to domain
            )
        }
    }
}
