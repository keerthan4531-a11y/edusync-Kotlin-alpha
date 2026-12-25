package com.edusync.feature.student.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.SectionStyleUnifier
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LeaderboardEntry
import com.edusync.feature.student.databinding.BottomSheetHomeCommunityBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * Clean tap-through Liquid Glass modal hosting the full Badges showcase, Personal Rank Strip,
 * Top-3 Podium, and College Leaderboard — keeping Student Home spacious and editorial with
 * zero feature loss.
 */
class HomeCommunityBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetHomeCommunityBinding? = null
    private val binding get() = _binding!!

    private val badgesAdapter = BadgesAdapter()
    private val leaderboardAdapter = LeaderboardAdapter()
    private var sortByXpDesc = true
    private var latestLeaderboard: List<LeaderboardEntry> = emptyList()

    override fun onStart() {
        super.onStart()
        val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.setBackgroundResource(android.R.color.transparent)
        if (sheet != null) {
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetHomeCommunityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            if (_binding == null || !isAdded) return@post
            ThemeManager.applyAppearanceToTree(view)
            GlassRimHelper.applyToTree(view)
            SectionStyleUnifier.unifyScrollSurfaces(view)
        }

        val cb = binding.communitySection

        binding.btnCloseCommunitySheet.setOnClickListener {
            Haptics.nav(it, dragging = false)
            dismiss()
        }
        PageMotionBlueprint.attachTactileScalePress(binding.btnCloseCommunitySheet)

        cb.rvBadges.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = badgesAdapter
        }

        cb.rvLeaderboard.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = leaderboardAdapter
        }

        cb.btnSortLeaderboard.setOnClickListener {
            Haptics.nav(it, dragging = false)
            sortByXpDesc = !sortByXpDesc
            cb.btnSortLeaderboard.text = if (sortByXpDesc) "Sort: XP" else "Sort: Level"
            renderLeaderboard(latestLeaderboard)
        }
        PageMotionBlueprint.attachTactileScalePress(cb.btnSortLeaderboard)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    StudentRepository.badges.collect { list ->
                        badgesAdapter.submitList(list)
                    }
                }
                launch {
                    StudentRepository.leaderboard.collect { list ->
                        latestLeaderboard = list
                        renderLeaderboard(list)
                    }
                }
                launch {
                    SessionRepository.session.collect {
                        if (latestLeaderboard.isNotEmpty()) {
                            renderLeaderboard(latestLeaderboard)
                        }
                    }
                }
            }
        }
    }

    private fun renderLeaderboard(list: List<LeaderboardEntry>) {
        val b = _binding ?: return
        val cb = b.communitySection
        val currentSession = SessionRepository.session.value
        val syncedList = if (currentSession != null) {
            list.map { entry ->
                if (entry.id == currentSession.id) {
                    val liveLevel = SessionRepository.levelForXp(currentSession.xp)
                    entry.copy(name = currentSession.name, xp = currentSession.xp, level = liveLevel)
                } else {
                    entry
                }
            }
        } else {
            list
        }

        val sorted = if (sortByXpDesc) {
            syncedList.sortedByDescending { it.xp }
        } else {
            syncedList.sortedByDescending { it.level }
        }.mapIndexed { idx, entry -> entry.copy(rank = idx + 1) }

        val nf = NumberFormat.getInstance()

        val myId = currentSession?.id ?: "stu-1"
        val myEntry = sorted.find { it.id == myId }
        if (myEntry != null) {
            cb.myRankStripCard.visibility = View.VISIBLE
            cb.tvMyRankBadge.text = "#${myEntry.rank}"
            cb.tvMyRankTitle.text = "Your Rank: #${myEntry.rank}"
            cb.tvMyRankDelta.text = when {
                myEntry.rank == 1 -> "Leading #1 🏆"
                myEntry.rank <= 3 -> {
                    val above = sorted[myEntry.rank - 2]
                    val gap = (above.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to #${myEntry.rank - 1}"
                }
                sorted.size >= 3 -> {
                    val third = sorted[2]
                    val gap = (third.xp - myEntry.xp + 1).coerceAtLeast(1)
                    "${nf.format(gap)} XP to Top 3"
                }
                else -> "${nf.format(myEntry.xp)} XP"
            }
        } else {
            cb.myRankStripCard.visibility = View.GONE
        }

        if (sorted.size >= 3) {
            cb.podiumCard.visibility = View.VISIBLE
            val first = sorted[0]
            val second = sorted[1]
            val third = sorted[2]

            cb.tvPodium1Avatar.text = first.name.firstOrNull()?.uppercase() ?: "1"
            cb.tvPodium1Name.text = first.name.substringBefore(" ")
            cb.tvPodium1Xp.text = "${nf.format(first.xp)} XP"
            cb.tvPodium1Meta.text = "${shortDept(first.department)} • Lv ${first.level}"

            cb.tvPodium2Avatar.text = second.name.firstOrNull()?.uppercase() ?: "2"
            cb.tvPodium2Name.text = second.name.substringBefore(" ")
            cb.tvPodium2Xp.text = "${nf.format(second.xp)} XP"
            cb.tvPodium2Meta.text = "${shortDept(second.department)} • Lv ${second.level}"

            cb.tvPodium3Avatar.text = third.name.firstOrNull()?.uppercase() ?: "3"
            cb.tvPodium3Name.text = third.name.substringBefore(" ")
            cb.tvPodium3Xp.text = "${nf.format(third.xp)} XP"
            cb.tvPodium3Meta.text = "${shortDept(third.department)} • Lv ${third.level}"

            val rest = sorted.drop(3)
            cb.leaderboardListCard.visibility = if (rest.isNotEmpty()) View.VISIBLE else View.GONE
            leaderboardAdapter.submitList(rest)
        } else {
            cb.podiumCard.visibility = View.GONE
            cb.leaderboardListCard.visibility = if (sorted.isNotEmpty()) View.VISIBLE else View.GONE
            leaderboardAdapter.submitList(sorted)
        }
    }

    private fun shortDept(raw: String): String {
        val clean = raw.trim()
        val lower = clean.lowercase()
        return when {
            lower.contains("computer science") || lower == "cse" -> "CSE"
            lower.contains("information tech") || lower == "it" -> "IT"
            lower.contains("data science") || lower.contains("ai&ds") || lower.contains("ai & ds") -> "AI&DS"
            lower.contains("artificial intelligence") || lower.contains("aiml") -> "AI&ML"
            lower.contains("electronics") && lower.contains("comm") -> "ECE"
            lower.contains("electrical") -> "EEE"
            lower.contains("mechanical") -> "MECH"
            lower.contains("civil") -> "CIVIL"
            lower.contains("cyber") -> "CYBER"
            clean.length <= 7 -> clean.uppercase()
            else -> clean.split(" ", "&", "-", "/")
                .filter { it.isNotBlank() && it.lowercase() !in setOf("and", "of", "in", "engineering") }
                .take(4)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { clean.take(6).uppercase() }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
