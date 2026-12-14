package com.edusync.feature.student.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.student.common.StudentSheetHelper
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.BottomSheetJoinClassroomBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class JoinClassroomBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetJoinClassroomBinding? = null
    private val binding get() = _binding!!

    override fun onStart() {
        super.onStart()
        StudentSheetHelper.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetJoinClassroomBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StudentSheetHelper.styleSheetRoot(view) { _binding != null && isAdded }
        binding.btnConfirmJoin.setOnClickListener {
            val code = binding.etClassCode.text?.toString().orEmpty()
            if (!StudentUiLogic.isValidClassCode(code)) {
                GlassToast.show(requireContext(), "Enter a valid code (at least 4 alphanumeric characters)")
                return@setOnClickListener
            }
            if (ClassroomRepository.joinByCode(code)) {
                GlassToast.show(requireContext(), "Joined classroom ${code.trim().uppercase()}")
                dismiss()
            } else {
                GlassToast.show(requireContext(), "Enter at least 4 characters")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
