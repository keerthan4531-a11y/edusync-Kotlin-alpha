package com.edusync.feature.stage3.projects

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.feature.stage3.databinding.BottomSheetNewProjectBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class NewProjectBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetNewProjectBinding? = null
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
        _binding = BottomSheetNewProjectBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { _binding != null && isAdded }
        val problemId = arguments?.getString(ARG_PROBLEM_ID)
        arguments?.getString(ARG_PROBLEM_TITLE)?.let { binding.etProjectName.setText(it) }

        binding.btnCreateProject.setOnClickListener {
            val name = binding.etProjectName.text?.toString()?.trim().orEmpty()
            val desc = binding.etProjectDesc.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                GlassToast.show(requireContext(), "Enter project name")
                return@setOnClickListener
            }
            Stage3Repository.createProject(name, desc, problemId)
            GlassToast.show(requireContext(), "Created '$name'")
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_PROBLEM_ID = "arg_problem_id"
        private const val ARG_PROBLEM_TITLE = "arg_problem_title"
        fun newInstance(problemId: String? = null, problemTitle: String? = null) = NewProjectBottomSheet().apply {
            arguments = bundleOf(ARG_PROBLEM_ID to problemId, ARG_PROBLEM_TITLE to problemTitle)
        }
    }
}
