package com.edusync.feature.student.mail

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.student.common.StudentSheetHelper
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.BottomSheetComposeMailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class ComposeMailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetComposeMailBinding? = null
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
        _binding = BottomSheetComposeMailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StudentSheetHelper.styleSheetRoot(view) { _binding != null && isAdded }

        arguments?.getString(ARG_TO)?.let { binding.etMailTo.setText(it) }
        arguments?.getString(ARG_SUBJECT)?.let { binding.etMailSubject.setText(it) }

        binding.btnSendMail.setOnClickListener {
            val to = binding.etMailTo.text?.toString()?.trim().orEmpty()
            val subject = binding.etMailSubject.text?.toString()?.trim().orEmpty()
            val body = binding.etMailBody.text?.toString()?.trim().orEmpty()
            if (to.isEmpty() || subject.isEmpty() || body.isEmpty()) {
                GlassToast.show(requireContext(), "Please fill all fields")
                return@setOnClickListener
            }
            if (!StudentUiLogic.isValidEmail(to)) {
                GlassToast.show(requireContext(), "Enter a valid recipient email address")
                return@setOnClickListener
            }
            MailAndNotifRepository.sendMail(to, subject, body)
            GlassToast.show(requireContext(), "Mail sent!")
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TO = "arg_to"
        private const val ARG_SUBJECT = "arg_subject"
        fun newInstance(to: String = "", subject: String = "") = ComposeMailBottomSheet().apply {
            arguments = bundleOf(ARG_TO to to, ARG_SUBJECT to subject)
        }
    }
}
