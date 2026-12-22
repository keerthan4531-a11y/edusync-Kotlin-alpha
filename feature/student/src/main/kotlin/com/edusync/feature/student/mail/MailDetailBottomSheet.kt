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
import com.edusync.feature.student.databinding.BottomSheetMailDetailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class MailDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetMailDetailBinding? = null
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
        _binding = BottomSheetMailDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StudentSheetHelper.styleSheetRoot(view) { _binding != null && isAdded }
        val mailId = arguments?.getString(ARG_MAIL_ID).orEmpty()
        val mail = MailAndNotifRepository.mails.value.find { it.id == mailId } ?: run {
            dismissAllowingStateLoss()
            return
        }

        binding.tvDetailSubject.text = mail.subject
        binding.tvDetailMeta.text = "From: ${mail.sender.name} (${mail.sender.email}) • ${mail.createdAt}"
        binding.tvDetailBody.text = mail.body
        binding.btnDetailTrash.text = if (mail.isTrash) "Restore" else "Move to Trash"

        binding.btnDetailTrash.setOnClickListener { btn ->
            if (!btn.isEnabled) return@setOnClickListener
            btn.isEnabled = false
            btn.alpha = 0.7f
            binding.btnDetailTrash.text = "Updating..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = MailAndNotifRepository.toggleTrashRemote(mail.id)
                if (_binding == null || !isAdded) return@launch
                btn.isEnabled = true
                btn.alpha = 1f
                res.onSuccess { isTrashedNow ->
                    GlassToast.show(requireContext(), if (isTrashedNow) "Moved to Trash" else "Restored")
                    dismiss()
                }.onFailure {
                    binding.btnDetailTrash.text = if (mail.isTrash) "Restore" else "Move to Trash"
                    GlassToast.show(requireContext(), "Could not update message")
                }
            }
        }

        binding.btnDetailReply.setOnClickListener {
            val fm = parentFragmentManager
            val replySubject = if (mail.subject.startsWith("Re:", ignoreCase = true)) {
                mail.subject
            } else {
                "Re: ${mail.subject}"
            }
            val replyTarget = if (mail.isSentByMe) mail.recipient.email else mail.sender.email
            dismiss()
            ComposeMailBottomSheet.newInstance(
                to = replyTarget,
                subject = replySubject
            ).show(fm, "compose_reply")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_MAIL_ID = "arg_mail_id"
        fun newInstance(mailId: String) = MailDetailBottomSheet().apply {
            arguments = bundleOf(ARG_MAIL_ID to mailId)
        }
    }
}
