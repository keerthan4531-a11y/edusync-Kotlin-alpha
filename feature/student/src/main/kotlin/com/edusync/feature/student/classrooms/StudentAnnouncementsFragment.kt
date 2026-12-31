package com.edusync.feature.student.classrooms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.ElasticOverscrollHelper
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AnnouncementItem
import com.edusync.feature.student.databinding.FragmentStudentAnnouncementsBinding
import com.edusync.feature.student.databinding.ItemStudentAnnouncementBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Aggregated reverse-chronological feed of Classroom Stream announcements
 * across all classrooms the student is enrolled in.
 *
 * Uses strictly mutually exclusive Loading | Empty | Error | Success states,
 * marks announcements read when opened/viewed, and navigates directly to the
 * classroom's Stream tab.
 */
class StudentAnnouncementsFragment : Fragment() {

    private var _binding: FragmentStudentAnnouncementsBinding? = null
    private val binding get() = _binding!!

    private var isColdLoading = false
    private var hasColdError = false

    private data class AnnouncementRow(
        val item: AnnouncementItem,
        val classroomLabel: String,
        val classroomName: String,
        val isUnread: Boolean
    )

    private val adapter = AnnouncementsFeedAdapter { row ->
        ClassroomRepository.markAnnouncementRead(row.item.id)
        val parentId = (view?.parent as? ViewGroup)?.id ?: return@AnnouncementsFeedAdapter
        Haptics.nav(binding.root, dragging = false)
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(
                parentId,
                ClassroomDetailFragment.newInstance(row.item.classroomId, row.classroomName)
            )
            .addToBackStack("classroom_detail")
            .commit()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStudentAnnouncementsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (0 * density).toInt()
        )
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.rvAnnouncements,
            minTopPad = 0,
            minBottomPad = (132 * density).toInt()
        )

        binding.rvAnnouncements.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@StudentAnnouncementsFragment.adapter
            ElasticOverscrollHelper.attach(this)
        }

        binding.emptyAnnouncementsState.configure(
            badge = "",
            title = "No announcements yet",
            subtitle = "Stream posts from your enrolled classrooms will appear here."
        )

        binding.btnRetryAnnouncements.setOnClickListener {
            refreshAnnouncements(showSkeleton = true, showToast = false)
        }
        binding.ptrAnnouncements.setOnRefreshListener {
            refreshAnnouncements(showSkeleton = false, showToast = true)
        }

        val cached = ClassroomRepository.announcements.value
        if (cached.isEmpty()) {
            refreshAnnouncements(showSkeleton = true, showToast = false)
        } else {
            refreshAnnouncements(showSkeleton = false, showToast = false)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    ClassroomRepository.announcements,
                    ClassroomRepository.classrooms,
                    ClassroomRepository.seenAnnouncementIds
                ) { anns, rooms, seen ->
                    val roomById = rooms.associateBy { it.id }
                    anns.map { a ->
                        val room = roomById[a.classroomId]
                        AnnouncementRow(
                            item = a,
                            classroomLabel = room?.code?.ifBlank { room.name } ?: room?.name ?: "Classroom",
                            classroomName = room?.name ?: "Classroom",
                            isUnread = a.id !in seen
                        )
                    }
                }.collect { rows ->
                    if (_binding == null) return@collect
                    adapter.submitRows(rows)
                    applyExclusiveState(rows.isEmpty())
                }
            }
        }
    }

    private fun refreshAnnouncements(showSkeleton: Boolean, showToast: Boolean) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            applyExclusiveState(isEmpty = true)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = ClassroomRepository.refreshAnnouncements()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            binding.ptrAnnouncements.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                applyExclusiveState(list.isEmpty())
                if (showToast) {
                    GlassToast.show(requireContext(), "Announcements updated")
                }
            }.onFailure {
                hasColdError = ClassroomRepository.announcements.value.isEmpty()
                applyExclusiveState(ClassroomRepository.announcements.value.isEmpty())
            }
        }
    }

    private fun applyExclusiveState(isEmpty: Boolean) {
        val b = _binding ?: return
        when {
            isColdLoading && isEmpty -> {
                b.announcementsSkeleton.root.visibility = View.VISIBLE
                b.rvAnnouncements.visibility = View.GONE
                b.announcementsStateOverlay.visibility = View.GONE
                b.emptyAnnouncementsState.visibility = View.GONE
                b.errorAnnouncementsCard.visibility = View.GONE
            }
            hasColdError && isEmpty -> {
                b.announcementsSkeleton.root.visibility = View.GONE
                b.rvAnnouncements.visibility = View.GONE
                b.announcementsStateOverlay.visibility = View.VISIBLE
                b.emptyAnnouncementsState.visibility = View.GONE
                b.errorAnnouncementsCard.visibility = View.VISIBLE
            }
            isEmpty -> {
                b.announcementsSkeleton.root.visibility = View.GONE
                b.rvAnnouncements.visibility = View.GONE
                b.announcementsStateOverlay.visibility = View.VISIBLE
                b.emptyAnnouncementsState.visibility = View.VISIBLE
                b.errorAnnouncementsCard.visibility = View.GONE
            }
            else -> {
                b.announcementsSkeleton.root.visibility = View.GONE
                b.rvAnnouncements.visibility = View.VISIBLE
                b.announcementsStateOverlay.visibility = View.GONE
                b.emptyAnnouncementsState.visibility = View.GONE
                b.errorAnnouncementsCard.visibility = View.GONE
            }
        }
    }

    override fun onDestroyView() {
        // Mark visible feed items seen when leaving so Home's unread badge updates smoothly
        val ids = ClassroomRepository.announcements.value.map { it.id }
        if (ids.isNotEmpty()) {
            ClassroomRepository.markAllAnnouncementsRead(ids)
        }
        super.onDestroyView()
        _binding = null
    }

    private class AnnouncementsFeedAdapter(
        private val onClick: (AnnouncementRow) -> Unit
    ) : RecyclerView.Adapter<AnnouncementsFeedAdapter.VH>() {

        private val items = mutableListOf<AnnouncementRow>()

        init {
            setHasStableIds(true)
        }

        fun submitRows(next: List<AnnouncementRow>) {
            items.clear()
            items.addAll(next)
            notifyDataSetChanged()
        }

        override fun getItemId(position: Int): Long = items[position].item.id.hashCode().toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemStudentAnnouncementBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(binding)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(items[position], onClick)
        }

        override fun getItemCount(): Int = items.size

        class VH(private val b: ItemStudentAnnouncementBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(row: AnnouncementRow, onClick: (AnnouncementRow) -> Unit) {
                val a = row.item
                b.tvAnnClassroomPill.text = row.classroomLabel
                b.dotAnnUnread.visibility = if (row.isUnread) View.VISIBLE else View.GONE
                b.tvAnnTimestamp.text = a.createdAt.ifBlank { "Recent" }

                val author = a.authorName.ifBlank { "Faculty" }
                b.tvAnnAuthorName.text = author
                val initials = author
                    .replace(Regex("^(Dr\\.|Prof\\.|Mr\\.|Ms\\.|Mrs\\.)\\s*", RegexOption.IGNORE_CASE), "")
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { "F" }
                b.tvAnnAuthorAvatar.text = initials

                b.tvAnnBody.text = a.content

                if (a.attachmentTag.isNotBlank()) {
                    b.tvAnnAttachment.visibility = View.VISIBLE
                    b.tvAnnAttachment.text = a.attachmentTag
                } else {
                    b.tvAnnAttachment.visibility = View.GONE
                }

                b.announcementCardRoot.setOnClickListener { onClick(row) }
            }
        }
    }
}
