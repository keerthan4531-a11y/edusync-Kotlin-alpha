package com.edusync.feature.student.classrooms

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.data.remote.FacultyRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.MarkdownFormatter
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.UserRole
import com.edusync.feature.student.databinding.FragmentClassroomDetailBinding
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class ClassroomDetailFragment : Fragment() {

    private var _binding: FragmentClassroomDetailBinding? = null
    private val binding get() = _binding!!
    private var activeTab = "stream"
    private var currentClassroomId = ""
    private val attachedDocs = mutableMapOf<String, String>() // assignmentId -> display name
    private var pendingDocAssignmentId: String? = null

    private val docPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val asgId = pendingDocAssignmentId ?: return@registerForActivityResult
        pendingDocAssignmentId = null
        if (uri == null || _binding == null || !isAdded) return@registerForActivityResult
        val fileName = resolveFileName(uri) ?: "Document"
        attachedDocs[asgId] = fileName
        if (activeTab == "classwork" && currentClassroomId.isNotBlank()) {
            renderClasswork(currentClassroomId)
        }
        GlassToast.show(requireContext(), "Attached: $fileName")
    }

    private fun resolveFileName(uri: Uri): String? {
        val resolver = context?.contentResolver ?: return null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentClassroomDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val classroomId = arguments?.getString(ARG_ID).orEmpty()
        currentClassroomId = classroomId
        val classroomName = arguments?.getString(ARG_NAME).orEmpty()

        binding.tvDetailTitle.text = classroomName
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackClassrooms.visibility = View.GONE
        } else {
            binding.btnBackClassrooms.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollClassroomDetail,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )
        binding.ptrClassroomDetail.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { ClassroomRepository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    selectTab(activeTab, classroomId)
                    binding.ptrClassroomDetail.finishRefreshing()
                }
            }
        }

        binding.tabStream.setOnClickListener { selectTab("stream", classroomId) }
        binding.tabClasswork.setOnClickListener { selectTab("classwork", classroomId) }
        binding.tabPeople.setOnClickListener { selectTab("people", classroomId) }

        selectTab("stream", classroomId)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    EduSyncWsClient.events.collect { eventType ->
                        if (eventType == "CLASSROOM_CHAT" && activeTab == "stream") {
                            renderStream(classroomId)
                        }
                    }
                }
                launch {
                    ClassroomRepository.announcements.drop(1).collect {
                        if (activeTab == "stream") renderStream(classroomId)
                    }
                }
                launch {
                    ClassroomRepository.assignments.drop(1).collect {
                        if (activeTab == "classwork") renderClasswork(classroomId)
                    }
                }
                launch {
                    ClassroomRepository.classrooms.drop(1).collect {
                        if (activeTab == "people") renderPeople(classroomId)
                    }
                }
            }
        }
    }

    private fun selectTab(tab: String, classroomId: String) {
        activeTab = tab
        listOf(
            binding.tabStream to "stream",
            binding.tabClasswork to "classwork",
            binding.tabPeople to "people"
        ).forEach { (view, key) ->
            ThemeManager.applySelectableTab(view, selected = key == tab)
        }

        when (tab) {
            "stream" -> renderStream(classroomId)
            "classwork" -> renderClasswork(classroomId)
            "people" -> renderPeople(classroomId)
        }
    }

    private fun styleDynamicContent() {
        val b = _binding ?: return
        b.detailTabContent.post {
            if (_binding != null && isAdded) {
                ThemeManager.reapplyAppearance(b.detailTabContent)
            }
        }
    }

    private fun renderStream(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)

        binding.detailTabContent.removeAllViews()
        val items = ClassroomRepository.announcements.value.filter { it.classroomId == classroomId }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)

        // Classroom Discussion (Student & Faculty Chat)
        val chatCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * density).toInt() }
        }
        chatCard.addView(TextView(ctx).apply {
            text = "CLASSROOM DISCUSSION (STUDENT & STAFF)"
            textSize = 11f
            setTextColor(secondary)
        })
        val chatList = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        }
        chatCard.addView(chatList)

        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val etChat = EditText(ctx).apply {
            hint = "Ask doubts or discuss with staff & classmates..."
            setHintTextColor(secondary)
            setTextColor(onSurface)
            textSize = 13.5f
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
            setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * density).toInt()
            }
        }
        val btnSend = TextView(ctx).apply {
            text = "Send"
            textSize = 12.5f
            setTextColor(ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface))
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
            setPadding((16 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (10 * density).toInt())
        }
        inputRow.addView(etChat)
        inputRow.addView(btnSend)
        chatCard.addView(inputRow)
        binding.detailTabContent.addView(chatCard)

        fun loadChat() {
            if (!EduSyncApiClient.hasToken()) return
            viewLifecycleOwner.lifecycleScope.launch {
                FacultyRemoteApi.fetchClassroomMessages(classroomId).onSuccess { msgs ->
                    if (_binding == null || !isAdded) return@onSuccess
                    chatList.removeAllViews()
                    if (msgs.isEmpty()) {
                        chatList.addView(TextView(ctx).apply {
                            text = "No messages yet. Start the classroom discussion!"
                            textSize = 12.5f
                            setTextColor(secondary)
                        })
                    } else {
                        msgs.takeLast(25).forEach { m ->
                            chatList.addView(TextView(ctx).apply {
                                text = "${m.senderName} (${m.senderRole}): ${m.content}"
                                textSize = 13f
                                setTextColor(onSurface)
                                setPadding(0, (3 * density).toInt(), 0, (3 * density).toInt())
                            })
                        }
                    }
                }
            }
        }
        loadChat()
        btnSend.setOnClickListener {
            val txt = etChat.text?.toString()?.trim().orEmpty()
            if (txt.isEmpty()) return@setOnClickListener
            etChat.text?.clear()
            viewLifecycleOwner.lifecycleScope.launch {
                FacultyRemoteApi.sendClassroomMessage(classroomId, txt)
                    .onSuccess { loadChat() }
                    .onFailure { GlassToast.show(ctx, it.message ?: "Failed to send") }
            }
        }

        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = item.content
                textSize = 14f
                setTextColor(onSurface)
            })
            card.addView(TextView(ctx).apply {
                text = item.createdAt
                textSize = 11.5f
                setTextColor(secondary)
                setPadding(0, (6 * density).toInt(), 0, 0)
            })
            binding.detailTabContent.addView(card)
        }
        styleDynamicContent()
    }

    private fun renderClasswork(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.detailTabContent.removeAllViews()
        val items = ClassroomRepository.assignments.value.filter { it.classroomId == classroomId }
        if (items.isEmpty()) {
            binding.emptyStateClassroomDetail.configure(
                badge = "CLASSWORK",
                title = "No Assignments Yet",
                subtitle = "Published coursework and coding tasks for this classroom will show up here."
            )
            binding.emptyStateClassroomDetail.setEmptyVisible(true)
            return
        }
        binding.emptyStateClassroomDetail.setEmptyVisible(false)
        val accentColor = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        items.forEach { asg ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            card.addView(TextView(ctx).apply {
                text = asg.title
                textSize = 15.5f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(TextView(ctx).apply {
                text = "${asg.description}\n${asg.dueDate} • +${asg.xpReward} XP • Max ${asg.maxPoints} pts"
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, (8 * density).toInt())
            })

            val submission = asg.submission
            if (submission != null) {
                card.addView(TextView(ctx).apply {
                    val gradeText = submission.grade?.let { "Grade: $it/${asg.maxPoints}" } ?: "Submitted (Pending review)"
                    text = "${submission.status} • $gradeText"
                    textSize = 12.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(ctx, DesignR.color.stage_3_color))
                })
                if (submission.code.isNotBlank()) {
                    card.addView(TextView(ctx).apply {
                        text = "Your work: ${submission.code.take(180)}"
                        textSize = 12f
                        setTextColor(secondary)
                        setPadding(0, (4 * density).toInt(), 0, 0)
                    })
                }
                if (!submission.feedback.isNullOrBlank()) {
                    card.addView(TextView(ctx).apply {
                        text = "Faculty Feedback: ${submission.feedback}"
                        textSize = 12.5f
                        setTextColor(onSurface)
                        setBackgroundResource(DesignR.drawable.bg_neu_inset)
                        setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (8 * density).toInt() }
                    })
                }
            } else {
                val etCode = EditText(ctx).apply {
                    hint = "Type your answer or paste code..."
                    textSize = 13f
                    setTextColor(onSurface)
                    setHintTextColor(secondary)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                    setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                }
                val attachedName = attachedDocs[asg.id]
                val tvAttached = TextView(ctx).apply {
                    visibility = if (attachedName.isNullOrBlank()) View.GONE else View.VISIBLE
                    text = if (attachedName.isNullOrBlank()) "" else "Attached: $attachedName   ✕"
                    textSize = 12f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(accentColor)
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (8 * density).toInt() }
                    setOnClickListener {
                        attachedDocs.remove(asg.id)
                        renderClasswork(classroomId)
                    }
                }
                val tvAiHint = TextView(ctx).apply {
                    textSize = 12.5f
                    setTextColor(onSurface)
                    setBackgroundResource(DesignR.drawable.bg_neu_inset)
                    setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                    setLineSpacing(0f, 1.2f)
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (10 * density).toInt() }
                }
                val btnRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, (10 * density).toInt(), 0, 0)
                }
                val btnAttach = TextView(ctx).apply {
                    text = "Attach Doc"
                    textSize = 12f
                    setTextColor(onSurface)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                    setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (6 * density).toInt() }
                    setOnClickListener {
                        pendingDocAssignmentId = asg.id
                        runCatching {
                            docPickerLauncher.launch(arrayOf("*/*"))
                        }.onFailure {
                            GlassToast.show(ctx, "File picker unavailable")
                        }
                    }
                }
                var isHintLoading = false
                val btnHint = TextView(ctx).apply {
                    text = "AI Hint"
                    textSize = 12f
                    setTextColor(onSurface)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_pill)
                    setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                    setOnClickListener {
                        if (isHintLoading) return@setOnClickListener
                        isHintLoading = true
                        isEnabled = false
                        text = "Thinking..."
                        tvAiHint.visibility = View.VISIBLE
                        tvAiHint.text = "Analyzing problem & drafting structured hint..."
                        viewLifecycleOwner.lifecycleScope.launch {
                            val result = runCatching {
                                AiServiceLocator.gateway.generate(
                                    AiRequest(
                                        stage = "stage-2",
                                        feature = AiFeature.CODE_REVIEW,
                                        role = UserRole.STUDENT,
                                        prompt = "Give a concise, step-by-step conceptual hint (no full solution) for: ${asg.title} - ${asg.description}"
                                    )
                                )
                            }
                            if (_binding == null || !isAdded) return@launch
                            isHintLoading = false
                            isEnabled = true
                            text = "AI Hint"
                            result.onSuccess { res ->
                                tvAiHint.text = MarkdownFormatter.format(res.message, accentColor)
                            }.onFailure { err ->
                                tvAiHint.text = "Unable to load AI hint: ${err.message ?: "please try again"}"
                            }
                        }
                    }
                }
                var isSubmitting = false
                val btnSubmit = TextView(ctx).apply {
                    text = "Submit"
                    textSize = 12f
                    setTextColor(onInverse)
                    setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_primary_pill)
                    setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (6 * density).toInt() }
                    setOnClickListener {
                        if (isSubmitting) return@setOnClickListener
                        val typed = etCode.text?.toString()?.trim().orEmpty()
                        val docName = attachedDocs[asg.id].orEmpty()
                        val payload = buildString {
                            if (docName.isNotBlank()) append("[Attached Document: $docName]")
                            if (typed.isNotBlank()) {
                                if (isNotEmpty()) append("\n")
                                append(typed)
                            }
                        }.trim()
                        if (payload.isEmpty()) {
                            GlassToast.show(ctx, "Type your answer or attach a document before submitting")
                            return@setOnClickListener
                        }
                        isSubmitting = true
                        isEnabled = false
                        text = "Submitting..."
                        viewLifecycleOwner.lifecycleScope.launch {
                            val res = ClassroomRepository.submitAssignmentRemote(asg.id, payload)
                            if (_binding == null || !isAdded) return@launch
                            isSubmitting = false
                            isEnabled = true
                            text = "Submit"
                            res.onSuccess {
                                attachedDocs.remove(asg.id)
                                GlassToast.show(requireContext(), "Assignment submitted!")
                                renderClasswork(classroomId)
                            }.onFailure { err ->
                                val msg = err.message?.substringAfter(": ")?.ifBlank { "Submit failed" } ?: "Submit failed"
                                GlassToast.show(requireContext(), msg)
                            }
                        }
                    }
                }
                btnRow.addView(btnAttach)
                btnRow.addView(btnHint)
                btnRow.addView(btnSubmit)
                card.addView(etCode)
                card.addView(tvAttached)
                card.addView(btnRow)
                card.addView(tvAiHint)
            }
            binding.detailTabContent.addView(card)
        }
        styleDynamicContent()
    }

    private fun renderPeople(classroomId: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val cls = ClassroomRepository.classrooms.value.find { it.id == classroomId }

        binding.emptyStateClassroomDetail.setEmptyVisible(false)
        binding.detailTabContent.removeAllViews()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
            setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        }
        card.addView(TextView(ctx).apply {
            text = "Faculty: ${cls?.facultyName ?: "Instructor"}"
            textSize = 15f
            setTextColor(onSurface)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(TextView(ctx).apply {
            text = "Enrolled Students: ${cls?.studentCount ?: 0}"
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, (6 * density).toInt(), 0, 0)
        })
        binding.detailTabContent.addView(card)
        styleDynamicContent()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_NAME = "arg_name"
        fun newInstance(id: String, name: String) = ClassroomDetailFragment().apply {
            arguments = bundleOf(ARG_ID to id, ARG_NAME to name)
        }
    }
}
