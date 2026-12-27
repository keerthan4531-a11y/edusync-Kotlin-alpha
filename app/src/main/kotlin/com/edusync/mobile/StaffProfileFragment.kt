package com.edusync.mobile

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
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.UserRole
import com.edusync.feature.faculty.academics.FacultyAcademicsFragment
import com.edusync.feature.faculty.submissions.FacultySubmissionsFragment
import com.edusync.feature.hod.approvals.HodApprovalsFragment
import com.edusync.feature.hod.reports.HodReportsFragment
import com.edusync.feature.hod.settings.HodSettingsFragment
import com.edusync.feature.student.common.StudentUiLogic
import com.edusync.feature.student.databinding.DialogConfirmSignOutBinding
import com.edusync.feature.student.mail.MailFragment
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.profile.AboutFragment
import com.edusync.feature.student.settings.AppSettingsFragment
import com.edusync.feature.student.settings.UiAppearanceFragment
import com.edusync.mobile.databinding.FragmentStaffProfileBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Unified Profile & Settings screen for Faculty, HOD, and AI Admin roles,
 * matching the Student Profile visual hierarchy with role-specific workspace
 * shortcuts and settings options.
 */
class StaffProfileFragment : Fragment() {

    private var _binding: FragmentStaffProfileBinding? = null
    private val binding get() = _binding!!
    private var renderedSkillsKey: String? = null
    private var signOutDialog: Dialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStaffProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )
        ThemeManager.applyAppearanceToTree(binding.root)

        val openPage: (Fragment, String) -> Unit = { target, tag ->
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, target)
                .addToBackStack(tag)
                .commit()
        }

        // 2) Skills & Links
        binding.rowStaffGithub.setOnClickListener {
            openExternalUrl(SessionRepository.academicProfile.value.github, "GitHub")
        }
        binding.rowStaffLinkedin.setOnClickListener {
            openExternalUrl(SessionRepository.academicProfile.value.linkedin, "LinkedIn")
        }
        binding.rowShareStaffEduSync.setOnClickListener {
            Haptics.nav(it, dragging = false)
            shareProfile()
        }
        binding.rowShareStaffEduSync.setOnLongClickListener {
            copyProfileLink()
            true
        }

        // 3) Workspace
        binding.rowStaffMail.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(MailFragment.newInstance(showAlerts = false), "campus_mail")
        }
        binding.rowStaffNotifications.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(NotificationsFragment(), "notifications")
        }

        // 4) Settings
        binding.rowStaffEditProfile.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(EditStaffProfileFragment(), "edit_staff_profile")
        }
        binding.rowHodDeptSettings.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(HodSettingsFragment(), "hod_settings")
        }
        binding.rowStaffAppearance.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(UiAppearanceFragment(), "ui_appearance")
        }
        binding.rowStaffAssistant.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(AppSettingsFragment(), "assistant_settings")
        }
        binding.rowStaffAbout.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(AboutFragment(), "about_app")
        }
        binding.rowStaffSignOut.setOnClickListener {
            Haptics.confirm(it)
            showSignOutConfirmDialog()
        }

        listOf(
            binding.rowStaffGithub,
            binding.rowStaffLinkedin,
            binding.rowShareStaffEduSync,
            binding.rowStaffMail,
            binding.rowStaffNotifications,
            binding.rowStaffRole1,
            binding.rowStaffRole2,
            binding.rowStaffEditProfile,
            binding.rowHodDeptSettings,
            binding.rowStaffAppearance,
            binding.rowStaffAssistant,
            binding.rowStaffAbout,
            binding.rowStaffSignOut
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        viewLifecycleOwner.lifecycleScope.launch {
            SessionRepository.refreshExtendedProfileIfPresent()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(SessionRepository.session, SessionRepository.academicProfile) { user, acad ->
                    user to acad
                }.collect { (user, acad) ->
                    if (user != null && _binding != null) {
                        val dept = acad.department.ifBlank { user.departmentName }
                        val designation = acad.year.ifBlank { user.role.displayName }

                        binding.tvStaffAvatarInitial.text = initialsFor(user.name)
                        binding.tvStaffName.text = user.name
                        binding.tvStaffRoleBadge.text = "${user.role.displayName}  •  $dept"
                        binding.tvStaffBio.text = acad.bio
                        binding.tvStaffBio.visibility = if (acad.bio.isBlank()) View.GONE else View.VISIBLE

                        // 1) Role-aware Details
                        when (user.role) {
                            UserRole.HOD -> {
                                binding.tvStaffDetailsHeading.text = "HOD DETAILS"
                                binding.tvStaffIdLabel.text = "Employee ID"
                                configureHodWorkspaceAndSettings(openPage)
                            }
                            UserRole.FACULTY -> {
                                binding.tvStaffDetailsHeading.text = "FACULTY DETAILS"
                                binding.tvStaffIdLabel.text = "Staff ID"
                                configureFacultyWorkspaceAndSettings(openPage)
                            }
                            else -> {
                                binding.tvStaffDetailsHeading.text = "ACCOUNT DETAILS"
                                binding.tvStaffIdLabel.text = "Account ID"
                                configureAdminWorkspaceAndSettings()
                            }
                        }

                        binding.tvStaffAccountId.text =
                            acad.registerNumber.ifBlank { user.id }.ifBlank { "Not added" }
                        binding.tvStaffRoleDept.text = when {
                            designation.isNotBlank() && dept.isNotBlank() -> "$designation / $dept"
                            dept.isNotBlank() -> dept
                            else -> designation
                        }
                        binding.tvStaffPhone.text = acad.phone.trim().ifBlank { "Not added" }
                        binding.tvStaffEmail.text = user.email

                        // 2) Skills & Links
                        renderSkillsTable5x5(acad.skills)
                        bindLinkRow(binding.tvStaffGithub, acad.github)
                        bindLinkRow(binding.tvStaffLinkedin, acad.linkedin)
                    }
                }
            }
        }
    }

    private fun configureFacultyWorkspaceAndSettings(openPage: (Fragment, String) -> Unit) {
        binding.dividerStaffRole1.visibility = View.VISIBLE
        binding.rowStaffRole1.visibility = View.VISIBLE
        binding.ivStaffRole1.setImageResource(DesignR.drawable.ic_description_rounded)
        binding.tvStaffRole1.text = "Submissions"
        binding.rowStaffRole1.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(FacultySubmissionsFragment(), "faculty_submissions")
        }

        binding.dividerStaffRole2.visibility = View.VISIBLE
        binding.rowStaffRole2.visibility = View.VISIBLE
        binding.ivStaffRole2.setImageResource(DesignR.drawable.ic_calendar_rounded)
        binding.tvStaffRole2.text = "Academics"
        binding.rowStaffRole2.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(FacultyAcademicsFragment(), "faculty_academics")
        }

        binding.dividerHodDeptSettings.visibility = View.GONE
        binding.rowHodDeptSettings.visibility = View.GONE
    }

    private fun configureHodWorkspaceAndSettings(openPage: (Fragment, String) -> Unit) {
        binding.dividerStaffRole1.visibility = View.VISIBLE
        binding.rowStaffRole1.visibility = View.VISIBLE
        binding.ivStaffRole1.setImageResource(DesignR.drawable.ic_workspace_premium_rounded)
        binding.tvStaffRole1.text = "Approvals"
        binding.rowStaffRole1.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(HodApprovalsFragment(), "hod_approvals")
        }

        binding.dividerStaffRole2.visibility = View.VISIBLE
        binding.rowStaffRole2.visibility = View.VISIBLE
        binding.ivStaffRole2.setImageResource(DesignR.drawable.ic_description_rounded)
        binding.tvStaffRole2.text = "Reports"
        binding.rowStaffRole2.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openPage(HodReportsFragment(), "hod_reports")
        }

        binding.dividerHodDeptSettings.visibility = View.VISIBLE
        binding.rowHodDeptSettings.visibility = View.VISIBLE
    }

    private fun configureAdminWorkspaceAndSettings() {
        binding.dividerStaffRole1.visibility = View.GONE
        binding.rowStaffRole1.visibility = View.GONE
        binding.dividerStaffRole2.visibility = View.GONE
        binding.rowStaffRole2.visibility = View.GONE
        binding.dividerHodDeptSettings.visibility = View.GONE
        binding.rowHodDeptSettings.visibility = View.GONE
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
            .ifBlank { "staff" }
        return "https://edusync.inixa.app/u/$slug"
    }

    private fun shareProfile() {
        val user = SessionRepository.session.value ?: return
        val acad = SessionRepository.academicProfile.value
        val dept = acad.department.ifBlank { user.departmentName }
        val designation = acad.year.ifBlank { user.role.displayName }
        val staffId = acad.registerNumber
        val skillsList = acad.skills.split(",", "•", "|")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(10)
        val summary = buildString {
            appendLine("${user.name} — EduSync Profile")
            appendLine("$designation / $dept")
            if (staffId.isNotBlank()) appendLine("ID: $staffId")
            if (skillsList.isNotEmpty()) appendLine("Skills: ${skillsList.joinToString(", ")}")
            append(buildShareLink())
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${user.name} • EduSync")
            putExtra(Intent.EXTRA_TEXT, summary)
        }
        startActivity(Intent.createChooser(intent, "Share EduSync Profile"))
    }

    private fun copyProfileLink() {
        val ctx = context ?: return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("EduSync Profile", buildShareLink()))
        GlassToast.show(ctx, "Profile link copied")
    }

    private fun renderSkillsTable5x5(rawSkills: String) {
        if (renderedSkillsKey == rawSkills) return
        renderedSkillsKey = rawSkills

        val ctx = context ?: return
        val table = binding.tableStaffTopSkills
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
                table.addView(View(ctx).apply {
                    layoutParams = TableLayout.LayoutParams(
                        TableLayout.LayoutParams.MATCH_PARENT,
                        dividerPx
                    )
                    setBackgroundColor(dividerColor)
                })
            }
            val row = TableRow(ctx).apply {
                layoutParams = TableLayout.LayoutParams(
                    TableLayout.LayoutParams.WRAP_CONTENT,
                    TableLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for (c in 0 until 5) {
                if (c > 0) {
                    row.addView(View(ctx).apply {
                        layoutParams = TableRow.LayoutParams(
                            dividerPx,
                            TableRow.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(dividerColor)
                    })
                }
                val cell = TextView(ctx).apply {
                    text = skills.getOrNull(r * 5 + c).orEmpty()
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

    private fun initialsFor(name: String): String {
        val parts = name
            .replace(Regex("^(dr|prof|mr|mrs|ms)\\.?\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ES"
        }
    }

    override fun onDestroyView() {
        signOutDialog?.dismiss()
        signOutDialog = null
        renderedSkillsKey = null
        super.onDestroyView()
        _binding = null
    }
}
