package com.edusync.feature.student.mail

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.MailSwipeTouchHelper
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.MailFolder
import com.edusync.feature.student.databinding.FragmentMailBinding
import kotlinx.coroutines.launch

class MailFragment : Fragment() {

    private var _binding: FragmentMailBinding? = null
    private val binding get() = _binding!!

    private var activeFolder = MailFolder.INBOX
    private var searchQuery = ""

    private val adapter = MailAdapter(
        onClick = { mail ->
            MailAndNotifRepository.markRead(mail.id)
            MailDetailBottomSheet.newInstance(mail.id).show(parentFragmentManager, "mail_detail")
        },
        onToggleStar = { mail ->
            MailAndNotifRepository.toggleStar(mail.id)
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (116 * density).toInt()
        )

        binding.rvMails.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@MailFragment.adapter
        }
        MailSwipeTouchHelper.attach(
            recyclerView = binding.rvMails,
            onSwipeRightStar = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                MailAndNotifRepository.toggleStar(item.id)
                GlassToast.show(requireContext(), if (item.isStarred) "Removed star" else "Starred ★")
            },
            onSwipeLeftArchive = { pos ->
                val item = adapter.getItemAt(pos) ?: return@attach
                MailAndNotifRepository.toggleTrash(item.id)
                GlassToast.show(requireContext(), if (item.isTrash) "Restored to Inbox" else "Archived / Moved to Trash")
            }
        )

        binding.emptyMailState.configure(
            badge = "CAMPUS MAIL",
            title = "No messages here",
            subtitle = "Try another folder, clear your search, or compose a new campus message.",
            actionLabel = "+ Compose"
        ) {
            ComposeMailBottomSheet.newInstance().show(parentFragmentManager, "compose_mail")
        }

        binding.ptrMail.setOnRefreshListener {
            refreshList()
            binding.ptrMail.postDelayed({
                if (_binding != null) {
                    binding.ptrMail.finishRefreshing()
                    GlassToast.show(requireContext(), "Inbox synced")
                }
            }, 380L)
        }

        binding.btnComposeMail.setOnClickListener {
            ComposeMailBottomSheet.newInstance().show(parentFragmentManager, "compose_mail")
        }

        binding.tabInbox.setOnClickListener { selectFolder(MailFolder.INBOX) }
        binding.tabSent.setOnClickListener { selectFolder(MailFolder.SENT) }
        binding.tabStarred.setOnClickListener { selectFolder(MailFolder.STARRED) }
        binding.tabTrash.setOnClickListener { selectFolder(MailFolder.TRASH) }

        binding.etSearchMail.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                refreshList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                MailAndNotifRepository.mails.collect { refreshList() }
            }
        }
    }

    private fun selectFolder(folder: MailFolder) {
        activeFolder = folder
        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabInbox to MailFolder.INBOX,
            binding.tabSent to MailFolder.SENT,
            binding.tabStarred to MailFolder.STARRED,
            binding.tabTrash to MailFolder.TRASH
        ).forEach { (tabView, f) ->
            val selected = f == folder
            tabView.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            tabView.setTextColor(if (selected) onInverse else onSurface)
        }
        refreshList()
    }

    private fun refreshList() {
        val items = MailAndNotifRepository.mailsInFolder(activeFolder, searchQuery)
        adapter.submitList(items)
        binding.emptyMailState.setEmptyVisible(items.isEmpty())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
