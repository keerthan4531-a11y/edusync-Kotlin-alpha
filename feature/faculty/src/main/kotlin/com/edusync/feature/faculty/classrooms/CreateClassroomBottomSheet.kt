package com.edusync.feature.faculty.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import kotlinx.coroutines.launch
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.BottomSheetCreateClassroomBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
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

    override fun onStart() {
        super.onStart()
        val sheetDialog = dialog as? BottomSheetDialog ?: return
        @Suppress("DEPRECATION")
        sheetDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val sheet = sheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.setBackgroundResource(android.R.color.transparent)
        sheet?.let {
            BottomSheetBehavior.from(it).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        FacultyUiHelpers.applyLuxuryMaterial(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(binding.root, minTopPad = 0, minBottomPad = FacultyUiHelpers.dp(requireContext(), 24))
        binding.btnCreate.setOnClickListener {
            val name = binding.etClassName.text.toString().trim()
            val dept = binding.etSubject.text.toString().trim()
            val semester = binding.etSemester.text.toString().trim()
            val desc = binding.etDescription.text.toString().trim()
            if (name.isEmpty() || dept.isEmpty()) {
                GlassToast.show(requireContext(), "Enter classroom name & department")
                return@setOnClickListener
            }
            val duplicate = FacultyRepository.classrooms().any {
                !it.archived &&
                    it.name.equals(name, ignoreCase = true) &&
                    it.semester.equals(semester, ignoreCase = true)
            }
            if (duplicate) {
                GlassToast.show(requireContext(), "Note: a class with this name & semester already exists")
            }
            binding.btnCreate.isEnabled = false
            binding.btnCreate.text = "Creating..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = FacultyRepository.createClassroomRemote(
                    name = name,
                    subject = dept,
                    description = desc,
                    department = dept,
                    semester = semester
                )
                if (!isAdded || _binding == null) return@launch
                binding.btnCreate.isEnabled = true
                binding.btnCreate.text = "Create Classroom"
                res.onSuccess { created ->
                    GlassToast.show(requireContext(), "Created ${created.name} (${created.code})")
                    onCreated()
                    dismiss()
                }.onFailure { err ->
                    val msg = err.message?.substringAfter(": ")?.ifBlank { "Failed to create classroom" }
                        ?: "Failed to create classroom"
                    GlassToast.show(requireContext(), msg)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
