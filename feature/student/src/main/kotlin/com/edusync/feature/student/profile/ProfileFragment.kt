package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.feature.student.databinding.FragmentProfileBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.settings.SettingsFragment
import com.edusync.feature.student.stages.LearningPathFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.NumberFormat

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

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

        binding.btnEditProfile.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, EditProfileFragment())
                .addToBackStack("edit_profile")
                .commit()
        }

        binding.btnOpenNotifications.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, NotificationsFragment())
                .addToBackStack("notifications")
                .commit()
        }

        binding.btnOpenLearningPath.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, LearningPathFragment())
                .addToBackStack("learning_path")
                .commit()
        }

        binding.btnOpenSettings.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace((requireView().parent as ViewGroup).id, SettingsFragment())
                .addToBackStack("settings")
                .commit()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            combine(SessionRepository.session, SessionRepository.academicProfile) { user, acad ->
                user to acad
            }.collect { (user, acad) ->
                if (user != null) {
                    val nf = NumberFormat.getInstance()
                    binding.tvAvatarInitial.text = user.name.firstOrNull()?.uppercase() ?: "S"
                    binding.tvProfileName.text = user.name
                    binding.tvProfileMeta.text = "${user.role.displayName} • ${user.departmentName}"
                    binding.tvProfileBio.text = acad.bio.ifBlank { "Focused on continuous learning & projects" }
                    binding.tvProfileXp.text = nf.format(user.xp)
                    binding.tvProfileCoins.text = nf.format(user.coins)
                    binding.tvProfileStreak.text = "${user.currentStreak}d"

                    val level = (user.xp / 500) + 1
                    val intoLevel = user.xp % 500
                    val progressPct = ((intoLevel * 100) / 500).coerceIn(6, 100)
                    binding.tvProfileLevelLabel.text = "Level $level"
                    binding.tvProfileNextLevel.text = "$intoLevel / 500 XP to Lv ${level + 1}"
                    binding.pbProfileLevel.progress = progressPct
                    binding.xpRingProfile.setProgressPercent(progressPct, animate = true)

                    binding.tvProfileStudentId.text = acad.studentId
                    binding.tvProfileBatch.text = "${acad.batch} • Sem ${acad.semester}"
                    binding.tvProfileEmail.text = user.email
                    binding.tvProfilePhone.text = acad.phone
                    binding.tvProfileSkills.text = acad.skills
                    renderSkillChips(acad.skills)
                    binding.tvProfileGithub.text = acad.github
                    binding.tvProfileLinkedin.text = acad.linkedin
                }
            }
        }
    }

    private fun renderSkillChips(rawSkills: String) {
        val container = binding.skillChipsContainer
        container.removeAllViews()
        val chips = rawSkills.split(",", "•", "|")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (chips.isEmpty()) {
            binding.hsvSkillChips.visibility = View.GONE
            binding.tvProfileSkills.visibility = View.VISIBLE
            return
        }

        binding.hsvSkillChips.visibility = View.VISIBLE
        binding.tvProfileSkills.visibility = View.GONE

        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (6 * density).toInt()
        val marginEnd = (8 * density).toInt()

        chips.forEach { skill ->
            val chip = TextView(ctx).apply {
                text = skill
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.edusync_accent))
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_accent_soft_pill)
                setPadding(padH, padV, padH, padV)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, marginEnd, 0)
                }
            }
            container.addView(chip)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
