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
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.ElasticOverscrollHelper
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.AssignmentItem
import com.edusync.feature.student.databinding.FragmentPendingClassworkBinding
import com.edusync.feature.student.databinding.ItemPendingClassworkBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Lists all pending (unsubmitted) classworks across enrolled classrooms.
 * Opened from the Student Home "Notices" card using EduSync's native glass card style.
 */
class PendingClassworkFragment : Fragment() {

    private var _binding: FragmentPendingClassworkBinding? = null
    private val binding get() = _binding!!

    private data class PendingRow(
        val assignment: AssignmentItem,
        val classroomName: String
    )

    private val adapter = PendingClassworkAdapter { row ->
        val parentId = (view?.parent as? ViewGroup)?.id ?: return@PendingClassworkAdapter
        Haptics.nav(binding.root, dragging = false)
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(
                parentId,
                ClassroomDetailFragment.newInstance(row.assignment.classroomId, row.classroomName)
            )
            .addToBackStack("classroom_detail")
            .commit()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPendingClassworkBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        binding.rvPendingClasswork.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@PendingClassworkFragment.adapter
            ElasticOverscrollHelper.attach(this)
        }

        binding.emptyPendingState.configure(
            badge = "ALL CAUGHT UP",
            title = "No pending classworks",
            subtitle = "You're up to date across all enrolled classrooms.",
            actionLabel = "View Classrooms"
        ) {
            val parentId = (this.view?.parent as? ViewGroup)?.id ?: return@configure
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(parentId, ClassroomsFragment())
                .addToBackStack("classes")
                .commit()
        }

        binding.ptrPendingClasswork.setOnRefreshListener {
            refreshData(showToast = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    ClassroomRepository.assignments,
                    ClassroomRepository.classrooms
                ) { assignments, classrooms ->
                    val nameById = classrooms.associate { it.id to it.name }
                    assignments
                        .filter { it.submission == null }
                        .map { asg ->
                            PendingRow(
                                assignment = asg,
                                classroomName = nameById[asg.classroomId].orEmpty().ifBlank { "Classroom" }
                            )
                        }
                }.collect { rows ->
                    adapter.submitRows(rows)
                    binding.emptyPendingState.setEmptyVisible(rows.isEmpty())
                }
            }
        }

        refreshData(showToast = false)
    }

    private fun refreshData(showToast: Boolean) {
        if (!isAdded || _binding == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = runCatching { ClassroomRepository.syncFromBackend() }.isSuccess
            if (_binding == null || !isAdded) return@launch
            binding.ptrPendingClasswork.finishRefreshing()
            if (showToast) {
                GlassToast.show(
                    requireContext(),
                    if (ok) "Pending classworks updated" else "Could not refresh classworks"
                )
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class PendingClassworkAdapter(
        private val onClick: (PendingRow) -> Unit
    ) : RecyclerView.Adapter<PendingClassworkAdapter.Holder>() {

        private var items: List<PendingRow> = emptyList()

        class Holder(val binding: ItemPendingClassworkBinding) : RecyclerView.ViewHolder(binding.root)

        fun submitRows(rows: List<PendingRow>) {
            items = rows
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemPendingClassworkBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            ThemeManager.applyAppearanceToTree(binding.root)
            GlassRimHelper.applyToTree(binding.root)
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = items[position]
            val asg = row.assignment
            holder.binding.tvPendingClassName.text = row.classroomName
            holder.binding.tvPendingDue.text = asg.dueDate.ifBlank { "No due date" }
            holder.binding.tvPendingXp.text = "+${asg.xpReward} XP"
            holder.binding.tvPendingTitle.text = asg.title
            holder.binding.tvPendingDesc.text = asg.description.ifBlank { "Tap to open classroom and submit." }
            holder.binding.root.setOnClickListener { onClick(row) }
        }
    }
}
