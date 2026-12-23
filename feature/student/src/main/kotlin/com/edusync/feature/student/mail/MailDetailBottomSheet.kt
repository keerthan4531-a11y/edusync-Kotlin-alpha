package com.edusync.feature.student.mail

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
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

        // 1. Heading only on top
        binding.tvDetailSubject.text = mail.subject.ifBlank { "(No Subject)" }

        // 2. Simple sender avatar + name + date/time
        binding.tvDetailAvatar.text = initialsFor(mail.sender.name)
        binding.tvDetailSenderName.text = mail.sender.name.ifBlank { "EduSync User" }
        binding.tvDetailTime.text = mail.createdAt

        // 3. Formatted mail content inside the unified box
        binding.tvDetailBody.text = mail.body.ifBlank { "(Empty message)" }

        val maxBodyPx = (resources.displayMetrics.heightPixels * 0.40f).toInt()
        binding.scrollDetailBody.post {
            val b = _binding ?: return@post
            if (b.scrollDetailBody.height > maxBodyPx) {
                b.scrollDetailBody.layoutParams = b.scrollDetailBody.layoutParams.apply {
                    height = maxBodyPx
                }
            }
        }

        // 4. Contextual action button at bottom-right inside the same content box (only when genuinely needed)
        bindInlineClassroomInvite(mail)

        // 6. Reply option only below the content box
        binding.btnDetailReply.setOnClickListener {
            Haptics.confirm(it)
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

        // Exclude status/outcome notices such as "Classroom Invite accepted" or "declined"
        val combinedLower = "${mail.subject} ${mail.body}".lowercase()
        val isOutcomeNotice = OUTCOME_KEYWORDS.any { combinedLower.contains(it) }
        if (isOutcomeNotice) return

        val codeMatch = CLASSROOM_CODE_REGEX.find(mail.body)
        val inviteCode = codeMatch?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
        val isRealInvite = mail.subject.contains("Classroom Invitation", ignoreCase = true) ||
            mail.body.contains("invited you to join", ignoreCase = true)

        val matchingPending = ClassroomRepository.pendingInvites.value.firstOrNull { inv ->
            (inviteCode.isNotBlank() && inv.classroomCode.equals(inviteCode, ignoreCase = true)) ||
                (isRealInvite && mail.subject.contains(inv.classroomName, ignoreCase = true))
        }

        if (!isRealInvite && matchingPending == null) return

        binding.inviteActionSection.visibility = View.VISIBLE

        val alreadyJoined = inviteCode.isNotBlank() &&
            ClassroomRepository.classrooms.value.any { it.code.equals(inviteCode, ignoreCase = true) }
        if (alreadyJoined) {
            binding.inviteButtonsRow.visibility = View.GONE
            binding.tvInviteStatus.visibility = View.VISIBLE
            binding.tvInviteStatus.setTextColor(ContextCompat.getColor(requireContext(), DesignR.color.status_success))
            binding.tvInviteStatus.text = "✓ Joined"
            return
        }

        binding.inviteButtonsRow.visibility = View.VISIBLE
        binding.tvInviteStatus.visibility = View.GONE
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
                    binding.tvInviteStatus.setTextColor(ContextCompat.getColor(requireContext(), DesignR.color.status_success))
                    binding.tvInviteStatus.text = "✓ Joined"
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
                    binding.tvInviteStatus.setTextColor(
                        ContextCompat.getColor(requireContext(), DesignR.color.mobile_color_on_surface_secondary)
                    )
                    binding.tvInviteStatus.text = "Declined"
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

    private fun initialsFor(name: String): String {
        val parts = name
            .replace(Regex("^(dr|prof|mr|mrs|ms)\\.?\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ES"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_MAIL_ID = "arg_mail_id"
        private val CLASSROOM_CODE_REGEX = Regex("Classroom Code:\\s*([A-Z0-9]{4,12})", RegexOption.IGNORE_CASE)
        private val OUTCOME_KEYWORDS = listOf(
            "invite accepted",
            "invitation accepted",
            "accepted your invitation",
            "invite declined",
            "invitation declined",
            "declined your invitation",
            "invite rejected",
            "invitation rejected"
        )

        fun newInstance(mailId: String) = MailDetailBottomSheet().apply {
            arguments = bundleOf(ARG_MAIL_ID to mailId)
        }
    }
}
