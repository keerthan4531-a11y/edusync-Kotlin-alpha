package com.edusync.feature.stage3.teams

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.DiscoverTeamItem
import com.edusync.core.model.ProjectItem
import com.edusync.feature.stage3.R
import com.edusync.feature.stage3.chat.TeamChatFragment
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentTeamsBinding
import com.edusync.feature.stage3.databinding.ItemSquadCardBinding
import com.edusync.feature.stage3.projects.NewProjectBottomSheet
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 "Squads" screen (renamed from "Teams").
 *
 * - Single clean top bar (`< Squads` + dynamic `tvSquadsCountPill` only when real squads > 0).
 * - Removed redundant `SQUAD ROSTER`, `Collaborative Teams`, and 2-line subtitle.
 * - Fixed huge vertical blank gap below `ACTIVE SQUADS` (top-aligned directly `10dp` below label).
 * - Honest Invite card: matches real local `Stage3Repository.addTeamMember(firstProj.id, name)` handler;
 *   disabled/dimmed secondary `#38BDF8` pill + honest caption when 0 squads exist, inline empty-input validation.
 * - Strictly mutually exclusive `Loading | Error | Empty | Success` states with zero fake squads/members.
 * - Zero unwanted dots (`●`, `•`, `·`, `...`) or trailing periods (`.`).
 */
class TeamsFragment : Fragment() {

    private var _binding: FragmentTeamsBinding? = null
    private val binding get() = _binding!!

    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var savedScrollY: Int = 0
    private var inviteWatcher: TextWatcher? = null
    private var hasAnimatedOnce: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTeamsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackTeams,
            minTopDp = 104,
            minBottomDp = 148
        )

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val firstProj = Stage3Repository.projects.value.firstOrNull()
                if (firstProj != null && !s.isNullOrBlank()) {
                    setInviteHelper("Adds directly to ${cleanDots(firstProj.teamName)}", isError = false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        inviteWatcher = watcher
        binding.etInviteMember.addTextChangedListener(watcher)

        binding.btnInviteMember.setOnClickListener {
            val firstProj = Stage3Repository.projects.value.firstOrNull()
            if (firstProj == null) {
                setInviteHelper("Create a project first to invite teammates", isError = false)
                return@setOnClickListener
            }
            val name = binding.etInviteMember.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                setInviteHelper("Enter a teammate name", isError = true)
                return@setOnClickListener
            }
            Haptics.nav(it, dragging = false)
            Stage3Repository.addTeamMember(firstProj.id, name)
            binding.etInviteMember.text?.clear()
            setInviteHelper("Adds directly to ${cleanDots(firstProj.teamName)}", isError = false)
            GlassToast.show(requireContext(), "Added $name to ${firstProj.teamName}")
        }

        binding.btnEmptyCreateSquadProject.setOnClickListener {
            Haptics.nav(it, dragging = false)
            NewProjectBottomSheet.newInstance().show(parentFragmentManager, "new_project_from_squads")
        }

        binding.btnRetryTeams.setOnClickListener { syncSquads(showSkeleton = true) }

        binding.ptrTeams.setOnRefreshListener {
            val empty = Stage3Repository.projects.value.isEmpty() && Stage3Repository.discoverTeams.value.isEmpty()
            syncSquads(showSkeleton = empty, finishPtr = true)
        }

        val initProjs = Stage3Repository.projects.value
        val initDiscover = Stage3Repository.discoverTeams.value
        if (initProjs.isNotEmpty() || initDiscover.isNotEmpty()) {
            renderState(initProjs, initDiscover, animateCards = !hasAnimatedOnce)
            hasAnimatedOnce = true
            syncSquads(showSkeleton = false)
        } else {
            syncSquads(showSkeleton = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage3Repository.projects,
                    Stage3Repository.discoverTeams
                ) { projs, discover -> projs to discover }.collect { (projs, discover) ->
                    if (_binding == null) return@collect
                    if (!isColdLoading || projs.isNotEmpty() || discover.isNotEmpty()) {
                        renderState(projs, discover, animateCards = false)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollSquads?.post { _binding?.scrollSquads?.scrollTo(0, restoreY) }
        }
    }

    private fun syncSquads(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            renderState(
                Stage3Repository.projects.value,
                Stage3Repository.discoverTeams.value,
                animateCards = false
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage3Repository.syncFromBackendResult()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrTeams.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                renderState(list, Stage3Repository.discoverTeams.value, animateCards = false)
            }.onFailure {
                val empty = Stage3Repository.projects.value.isEmpty() && Stage3Repository.discoverTeams.value.isEmpty()
                hasColdError = empty
                renderState(
                    Stage3Repository.projects.value,
                    Stage3Repository.discoverTeams.value,
                    animateCards = false
                )
            }
        }
    }

    private fun renderState(
        projs: List<ProjectItem>,
        discover: List<DiscoverTeamItem>,
        animateCards: Boolean
    ) {
        val b = _binding ?: return
        val hasAny = projs.isNotEmpty() || discover.isNotEmpty()
        val activeCount = projs.size + discover.count { it.joined }

        // Dynamic top-bar count pill (only when real active squads > 0)
        if (isColdLoading || activeCount <= 0) {
            b.tvSquadsCountPill.visibility = View.GONE
        } else {
            b.tvSquadsCountPill.text = "$activeCount active"
            b.tvSquadsCountPill.visibility = View.VISIBLE
        }

        // Update Invite Card state honestly based on whether a target project/squad exists
        val firstProj = projs.firstOrNull()
        if (firstProj == null) {
            b.tvInviteLabel.text = "INVITE TEAMMATE"
            b.etInviteMember.isEnabled = false
            b.etInviteMember.alpha = 0.55f
            b.btnInviteMember.alpha = 0.55f
            setInviteHelper("Create a project first to invite teammates", isError = false)
        } else {
            b.tvInviteLabel.text = "INVITE TO SQUAD"
            b.etInviteMember.isEnabled = true
            b.etInviteMember.alpha = 1f
            b.btnInviteMember.alpha = 1f
            if (b.etInviteMember.text.isNullOrBlank()) {
                setInviteHelper("Adds directly to ${cleanDots(firstProj.teamName)}", isError = false)
            }
        }

        val showLoading = isColdLoading && !hasAny
        val showError = !showLoading && hasColdError && !hasAny
        val showEmpty = !showLoading && !showError && !hasAny
        val showList = !showLoading && !showError && hasAny

        b.teamsSkeletonOverlay.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.teamsErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.teamsEmptyCard.visibility = if (showEmpty) View.VISIBLE else View.GONE
        b.teamsContainer.visibility = if (showList) View.VISIBLE else View.GONE

        if (!showList) return

        val container = b.teamsContainer
        Stage3MotionHelper.cancelContainerAnimations(container)
        container.removeAllViews()

        val ctx = requireContext()
        val inflater = LayoutInflater.from(ctx)
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)

        projs.forEach { proj ->
            val card = ItemSquadCardBinding.inflate(inflater, container, false)
            val memberCount = proj.members.size
            val isSubmitted = proj.status.uppercase().startsWith("SUBMITTED") || proj.status.uppercase().startsWith("VERIFIED")
            val isVerified = proj.status.uppercase().startsWith("VERIFIED")

            card.tvSquadName.text = cleanDots(proj.teamName)
            card.tvSquadMemberCount.text = when (memberCount) {
                0 -> "No members"
                1 -> "1 member"
                else -> "$memberCount members"
            }

            card.tvSquadProjectPill.text = cleanDots(proj.name)
            card.tvSquadStatusPill.text = when {
                isVerified -> "Verified"
                isSubmitted -> "Submitted"
                else -> "Active"
            }
            if (isSubmitted) {
                card.tvSquadStatusPill.setBackgroundResource(R.drawable.bg_brief_pill_verified)
                card.tvSquadStatusPill.setTextColor(Color.parseColor("#22C55E"))
            } else {
                card.tvSquadStatusPill.setBackgroundResource(R.drawable.bg_brief_pill_domain)
                card.tvSquadStatusPill.setTextColor(Color.parseColor("#CBD5E1"))
            }

            card.tvSquadMembersSummary.text = if (proj.members.isEmpty()) {
                "No teammates added yet"
            } else {
                proj.members.joinToString(", ") { cleanDots(it.name) }
            }

            card.tvSquadOpenChat.setOnClickListener {
                Haptics.nav(it, dragging = false)
                savedScrollY = _binding?.scrollSquads?.scrollY ?: savedScrollY
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, TeamChatFragment())
                    .addToBackStack(TeamChatFragment::class.java.simpleName)
                    .commit()
            }
            container.addView(card.root)
        }

        if (discover.isNotEmpty()) {
            container.addView(TextView(ctx).apply {
                text = "OPEN SQUADS"
                textSize = 11.5f
                letterSpacing = 0.07f
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding((2 * density).toInt(), (8 * density).toInt(), 0, (10 * density).toInt())
            })
        }

        discover.forEach { team ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_brief_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (12 * density).toInt()
                }
            }
            col.addView(TextView(ctx).apply {
                text = cleanDots(team.name)
                textSize = 15.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            val memberLabel = if (team.memberCount == 1) "1 member" else "${team.memberCount} members"
            col.addView(TextView(ctx).apply {
                text = "${cleanDots(team.projectTitle)}  |  $memberLabel"
                textSize = 12.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = bodyFont ?: Typeface.DEFAULT
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            val btnJoin = TextView(ctx).apply {
                text = if (team.joined) "Joined" else "Join"
                textSize = 13f
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (team.joined) Color.parseColor("#CBD5E1") else Color.parseColor("#090D16"))
                setBackgroundResource(
                    if (team.joined) R.drawable.bg_brief_chip_unselected
                    else R.drawable.bg_brief_cta_white
                )
                setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (38 * density).toInt()
                )
                isClickable = !team.joined
                isFocusable = !team.joined
                setOnClickListener {
                    if (!team.joined) {
                        Haptics.nav(this, dragging = false)
                        Stage3Repository.joinDiscoverTeam(team.id)
                        GlassToast.show(ctx, "Joined ${team.name}")
                    }
                }
            }
            card.addView(col)
            card.addView(btnJoin)
            container.addView(card)
        }

        if (animateCards) {
            Stage3MotionHelper.animateCardsStaggered(container)
        }
    }

    private fun setInviteHelper(message: String, isError: Boolean) {
        val b = _binding ?: return
        b.tvInviteHelper.text = message
        b.tvInviteHelper.setTextColor(
            if (isError) Color.parseColor("#F59E0B") else Color.parseColor("#94A3B8")
        )
        b.tvInviteHelper.visibility = View.VISIBLE
    }

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollSquads?.scrollY ?: savedScrollY
        inviteWatcher?.let { _binding?.etInviteMember?.removeTextChangedListener(it) }
        inviteWatcher = null
        Stage3MotionHelper.cancelContainerAnimations(_binding?.teamsContainer)
        super.onDestroyView()
        _binding = null
    }
}
