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

        viewLifecycleOwner.lifecycleScope.launch {
            combine(SessionRepository.session, SessionRepository.academicProfile) { user, acad ->
                user to acad
            }.collect { (user, acad) ->
                if (user != null) {
                    binding.tvAvatarInitial.text = user.name.firstOrNull()?.uppercase() ?: "S"
                    binding.tvProfileName.text = user.name
                    binding.tvProfileMeta.text = "${user.role.displayName} • ${user.departmentName}"
                    binding.tvProfileXp.text = "${user.xp} XP"
                    binding.tvProfileCoins.text = "${user.coins} Pts"
                    binding.tvProfileDetails.text = buildString {
                        appendLine("Email: ${user.email}")
                        appendLine("Student ID: ${acad.studentId}")
                        appendLine("Batch: ${acad.batch} (Sem ${acad.semester})")
                        appendLine("Phone: ${acad.phone}")
                        appendLine("Skills: ${acad.skills}")
                        appendLine("GitHub: ${acad.github}")
                        appendLine("LinkedIn: ${acad.linkedin}")
                        append("Bio: ${acad.bio}")
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
