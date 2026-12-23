package com.edusync.feature.student.mail

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.MailItem
import com.edusync.feature.student.common.StudentSheetHelper
import com.edusync.feature.student.databinding.BottomSheetMailDetailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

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

        binding.tvDetailSubject.text = mail.subject.ifBlank { "(No Subject)" }
        binding.tvDetailMeta.text = buildString {
            append("From: ${mail.sender.name} (${mail.sender.email})")
            append("\nTo: ${mail.recipient.name} (${mail.recipient.email})  •  ${mail.createdAt}")
        }
        binding.tvDetailBody.text = mail.body.ifBlank { "(Empty message)" }
        binding.btnDetailTrash.text = if (mail.isTrash) "Restore" else "Move to Trash"

        bindInlineClassroomInvite(mail)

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

    private fun bindInlineClassroomInvite(mail: MailItem) {
        if (mail.isSentByMe) return
        val codeMatch = CLASSROOM_CODE_REGEX.find(mail.body)
        val isInviteSubject = mail.subject.contains("Classroom Invitation", ignoreCase = true) ||
            mail.subject.contains("Classroom Invite", ignoreCase = true)
        if (!isInviteSubject && codeMatch == null) return

        val inviteCode = codeMatch?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
        binding.classroomInviteCard.visibility = View.VISIBLE

        val alreadyJoined = inviteCode.isNotBlank() &&
            ClassroomRepository.classrooms.value.any { it.code.equals(inviteCode, ignoreCase = true) }
        if (alreadyJoined) {
            binding.tvInviteInfo.text = "Classroom Code: $inviteCode"
            binding.inviteButtonsRow.visibility = View.GONE
            binding.tvInviteStatus.visibility = View.VISIBLE
            binding.tvInviteStatus.text = "✓ You have already joined this classroom"
            return
        }

        binding.tvInviteInfo.text = if (inviteCode.isNotBlank()) {
            "Code: $inviteCode  •  Accept to join directly"
        } else {
            "Accept to join this classroom directly"
        }

        val matchingPending = ClassroomRepository.pendingInvites.value.firstOrNull { inv ->
            (inviteCode.isNotBlank() && inv.classroomCode.equals(inviteCode, ignoreCase = true)) ||
                mail.subject.contains(inv.classroomName, ignoreCase = true)
        }

        binding.btnInviteDecline.visibility = if (matchingPending != null) View.VISIBLE else View.GONE

        binding.btnInviteAccept.setOnClickListener { btn ->
            Haptics.confirm(btn)
            setInviteButtonsEnabled(false, "Joining...")
            viewLifecycleOwner.lifecycleScope.launch {
                val res: Result<Unit> = if (matchingPending != null) {
                    ClassroomRepository.respondInviteRemote(matchingPending.requestId, accept = true)
                } else if (inviteCode.isNotBlank() && EduSyncApiClient.hasToken()) {
                    EduSyncApiClient.joinClassroom(inviteCode).map {
                        ClassroomRepository.syncFromBackend()
                    }
                } else if (inviteCode.isNotBlank()) {
                    val ok = ClassroomRepository.joinByCode(inviteCode)
                    if (ok) Result.success(Unit) else Result.failure(IllegalStateException("Could not join"))
                } else {
                    Result.failure(IllegalStateException("Invite code not found in mail"))
                }
                if (_binding == null || !isAdded) return@launch
                res.onSuccess {
                    binding.inviteButtonsRow.visibility = View.GONE
                    binding.tvInviteStatus.visibility = View.VISIBLE
                    binding.tvInviteStatus.text = "✓ Accepted! Classroom added to your Classrooms."
                    GlassToast.show(requireContext(), "Joined classroom!")
                }.onFailure { err ->
                    setInviteButtonsEnabled(true, "Accept & Join")
                    val msg = err.message?.substringAfter(": ")?.ifBlank { "Could not join classroom" }
                        ?: "Could not join classroom"
                    GlassToast.show(requireContext(), msg)
                }
            }
        }

        binding.btnInviteDecline.setOnClickListener { btn ->
            val pending = matchingPending ?: return@setOnClickListener
            Haptics.nav(btn, dragging = false)
            setInviteButtonsEnabled(false, "Declining...")
            viewLifecycleOwner.lifecycleScope.launch {
                val res = ClassroomRepository.respondInviteRemote(pending.requestId, accept = false)
                if (_binding == null || !isAdded) return@launch
                res.onSuccess {
                    binding.inviteButtonsRow.visibility = View.GONE
                    binding.tvInviteStatus.visibility = View.VISIBLE
                    binding.tvInviteStatus.text = "Invitation declined"
                    GlassToast.show(requireContext(), "Invitation declined")
                }.onFailure {
                    setInviteButtonsEnabled(true, "Accept & Join")
                    GlassToast.show(requireContext(), "Could not decline invitation")
                }
            }
        }
    }

    private fun setInviteButtonsEnabled(enabled: Boolean, acceptText: String) {
        if (_binding == null) return
        binding.btnInviteAccept.isEnabled = enabled
        binding.btnInviteDecline.isEnabled = enabled
        binding.btnInviteAccept.alpha = if (enabled) 1f else 0.7f
        binding.btnInviteDecline.alpha = if (enabled) 1f else 0.7f
        binding.btnInviteAccept.text = acceptText
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_MAIL_ID = "arg_mail_id"
        private val CLASSROOM_CODE_REGEX = Regex("Classroom Code:\\s*([A-Z0-9]{4,12})", RegexOption.IGNORE_CASE)

        fun newInstance(mailId: String) = MailDetailBottomSheet().apply {
            arguments = bundleOf(ARG_MAIL_ID to mailId)
        }
    }
}
