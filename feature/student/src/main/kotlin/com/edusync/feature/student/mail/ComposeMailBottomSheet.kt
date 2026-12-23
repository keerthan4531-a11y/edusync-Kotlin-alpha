package com.edusync.feature.student.mail

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.MailAndNotifRepository
import kotlinx.coroutines.launch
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
            binding.btnSendMail.isEnabled = false
            binding.btnSendMail.text = "Sending..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = MailAndNotifRepository.sendMailRemote(to, subject, body)
                if (!isAdded || _binding == null) return@launch
                binding.btnSendMail.isEnabled = true
                binding.btnSendMail.text = "Send Mail"
                res.onSuccess {
                    GlassToast.show(requireContext(), "Mail sent!")
                    dismiss()
                }.onFailure { err ->
                    val msg = err.message?.substringAfter(": ")?.ifBlank { "Failed to send mail" }
                        ?: "Failed to send mail"
                    GlassToast.show(requireContext(), msg)
                }
            }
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
