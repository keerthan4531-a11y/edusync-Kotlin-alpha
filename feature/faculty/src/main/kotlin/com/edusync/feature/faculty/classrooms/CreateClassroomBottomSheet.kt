package com.edusync.feature.faculty.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.faculty.databinding.BottomSheetCreateClassroomBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class CreateClassroomBottomSheet(
    private val onCreated: () -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetCreateClassroomBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetCreateClassroomBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnCreate.setOnClickListener {
            val name = binding.etClassName.text.toString().trim()
            val subject = binding.etSubject.text.toString().trim()
            val desc = binding.etDescription.text.toString().trim()
            if (name.isEmpty() || subject.isEmpty()) {
                GlassToast.show(requireContext(), "Enter classroom name & subject")
                return@setOnClickListener
            }
            val created = FacultyRepository.createClassroom(name, subject, desc)
            GlassToast.show(requireContext(), "Created ${created.name} (${created.code})")
            onCreated()
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
