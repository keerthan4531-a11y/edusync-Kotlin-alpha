package com.edusync.feature.stage4.resume

import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ResumeDraft
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.FragmentResumeBuilderBinding
import com.edusync.feature.stage4.scorer.ResumeScorerFragment
import kotlinx.coroutines.launch

/**
 * Polished Stage 4 "Resume Builder" screen.
 *
 * - Top bar shows `< | Resume Builder | {filled} / 5 filled` (or `Ready` when all 5 filled).
 * - Removed duplicate body heading, outer subtitle, and hardcoded `"Aarav Kumar"` demo defaults.
 * - Initializes strictly from saved draft -> real authenticated profile fields -> empty string with hints.
 * - Unified `14dp` focusable inset inputs (`#38BDF8` focus stroke), generous vertical padding, IME safety.
 * - Generous bottom scroll clearance (`168dp` + system nav bar inset) so `Save Resume` and
 *   `Score Resume` scroll 100% clear above the floating bottom navigation capsule.
 * - `+30 XP` badge displays strictly when unclaimed (guarded locally & on backend `PUT /api/resume`).
 */
class ResumeBuilderFragment : Fragment() {

    private var _binding: FragmentResumeBuilderBinding? = null
    private val binding get() = _binding!!

    private var isSaving: Boolean = false
    private var userEditedAnyField: Boolean = false
    private var isProgrammaticUpdate: Boolean = false
    private var fieldWatcher: TextWatcher? = null
    private var savedScrollY: Int = 0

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

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackResume,
            minTopDp = 104,
            minBottomDp = 168
        )

        val density = resources.displayMetrics.density
        val minBottomPx = (168 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollResumeBuilder) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val desiredBottom = if (imeBottom > 0) imeBottom + (28 * density).toInt() else minBottomPx + navBottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, desiredBottom)
            insets
        }

        populateInitialFields()
        setupWatchers()
        updateCompletionAndButtonState()

        binding.btnSaveResume.setOnClickListener { handleSave() }
        binding.ptrResumeBuilder.setOnRefreshListener {
            refreshDraftFromRemote(finishPtr = true)
        }
        binding.btnOpenResumeScorer.setOnClickListener {
            Haptics.nav(it, dragging = false)
            savedScrollY = _binding?.scrollResumeBuilder?.scrollY ?: savedScrollY
            val containerId = (requireView().parent as ViewGroup).id
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(containerId, ResumeScorerFragment())
                .addToBackStack(ResumeScorerFragment::class.java.simpleName)
                .commit()
        }

        // Pull real saved server draft if signed in (without overwriting user typing)
        if (EduSyncApiClient.hasToken()) {
            refreshDraftFromRemote(finishPtr = false)
        }
    }

    private fun refreshDraftFromRemote(finishPtr: Boolean) {
        if (!EduSyncApiClient.hasToken()) {
            if (finishPtr) _binding?.ptrResumeBuilder?.finishRefreshing()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = StageRemoteApi.fetchResume()
            if (_binding == null || !isAdded) return@launch
            if (finishPtr) binding.ptrResumeBuilder.finishRefreshing()
            res.onSuccess { remote ->
                if (remote != null) {
                    runCatching { Stage4Repository.syncFromBackend() }
                    if (_binding == null || !isAdded) return@onSuccess
                    if ((finishPtr || !userEditedAnyField) && hasAnyContent(remote)) {
                        applyDraftToInputs(remote)
                        userEditedAnyField = false
                        binding.tvResumeStatusBanner.visibility = View.GONE
                    }
                    updateCompletionAndButtonState()
                    if (finishPtr) {
                        GlassToast.show(requireContext(), "Resume synced")
                    }
                } else if (finishPtr) {
                    GlassToast.show(requireContext(), "No saved resume found")
                }
            }.onFailure {
                if (finishPtr) {
                    GlassToast.show(requireContext(), "Unable to refresh resume")
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollResumeBuilder?.post { _binding?.scrollResumeBuilder?.scrollTo(0, restoreY) }
        }
    }

    private fun populateInitialFields() {
        val draft = Stage4Repository.resumeDraft.value
        val hasToken = EduSyncApiClient.hasToken()
        val sessionName = if (hasToken) {
            SessionRepository.session.value?.name?.trim()?.takeUnless {
                it.isEmpty() || it.equals("Student", ignoreCase = true)
            }.orEmpty()
        } else {
            ""
        }
        val profileSkills = if (hasToken) {
            SessionRepository.academicProfile.value.skills.trim()
        } else {
            ""
        }

        applyDraftToInputs(
            ResumeDraft(
                fullName = draft.fullName.ifBlank { sessionName },
                headline = draft.headline,
                summary = draft.summary,
                skills = draft.skills.ifBlank { profileSkills },
                projects = draft.projects,
                template = draft.template
            )
        )
    }

    private fun applyDraftToInputs(draft: ResumeDraft) {
        val b = _binding ?: return
        isProgrammaticUpdate = true
        b.etResName.setText(draft.fullName)
        b.etResHeadline.setText(draft.headline)
        b.etResSummary.setText(draft.summary)
        b.etResSkills.setText(draft.skills)
        b.etResProjects.setText(draft.projects)
        isProgrammaticUpdate = false
    }

    private fun setupWatchers() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isProgrammaticUpdate) {
                    userEditedAnyField = true
                    _binding?.tvResumeStatusBanner?.visibility = View.GONE
                }
                updateCompletionAndButtonState()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        fieldWatcher = watcher
        binding.etResName.addTextChangedListener(watcher)
        binding.etResHeadline.addTextChangedListener(watcher)
        binding.etResSummary.addTextChangedListener(watcher)
        binding.etResSkills.addTextChangedListener(watcher)
        binding.etResProjects.addTextChangedListener(watcher)
    }

    private fun readDraftFromInputs(): ResumeDraft = ResumeDraft(
        fullName = binding.etResName.text?.toString()?.trim().orEmpty(),
        headline = binding.etResHeadline.text?.toString()?.trim().orEmpty(),
        summary = binding.etResSummary.text?.toString()?.trim().orEmpty(),
        skills = binding.etResSkills.text?.toString()?.trim().orEmpty(),
        projects = binding.etResProjects.text?.toString()?.trim().orEmpty(),
        template = Stage4Repository.resumeDraft.value.template
    )

    private fun hasAnyContent(d: ResumeDraft): Boolean =
        d.fullName.isNotBlank() || d.headline.isNotBlank() || d.summary.isNotBlank() ||
            d.skills.isNotBlank() || d.projects.isNotBlank()

    private fun isSaveReady(d: ResumeDraft): Boolean =
        d.fullName.isNotBlank() && (d.headline.isNotBlank() || d.summary.isNotBlank())

    private fun updateCompletionAndButtonState() {
        val b = _binding ?: return
        val draft = readDraftFromInputs()
        val filled = listOf(
            draft.fullName,
            draft.headline,
            draft.summary,
            draft.skills,
            draft.projects
        ).count { it.isNotBlank() }

        // Top-bar real completion pill
        b.tvResumeCountPill.visibility = View.VISIBLE
        if (filled >= TOTAL_FIELDS) {
            b.tvResumeCountPill.text = "Ready"
            b.tvResumeCountPill.setTextColor(Color.parseColor("#38BDF8"))
            b.tvResumeCountPill.setBackgroundResource(R.drawable.bg_s4_pill_cyan)
        } else {
            b.tvResumeCountPill.text = "$filled / $TOTAL_FIELDS filled"
            b.tvResumeCountPill.setTextColor(Color.parseColor("#94A3B8"))
            b.tvResumeCountPill.setBackgroundResource(R.drawable.bg_s4_chip_unselected)
        }

        // Save button & XP badge state
        val ready = isSaveReady(draft)
        val showXpBadge = !Stage4Repository.resumeXpClaimed.value && !isSaving
        b.tvSaveXpBadge.visibility = if (showXpBadge) View.VISIBLE else View.GONE

        if (isSaving) {
            b.btnSaveResume.setBackgroundResource(R.drawable.bg_s4_cta_white)
            b.saveResumeContentRow.visibility = View.GONE
            b.pbSaveResume.visibility = View.VISIBLE
        } else {
            b.pbSaveResume.visibility = View.GONE
            b.saveResumeContentRow.visibility = View.VISIBLE
            if (ready) {
                b.btnSaveResume.setBackgroundResource(R.drawable.bg_s4_cta_white)
                b.tvSaveResumeLabel.setTextColor(Color.parseColor("#090D16"))
            } else {
                b.btnSaveResume.setBackgroundResource(R.drawable.bg_s4_btn_disabled)
                b.tvSaveResumeLabel.setTextColor(Color.parseColor("#9994A3B8"))
            }
        }
    }

    private fun handleSave() {
        val b = _binding ?: return
        if (isSaving) return
        val draft = readDraftFromInputs()
        if (!isSaveReady(draft)) {
            b.tvResumeStatusBanner.text = "Add your name and a target role or summary to save"
            b.tvResumeStatusBanner.setTextColor(Color.parseColor("#FCA5A5"))
            b.tvResumeStatusBanner.visibility = View.VISIBLE
            Haptics.nav(b.btnSaveResume, dragging = false)
            return
        }

        isSaving = true
        b.tvResumeStatusBanner.visibility = View.GONE
        updateCompletionAndButtonState()
        Haptics.confirm(b.btnSaveResume)

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage4Repository.saveResumeAsync(draft)
            if (_binding == null || !isAdded) return@launch
            isSaving = false
            updateCompletionAndButtonState()

            res.onSuccess { xpGranted ->
                val msg = if (xpGranted) "Saved (+30 XP)" else "Saved"
                binding.tvResumeStatusBanner.text = msg
                binding.tvResumeStatusBanner.setTextColor(Color.parseColor("#22C55E"))
                binding.tvResumeStatusBanner.visibility = View.VISIBLE
                GlassToast.show(requireContext(), if (xpGranted) "Resume saved (+30 XP)" else "Resume saved")
            }.onFailure {
                binding.tvResumeStatusBanner.text = "Saved locally — sync failed"
                binding.tvResumeStatusBanner.setTextColor(Color.parseColor("#94A3B8"))
                binding.tvResumeStatusBanner.visibility = View.VISIBLE
                GlassToast.show(requireContext(), "Saved locally")
            }
        }
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollResumeBuilder?.scrollY ?: savedScrollY
        fieldWatcher?.let { w ->
            _binding?.etResName?.removeTextChangedListener(w)
            _binding?.etResHeadline?.removeTextChangedListener(w)
            _binding?.etResSummary?.removeTextChangedListener(w)
            _binding?.etResSkills?.removeTextChangedListener(w)
            _binding?.etResProjects?.removeTextChangedListener(w)
        }
        fieldWatcher = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TOTAL_FIELDS = 5
    }
}
