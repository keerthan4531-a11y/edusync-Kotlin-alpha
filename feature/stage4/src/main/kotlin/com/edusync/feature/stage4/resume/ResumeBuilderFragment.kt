package com.edusync.feature.stage4.resume

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.ResumeDraft
import com.edusync.feature.stage4.databinding.FragmentResumeBuilderBinding

class ResumeBuilderFragment : Fragment() {

    private var _binding: FragmentResumeBuilderBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentResumeBuilderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackResume)

        val draft = Stage4Repository.resumeDraft.value
        binding.etResName.setText(draft.fullName)
        binding.etResHeadline.setText(draft.headline)
        binding.etResSummary.setText(draft.summary)
        binding.etResSkills.setText(draft.skills)
        binding.etResProjects.setText(draft.projects)

        binding.btnSaveResume.setOnClickListener {
            Stage4Repository.saveResume(
                ResumeDraft(
                    fullName = binding.etResName.text?.toString()?.trim().orEmpty(),
                    headline = binding.etResHeadline.text?.toString()?.trim().orEmpty(),
                    summary = binding.etResSummary.text?.toString()?.trim().orEmpty(),
                    skills = binding.etResSkills.text?.toString()?.trim().orEmpty(),
                    projects = binding.etResProjects.text?.toString()?.trim().orEmpty()
                )
            )
            GlassToast.show(requireContext(), "ATS Resume saved! +30 XP")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
