package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.feature.student.databinding.FragmentProfileBinding
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.settings.SettingsFragment
import com.edusync.feature.student.stages.LearningPathFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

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
                    binding.tvAvatarInitial.text = user.name.firstOrNull()?.uppercase() ?: "S"
                    binding.tvProfileName.text = user.name
                    binding.tvProfileMeta.text = "${user.role.displayName} • ${user.departmentName}"
                    binding.tvProfileBio.text = acad.bio.ifBlank { "Focused on continuous learning & projects" }
                    binding.tvProfileXp.text = "${user.xp}"
                    binding.tvProfileCoins.text = "${user.coins}"
                    binding.tvProfileStreak.text = "${user.currentStreak}d"

                    val level = (user.xp / 500) + 1
                    val intoLevel = user.xp % 500
                    binding.tvProfileLevelLabel.text = "Level $level"
                    binding.tvProfileNextLevel.text = "$intoLevel / 500 XP to Lv ${level + 1}"
                    binding.pbProfileLevel.progress = (intoLevel * 100) / 500

                    binding.tvProfileStudentId.text = acad.studentId
                    binding.tvProfileBatch.text = "${acad.batch} • Sem ${acad.semester}"
                    binding.tvProfileEmail.text = user.email
                    binding.tvProfilePhone.text = acad.phone
                    binding.tvProfileSkills.text = acad.skills
                    binding.tvProfileGithub.text = acad.github
                    binding.tvProfileLinkedin.text = acad.linkedin
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
