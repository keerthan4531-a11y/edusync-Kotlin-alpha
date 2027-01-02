package com.edusync.feature.stage4.leaderboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.StudentRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.LeaderboardEntry
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.aptitude.AptitudeTestsFragment
import com.edusync.feature.stage4.databinding.FragmentHiringBoardBinding
import com.edusync.feature.stage4.interview.MockInterviewFragment
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/**
 * Dedicated polished Stage 4 "Hiring Board" screen backed by `GET /api/leaderboard`.
 *
 * - Replaces legacy shared `fragment_stage4_list.xml` (removing duplicate `Hiring Leaderboard`
 *   heading, yellow `STAGE 4 • PLACEMENT HUB`, copy-pasted `Curated opportunities & verified insights`,
 *   yellow `Live Feed` pill, giant blank void, and fake `Stage4Repository.hiringLeaderboard` personas).
 * - Top bar shows `< | Hiring Board | #{myRank}` (cyan) or `{count} ranked` (slate), hidden when empty/loading.
 * - Dynamic department filter chips shown ONLY when real entries > 0 & multiple departments exist.
 * - Mutually exclusive `Loading | Error | Empty (+ BOOST YOUR RANK) | Success (Podium + Your Standing + List)`.
 * - Untinted transparent `ic_stage4_3d_hiring_board`, `ic_stage4_3d_mock_interview`, `ic_stage4_3d_aptitude_tests`.
 */
class HiringLeaderboardFragment : Fragment() {

    private var _binding: FragmentHiringBoardBinding? = null
    private val binding get() = _binding!!

    private var entries: List<LeaderboardEntry> = emptyList()
    private var selectedDept: String = FILTER_ALL
    private var isColdLoading: Boolean = false
    private var hasColdError: Boolean = false
    private var errorMessage: String = ""
    private var savedScrollY: Int = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHiringBoardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackHiringBoard,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollHiringBoard) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, minBottomPx + navBottom)
            insets
        }

        binding.btnRefreshHiringEmpty.setOnClickListener { fetchRankings(showSkeleton = true) }
        binding.btnRetryHiring.setOnClickListener { fetchRankings(showSkeleton = true) }
        binding.tileBoostMockInterview.setOnClickListener { openRoute(MockInterviewFragment()) }
        binding.tileBoostAptitude.setOnClickListener { openRoute(AptitudeTestsFragment()) }
        binding.ptrHiringBoard.setOnRefreshListener {
            fetchRankings(showSkeleton = entries.isEmpty(), finishPtr = true)
        }

        if (EduSyncApiClient.hasToken()) {
            val cached = StudentRepository.leaderboard.value
            if (cached.isNotEmpty()) {
                entries = cached
                renderState()
                fetchRankings(showSkeleton = false)
            } else {
                fetchRankings(showSkeleton = true)
            }

            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    StudentRepository.leaderboard.collect { list ->
                        if (_binding == null || list.isEmpty()) return@collect
                        if (!isColdLoading) {
                            entries = list
                            renderState()
                        }
                    }
                }
            }
        } else {
            // Do NOT show fake hardcoded mock students when unauthenticated
            entries = emptyList()
            isColdLoading = false
            hasColdError = false
            renderState()
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollHiringBoard?.post { _binding?.scrollHiringBoard?.scrollTo(0, restoreY) }
        }
    }

    private fun fetchRankings(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (!EduSyncApiClient.hasToken()) {
            isColdLoading = false
            hasColdError = false
            if (finishPtr) binding.ptrHiringBoard.finishRefreshing()
            renderState()
            return
        }
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            errorMessage = ""
            renderState()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = EduSyncApiClient.fetchLeaderboard(limit = 50)
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrHiringBoard.finishRefreshing()
            res.onSuccess { remote ->
                hasColdError = false
                errorMessage = ""
                entries = remote.sortedBy { it.rank }
                runCatching { StudentRepository.syncFromBackend() }
                if (_binding != null && isAdded) renderState()
            }.onFailure { err ->
                if (entries.isEmpty()) {
                    hasColdError = true
                    errorMessage = cleanDots(err.message ?: "Check your connection and retry")
                        .ifEmpty { "Check your connection and retry" }
                }
                renderState()
            }
        }
    }

    private fun buildFilterChips(all: List<LeaderboardEntry>) {
        val b = _binding ?: return
        val container = b.hiringFilterChipsContainer
        container.removeAllViews()

        val depts = all.map { cleanDots(it.department) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sorted()

        if (depts.size <= 1) {
            selectedDept = FILTER_ALL
            b.scrollHiringFilterChips.visibility = View.GONE
            return
        }

        val options = listOf(FILTER_ALL) + depts
        if (options.none { it.equals(selectedDept, ignoreCase = true) }) {
            selectedDept = FILTER_ALL
        }
        b.scrollHiringFilterChips.visibility = View.VISIBLE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val gapPx = (8 * density).toInt()
        val hPad = (14 * density).toInt()
        val vHeight = (36 * density).toInt()
        val touchHeight = (48 * density).toInt()

        options.forEachIndexed { idx, label ->
            val isSelected = label.equals(selectedDept, ignoreCase = true)
            val touchWrap = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    touchHeight
                ).apply {
                    if (idx < options.lastIndex) marginEnd = gapPx
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!selectedDept.equals(label, ignoreCase = true)) {
                        Haptics.nav(this, dragging = false)
                        selectedDept = label
                        renderState()
                    }
                }
            }
            touchWrap.addView(TextView(ctx).apply {
                text = label
                textSize = 12.5f
                maxLines = 1
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#CBD5E1"))
                setBackgroundResource(
                    if (isSelected) R.drawable.bg_s4_chip_selected
                    else R.drawable.bg_s4_chip_unselected
                )
                setPadding(hPad, 0, hPad, 0)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    vHeight,
                    Gravity.CENTER
                )
            })
            container.addView(touchWrap)
        }
    }

    private fun renderState() {
        val b = _binding ?: return
        val showLoading = isColdLoading && entries.isEmpty()
        val showError = !showLoading && hasColdError && entries.isEmpty()
        val showEmpty = !showLoading && !showError && entries.isEmpty()
        val showSuccess = !showLoading && !showError && entries.isNotEmpty()

        b.hiringSkeleton.root.visibility = if (showLoading) View.VISIBLE else View.GONE
        b.hiringErrorCard.visibility = if (showError) View.VISIBLE else View.GONE
        b.hiringEmptyGroup.visibility = if (showEmpty) View.VISIBLE else View.GONE
        b.hiringSuccessGroup.visibility = if (showSuccess) View.VISIBLE else View.GONE

        if (!showSuccess) {
            b.tvHiringCountPill.visibility = View.GONE
            b.scrollHiringFilterChips.visibility = View.GONE
            if (showError && errorMessage.isNotEmpty()) {
                b.tvHiringErrorMsg.text = errorMessage
            }
            return
        }

        buildFilterChips(entries)
        val filtered = if (selectedDept.equals(FILTER_ALL, ignoreCase = true)) {
            entries
        } else {
            entries.filter { cleanDots(it.department).equals(selectedDept, ignoreCase = true) }
        }

        val myUserId = SessionRepository.session.value?.id.orEmpty()
        val myEntry = filtered.firstOrNull { myUserId.isNotEmpty() && it.id == myUserId }

        // Top-bar real #rank or count pill
        if (myEntry != null) {
            b.tvHiringCountPill.text = "#${myEntry.rank}"
            b.tvHiringCountPill.setTextColor(Color.parseColor("#38BDF8"))
            b.tvHiringCountPill.setBackgroundResource(R.drawable.bg_s4_pill_cyan)
            b.tvHiringCountPill.visibility = View.VISIBLE
        } else if (filtered.isNotEmpty()) {
            b.tvHiringCountPill.text = "${filtered.size} ranked"
            b.tvHiringCountPill.setTextColor(Color.parseColor("#94A3B8"))
            b.tvHiringCountPill.setBackgroundResource(R.drawable.bg_s4_chip_unselected)
            b.tvHiringCountPill.visibility = View.VISIBLE
        } else {
            b.tvHiringCountPill.visibility = View.GONE
        }

        // Optional Top 3 Podium (strictly when filtered.size >= 3)
        val showPodium = filtered.size >= 3
        if (showPodium) {
            renderPodium(filtered[0], filtered[1], filtered[2], myUserId)
            b.tvPodiumSectionLabel.visibility = View.VISIBLE
            b.hiringPodiumCard.visibility = View.VISIBLE
        } else {
            b.tvPodiumSectionLabel.visibility = View.GONE
            b.hiringPodiumCard.visibility = View.GONE
        }

        // Optional Your Standing card (strictly when logged-in user is ranked below #3)
        val myPosInFiltered = if (myEntry != null) filtered.indexOf(myEntry) else -1
        if (myEntry != null && myPosInFiltered >= 3) {
            val cleanMyName = cleanDots(myEntry.name).ifEmpty { "You" }
            val density = resources.displayMetrics.density
            b.tvYourStandingAvatar.text = initials(cleanMyName)
            b.tvYourStandingAvatar.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#3338BDF8"), Color.parseColor("#180EA5E9"))
                gradientType = GradientDrawable.LINEAR_GRADIENT
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#8038BDF8"))
            }
            b.tvYourRankNum.text = "#${myEntry.rank}"
            b.tvYourRankName.text = cleanMyName
            b.tvYourRankXp.text = NumberFormat.getNumberInstance(Locale.US).format(myEntry.xp)
            val ahead = filtered.getOrNull(myPosInFiltered - 1)
            val xpDiff = if (ahead != null) (ahead.xp - myEntry.xp).coerceAtLeast(0) else -1
            if (ahead != null && xpDiff > 0) {
                b.tvYourRankGap.text = "${NumberFormat.getNumberInstance(Locale.US).format(xpDiff)} XP behind #${ahead.rank}"
                b.tvYourRankGap.visibility = View.VISIBLE
            } else {
                val meta = listOfNotNull(
                    cleanDots(myEntry.department).takeIf { it.isNotEmpty() },
                    if (myEntry.level > 0) "Level ${myEntry.level}" else null
                ).joinToString("  ")
                if (meta.isNotEmpty()) {
                    b.tvYourRankGap.text = meta
                    b.tvYourRankGap.visibility = View.VISIBLE
                } else {
                    b.tvYourRankGap.visibility = View.GONE
                }
            }
            b.yourStandingCard.visibility = View.VISIBLE
        } else {
            b.yourStandingCard.visibility = View.GONE
        }

        // Ranked List (#4+ when podium shown, else #1+)
        val listSlice = if (showPodium) filtered.drop(3) else filtered
        if (listSlice.isNotEmpty()) {
            renderListRows(listSlice, myUserId)
            b.tvListSectionLabel.visibility = View.VISIBLE
            b.hiringListContainer.visibility = View.VISIBLE
        } else {
            b.tvListSectionLabel.visibility = View.GONE
            b.hiringListContainer.visibility = View.GONE
        }
    }

    private fun renderPodium(
        first: LeaderboardEntry,
        second: LeaderboardEntry,
        third: LeaderboardEntry,
        myUserId: String
    ) {
        val container = binding.hiringPodiumCard
        container.removeAllViews()
        // #2 left, #1 taller elevated center, #3 right
        container.addView(
            createPodiumSlot(
                entry = second,
                rankNum = 2,
                ringHex = "#CBD5E1",
                fillTopHex = "#38CBD5E1",
                fillBotHex = "#14475569",
                plinthRes = R.drawable.bg_s4_podium_silver,
                plinthHeightDp = 58,
                weight = 0.94f,
                isCenter = false,
                isMe = second.id == myUserId
            )
        )
        container.addView(
            createPodiumSlot(
                entry = first,
                rankNum = 1,
                ringHex = "#F59E0B",
                fillTopHex = "#48F59E0B",
                fillBotHex = "#1A78350F",
                plinthRes = R.drawable.bg_s4_podium_gold,
                plinthHeightDp = 78,
                weight = 1.18f,
                isCenter = true,
                isMe = first.id == myUserId
            )
        )
        container.addView(
            createPodiumSlot(
                entry = third,
                rankNum = 3,
                ringHex = "#D97706",
                fillTopHex = "#40D97706",
                fillBotHex = "#1A451A03",
                plinthRes = R.drawable.bg_s4_podium_bronze,
                plinthHeightDp = 46,
                weight = 0.94f,
                isCenter = false,
                isMe = third.id == myUserId
            )
        )
    }

    private fun createPodiumSlot(
        entry: LeaderboardEntry,
        rankNum: Int,
        ringHex: String,
        fillTopHex: String,
        fillBotHex: String,
        plinthRes: Int,
        plinthHeightDp: Int,
        weight: Float,
        isCenter: Boolean,
        isMe: Boolean
    ): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val ringColor = Color.parseColor(ringHex)
        val avatarSize = ((if (isCenter) 60 else 50) * density).toInt()
        val badgeSize = ((if (isCenter) 22 else 20) * density).toInt()
        val cleanName = cleanDots(entry.name).ifEmpty { "Student" }
        val formattedXp = NumberFormat.getNumberInstance(Locale.US).format(entry.xp)

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
                marginStart = (4 * density).toInt()
                marginEnd = (4 * density).toInt()
            }

            // Luminous gradient avatar with overlapping rank pill badge centered strictly!
            val avatarWrap = FrameLayout(ctx).apply {
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    avatarSize,
                    avatarSize + (badgeSize / 2)
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }
            avatarWrap.addView(TextView(ctx).apply {
                text = initials(cleanName)
                textSize = if (isCenter) 18f else 15.5f
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor(fillTopHex), Color.parseColor(fillBotHex))
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(((if (isCenter) 2.2f else 1.8f) * density).toInt().coerceAtLeast(1), ringColor)
                }
                layoutParams = FrameLayout.LayoutParams(avatarSize, avatarSize, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            })
            avatarWrap.addView(TextView(ctx).apply {
                text = rankNum.toString()
                textSize = if (isCenter) 11f else 10.5f
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#090D16"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ringColor)
                    setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#0E1526"))
                }
                layoutParams = FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            })
            addView(avatarWrap)

            // Centered single-line name (wider #1 slot prevents "Divya Sha…" cut-off!)
            addView(TextView(ctx).apply {
                text = cleanName
                textSize = if (isCenter) 13.5f else 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isMe) Color.parseColor("#38BDF8") else Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                }
            })

            // Optional department caption on #1 / #2 / #3
            val dept = cleanDots(entry.department)
            if (dept.isNotEmpty()) {
                addView(TextView(ctx).apply {
                    text = shortDept(dept)
                    textSize = 10.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (1 * density).toInt()
                    }
                })
            }

            // Sculpted Glass Podium Pedestal Bar housing the crisp XP score
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(plinthRes)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (plinthHeightDp * density).toInt()
                ).apply {
                    topMargin = (10 * density).toInt()
                }

                addView(TextView(ctx).apply {
                    text = formattedXp
                    textSize = if (isCenter) 16f else 13.5f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    fontFeatureSettings = "tnum"
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                })
                addView(TextView(ctx).apply {
                    text = "XP"
                    textSize = 9.5f
                    letterSpacing = 0.08f
                    gravity = Gravity.CENTER
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(ringColor)
                })
            })
        }
    }

    private fun shortDept(dept: String): String = when {
        dept.equals("Computer Science", ignoreCase = true) -> "CSE"
        dept.equals("Electronics", ignoreCase = true) -> "ECE"
        dept.equals("Information Technology", ignoreCase = true) -> "IT"
        dept.equals("Mechanical", ignoreCase = true) -> "MECH"
        else -> dept
    }

    private fun renderListRows(rows: List<LeaderboardEntry>, myUserId: String) {
        val container = binding.hiringListContainer
        container.removeAllViews()

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val bodyFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_body)
        val hPad = (12 * density).toInt()
        val vPad = (10 * density).toInt()
        val sideMargin = (8 * density).toInt()
        val avatarSz = (36 * density).toInt()
        val minRowH = (60 * density).toInt()

        rows.forEachIndexed { idx, entry ->
            val isMe = myUserId.isNotEmpty() && entry.id == myUserId
            val cleanName = cleanDots(entry.name).ifEmpty { "Student" }
            val cleanDept = cleanDots(entry.department)

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = minRowH
                setPadding(hPad, vPad, hPad, vPad)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = sideMargin
                    marginEnd = sideMargin
                    if (isMe) {
                        topMargin = (2 * density).toInt()
                        bottomMargin = (2 * density).toInt()
                    }
                }
                if (isMe) {
                    setBackgroundResource(R.drawable.bg_s4_row_me)
                }
            }

            // Fixed-width aligned tabular rank number
            row.addView(TextView(ctx).apply {
                text = "#${entry.rank}"
                textSize = 13.5f
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                fontFeatureSettings = "tnum"
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    when (entry.rank) {
                        1 -> Color.parseColor("#F59E0B")
                        2 -> Color.parseColor("#CBD5E1")
                        3 -> Color.parseColor("#D97706")
                        else -> if (isMe) Color.parseColor("#38BDF8") else Color.parseColor("#94A3B8")
                    }
                )
                layoutParams = LinearLayout.LayoutParams((32 * density).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            })

            // Compact circular initials avatar
            val avatarTint = if (isMe) Color.parseColor("#38BDF8") else Color.parseColor("#64748B")
            row.addView(TextView(ctx).apply {
                text = initials(cleanName)
                textSize = 12.5f
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isMe) Color.WHITE else Color.parseColor("#E2E8F0"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(if (isMe) 52 else 36, Color.red(avatarTint), Color.green(avatarTint), Color.blue(avatarTint)))
                    setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(if (isMe) 130 else 65, Color.red(avatarTint), Color.green(avatarTint), Color.blue(avatarTint)))
                }
                layoutParams = LinearLayout.LayoutParams(avatarSz, avatarSz).apply {
                    marginEnd = (12 * density).toInt()
                }
            })

            // Name + optional "You" pill + clean secondary metadata
            val infoCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10 * density).toInt()
                }
            }
            val nameRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(TextView(ctx).apply {
                text = cleanName
                textSize = 14.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (isMe) 0f else 1f
                )
            })
            if (isMe) {
                nameRow.addView(TextView(ctx).apply {
                    text = "You"
                    textSize = 10f
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#38BDF8"))
                    setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                    setPadding((7 * density).toInt(), (2 * density).toInt(), (7 * density).toInt(), (2 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (6 * density).toInt() }
                })
            }
            infoCol.addView(nameRow)

            val meta = listOfNotNull(
                shortDept(cleanDept).takeIf { it.isNotEmpty() },
                if (entry.level > 0) "Level ${entry.level}" else null
            ).joinToString("  ")
            if (meta.isNotEmpty()) {
                infoCol.addView(TextView(ctx).apply {
                    text = meta
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    typeface = bodyFont ?: Typeface.DEFAULT
                    setTextColor(Color.parseColor("#94A3B8"))
                    setPadding(0, (2 * density).toInt(), 0, 0)
                })
            }
            row.addView(infoCol)

            // Right stacked tabular XP metric
            row.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                addView(TextView(ctx).apply {
                    text = NumberFormat.getNumberInstance(Locale.US).format(entry.xp)
                    textSize = 14.5f
                    maxLines = 1
                    fontFeatureSettings = "tnum"
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (isMe) Color.WHITE else Color.parseColor("#38BDF8"))
                })
                addView(TextView(ctx).apply {
                    text = "XP"
                    textSize = 9.5f
                    letterSpacing = 0.06f
                    typeface = displayFont ?: Typeface.DEFAULT_BOLD
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#94A3B8"))
                })
            })

            container.addView(row)

            // Subtle divider between non-highlighted adjacent rows
            val nextIsMe = rows.getOrNull(idx + 1)?.let { myUserId.isNotEmpty() && it.id == myUserId } == true
            if (idx < rows.lastIndex && !isMe && !nextIsMe) {
                container.addView(View(ctx).apply {
                    setBackgroundColor(Color.parseColor("#14FFFFFF"))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt().coerceAtLeast(1)
                    ).apply {
                        marginStart = sideMargin + hPad + (32 * density).toInt()
                        marginEnd = sideMargin + hPad
                    }
                })
            }
        }
    }

    private fun openRoute(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollHiringBoard?.scrollY ?: savedScrollY
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    private fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "ST"
        }
    }

    private fun formatXp(xp: Int): String =
        "${NumberFormat.getNumberInstance(Locale.US).format(xp)} XP"

    private fun cleanDots(raw: String): String =
        raw.replace("•", " ")
            .replace("·", " ")
            .replace("●", " ")
            .replace("...", "")
            .replace("…", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollHiringBoard?.scrollY ?: savedScrollY
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "All"
    }
}
