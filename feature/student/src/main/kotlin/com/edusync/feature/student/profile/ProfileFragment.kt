package com.edusync.feature.student.profile

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.DialogConfirmSignOutBinding
import com.edusync.feature.student.databinding.FragmentProfileBinding
import com.edusync.feature.student.settings.AppSettingsFragment
import com.edusync.feature.student.settings.UiAppearanceFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private var renderedSkillsKey: String? = null
    private var signOutDialog: Dialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.xpRingProfile.setStrokeWidthDp(5.5f)
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )
        binding.ptrProfile.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { SessionRepository.restoreRemoteSessionIfPresent() }
                runCatching { SessionRepository.refreshExtendedProfileIfPresent() }
                if (_binding != null && isAdded) {
                    binding.ptrProfile.finishRefreshing()
                }
            }
        }

        val open: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        // Skills & Links rows
        binding.rowProfileGithub.setOnClickListener {
            openExternalUrl(SessionRepository.academicProfile.value.github, "GitHub")
        }
        binding.rowProfileLinkedin.setOnClickListener {
            openExternalUrl(SessionRepository.academicProfile.value.linkedin, "LinkedIn")
        }
        binding.rowShareEduSyncProfile.setOnClickListener {
            Haptics.nav(it, dragging = false)
            shareEduSyncProfile()
        }
        binding.rowShareEduSyncProfile.setOnLongClickListener {
            copyProfileLinkToClipboard()
            true
        }

        // 3) Campus & Rewards
        binding.rowEduSyncCertificates.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(EduSyncCertificatesFragment(), "edusync_certificates")
        }
        binding.rowOtherCertificates.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(OtherCertificatesFragment(), "other_certificates")
        }
        binding.rowExperience.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(ExperienceFragment(), "student_experience")
        }
        binding.rowProjects.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(StudentProjectsFragment(), "student_projects")
        }

        // 4) Settings
        binding.rowSettingsEditProfile.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(EditProfileFragment(), "edit_profile")
        }
        binding.rowSettingsAppearance.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(UiAppearanceFragment(), "ui_appearance")
        }
        binding.rowSettingsAssistant.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(AppSettingsFragment(), "assistant_settings")
        }
        binding.rowSettingsAbout.setOnClickListener {
            Haptics.nav(it, dragging = false)
            open(AboutFragment(), "about_app")
        }
        binding.rowSettingsSignOut.setOnClickListener {
            Haptics.confirm(it)
            showSignOutConfirmDialog()
        }

        listOf(
            binding.rowProfileGithub,
            binding.rowProfileLinkedin,
            binding.rowShareEduSyncProfile,
            binding.rowEduSyncCertificates,
            binding.rowOtherCertificates,
            binding.rowExperience,
            binding.rowProjects,
            binding.rowSettingsEditProfile,
            binding.rowSettingsAppearance,
            binding.rowSettingsAssistant,
            binding.rowSettingsAbout,
            binding.rowSettingsSignOut
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        viewLifecycleOwner.lifecycleScope.launch {
            SessionRepository.refreshExtendedProfileIfPresent()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(SessionRepository.session, SessionRepository.academicProfile) { user, acad ->
                    user to acad
                }.collect { (user, acad) ->
                    if (user != null) {
                        val displayDept = acad.department.ifBlank { user.departmentName }
                        binding.tvAvatarInitial.text = user.name.firstOrNull()?.uppercase() ?: "S"
                        binding.tvProfileName.text = user.name
                        binding.tvProfileMeta.text = "${user.role.displayName}  •  $displayDept"
                        binding.tvProfileBio.text = acad.bio
                        binding.tvProfileBio.visibility = if (acad.bio.isBlank()) View.GONE else View.VISIBLE

                        UiMotionKit.animateNumberCountUp(binding.tvProfileXp, user.xp)
                        UiMotionKit.animateNumberCountUp(binding.tvProfileCoins, user.coins)
                        UiMotionKit.animateNumberCountUp(
                            binding.tvProfileStreak,
                            user.currentStreak,
                            suffix = "d",
                            useGrouping = false
                        )

                        val progress = StudentUiLogic.computeLevelProgress(user.xp, minPercent = 6)
                        binding.tvProfileLevelLabel.text = "Level ${progress.level}"
                        binding.tvProfileNextLevel.text =
                            "${progress.xpIntoLevel} / ${progress.xpPerLevel} XP to Lv ${progress.level + 1}"
                        PageMotionBlueprint.animateProgressFill(binding.pbProfileLevel, progress.percent)
                        binding.xpRingProfile.setProgressPercent(progress.percent, animate = true)

                        // 1) Academic Details
                        binding.tvProfileRegisterNumber.text =
                            acad.registerNumber.ifBlank { acad.studentId }.ifBlank { "Not added" }

                        val yearDeptText = when {
                            acad.year.isNotBlank() && displayDept.isNotBlank() -> "${acad.year} / $displayDept"
                            acad.year.isNotBlank() -> acad.year
                            displayDept.isNotBlank() -> displayDept
                            else -> "Not added"
                        }
                        binding.tvProfileYearDept.text = yearDeptText

                        val phone = acad.phone.trim()
                        binding.tvProfilePhone.text = if (phone.isBlank()) "Not added" else phone
                        binding.tvProfileEmail.text = user.email

                        // 2) Skills & Links
                        renderSkillsTable5x5(acad.skills)
                        bindLinkRow(binding.tvProfileGithub, acad.github)
                        bindLinkRow(binding.tvProfileLinkedin, acad.linkedin)
                    }
                }
            }
        }
    }

    private fun bindLinkRow(target: TextView, rawUrl: String) {
        val ctx = context ?: return
        val clean = rawUrl.trim()
        if (clean.isBlank()) {
            target.text = "Not linked"
            target.setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
        } else {
            val formatted = clean
                .removePrefix("https://www.")
                .removePrefix("http://www.")
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
            target.text = formatted
            target.setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
        }
    }

    private fun openExternalUrl(rawUrl: String, label: String) {
        val ctx = context ?: return
        val clean = rawUrl.trim()
        if (clean.isBlank()) {
            GlassToast.show(ctx, "$label not linked yet")
            return
        }
        if (!StudentUiLogic.isValidOptionalHttpsUrl(clean)) {
            GlassToast.show(ctx, "Invalid $label link")
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)))
        }.onFailure {
            GlassToast.show(ctx, "Unable to open $label link")
        }
    }

    private fun buildShareLink(): String {
        val user = SessionRepository.session.value
        val acad = SessionRepository.academicProfile.value
        val slug = acad.shareSlug
            .ifBlank { acad.registerNumber.lowercase() }
            .ifBlank { user?.id.orEmpty() }
            .ifBlank { "student" }
        return "https://edusync.inixa.app/u/$slug"
    }

    private fun shareEduSyncProfile() {
        val ctx = context ?: return
        val user = SessionRepository.session.value ?: return
        val acad = SessionRepository.academicProfile.value
        val displayDept = acad.department.ifBlank { user.departmentName }
        val yearDept = if (acad.year.isNotBlank()) "${acad.year} / $displayDept" else displayDept
        val regNo = acad.registerNumber.ifBlank { acad.studentId }
        val skillsList = acad.skills.split(",", "•", "|")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(10)
        val link = buildShareLink()

        val summary = buildString {
            appendLine("${user.name} — EduSync Profile")
            if (yearDept.isNotBlank()) appendLine(yearDept)
            if (regNo.isNotBlank()) appendLine("Reg No: $regNo")
            if (skillsList.isNotEmpty()) appendLine("Skills: ${skillsList.joinToString(", ")}")
            append(link)
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${user.name} • EduSync")
            putExtra(Intent.EXTRA_TEXT, summary)
        }
        startActivity(Intent.createChooser(shareIntent, "Share EduSync Profile"))
    }

    private fun copyProfileLinkToClipboard() {
        val ctx = context ?: return
        val link = buildShareLink()
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("EduSync Profile", link))
        GlassToast.show(ctx, "Profile link copied")
    }

    /**
     * Renders a true bordered 5 rows x 5 columns grid table (25 cells total) inside a
     * HorizontalScrollView so skill labels never clip or break mid-word.
     */
    private fun renderSkillsTable5x5(rawSkills: String) {
        if (renderedSkillsKey == rawSkills) return
        renderedSkillsKey = rawSkills

        val ctx = context ?: return
        val table = binding.tableTopSkills
        table.removeAllViews()

        val skills = rawSkills.split(",", "•", "|")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals("N/A", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(25)

        val density = resources.displayMetrics.density
        val dividerPx = (1 * density).toInt().coerceAtLeast(1)
        val dividerColor = ContextCompat.getColor(ctx, DesignR.color.mobile_color_divider)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val cellMinWidthPx = (92 * density).toInt()
        val cellMinHeightPx = (42 * density).toInt()
        val padH = (10 * density).toInt()
        val padV = (8 * density).toInt()

        for (r in 0 until 5) {
            if (r > 0) {
                val hDivider = View(ctx).apply {
                    layoutParams = TableLayout.LayoutParams(
                        TableLayout.LayoutParams.MATCH_PARENT,
                        dividerPx
                    )
                    setBackgroundColor(dividerColor)
                }
                table.addView(hDivider)
            }

            val row = TableRow(ctx).apply {
                layoutParams = TableLayout.LayoutParams(
                    TableLayout.LayoutParams.WRAP_CONTENT,
                    TableLayout.LayoutParams.WRAP_CONTENT
                )
            }

            for (c in 0 until 5) {
                if (c > 0) {
                    val vDivider = View(ctx).apply {
                        layoutParams = TableRow.LayoutParams(
                            dividerPx,
                            TableRow.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(dividerColor)
                    }
                    row.addView(vDivider)
                }

                val index = r * 5 + c
                val value = skills.getOrNull(index).orEmpty()

                val cell = TextView(ctx).apply {
                    text = value
                    textSize = 11.5f
                    setTextColor(onSurface)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    minWidth = cellMinWidthPx
                    minHeight = cellMinHeightPx
                    setPadding(padH, padV, padH, padV)
                    layoutParams = TableRow.LayoutParams(
                        TableRow.LayoutParams.WRAP_CONTENT,
                        TableRow.LayoutParams.MATCH_PARENT
                    )
                }
                row.addView(cell)
            }
            table.addView(row)
        }
    }

    private fun showSignOutConfirmDialog() {
        val ctx = context ?: return
        signOutDialog?.dismiss()
        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val db = DialogConfirmSignOutBinding.inflate(layoutInflater)
        dialog.setContentView(db.root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }
        dialog.setCancelable(true)

        db.btnSignOutNo.setOnClickListener {
            Haptics.nav(it, dragging = false)
            dialog.dismiss()
        }
        db.btnSignOutYes.setOnClickListener {
            Haptics.confirm(it)
            dialog.dismiss()
            GlassToast.show(ctx, "Signed out")
            SessionRepository.signOut()
        }

        signOutDialog = dialog
        dialog.show()
    }

    override fun onDestroyView() {
        signOutDialog?.dismiss()
        signOutDialog = null
        renderedSkillsKey = null
        super.onDestroyView()
        _binding = null
    }
}
