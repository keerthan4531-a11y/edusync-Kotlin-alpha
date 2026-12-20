package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
import com.edusync.core.model.AlumniMember
import com.edusync.core.model.AptitudeQuestion
import com.edusync.core.model.HiringCandidate
import com.edusync.core.model.JobOpeningItem
import com.edusync.core.model.LinkedInChecklistItem
import com.edusync.core.model.ResumeDraft
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object Stage4Repository {

    private val _jobs = MutableStateFlow(
        listOf(
            JobOpeningItem("j1", "Android Developer Intern", "Zoho Corp", "Chennai", "6.5 LPA", listOf("Kotlin", "XML", "REST API"), 94, false),
            JobOpeningItem("j2", "Software Engineer (SDE-1)", "Freshworks", "Chennai", "11.0 LPA", listOf("Python", "DSA", "SQL"), 88, false),
            JobOpeningItem("j3", "Full-Stack Trainee", "TCS Digital", "Bengaluru", "7.0 LPA", listOf("TypeScript", "Next.js", "SQL"), 81, false)
        )
    )
    val jobs: StateFlow<List<JobOpeningItem>> = _jobs.asStateFlow()

    private val _linkedInItems = MutableStateFlow(
        listOf(
            LinkedInChecklistItem("li1", "Professional Headshot", "Use a clear, well-lit portrait photo.", true),
            LinkedInChecklistItem("li2", "Keyword-Rich Headline", "Include target role & top 2 skills.", false),
            LinkedInChecklistItem("li3", "Compelling About Summary", "Highlight projects and measurable impact.", true),
            LinkedInChecklistItem("li4", "Featured Projects & GitHub", "Pin your Stage 3 repositories.", true),
            LinkedInChecklistItem("li5", "Custom Profile URL", "Claim linkedin.com/in/your-name.", false)
        )
    )
    val linkedInItems: StateFlow<List<LinkedInChecklistItem>> = _linkedInItems.asStateFlow()

    private val _alumni = MutableStateFlow(
        listOf(
            AlumniMember("al1", "Karthikeyan S", "Google", "SWE II", "2022", false),
            AlumniMember("al2", "Nivedita R", "Amazon", "SDE-1", "2023", false),
            AlumniMember("al3", "Praveen M", "Swiggy", "Android Engineer", "2021", true)
        )
    )
    val alumni: StateFlow<List<AlumniMember>> = _alumni.asStateFlow()

    val aptitudeQuestions = listOf(
        AptitudeQuestion("ap1", "QUANTITATIVE", "A train 120m long passes a pole in 6 seconds. What is its speed in km/hr?", listOf("60 km/hr", "72 km/hr", "54 km/hr", "80 km/hr"), 1),
        AptitudeQuestion("ap2", "LOGICAL", "Find the next number in the series: 2, 6, 12, 20, 30, ?", listOf("38", "40", "42", "44"), 2),
        AptitudeQuestion("ap3", "VERBAL", "Choose the synonym of 'Pragmatic':", listOf("Idealistic", "Practical", "Careless", "Rigid"), 1)
    )

    val hiringLeaderboard = listOf(
        HiringCandidate(1, "Divya Sharma", "CSE", 95, 2840),
        HiringCandidate(2, "Rohan Verma", "IT", 89, 2390),
        HiringCandidate(3, "Aarav Kumar", "CSE", 78, 1450),
        HiringCandidate(4, "Sneha Iyer", "AI & DS", 76, 1920)
    )

    val mockInterviewQuestions = listOf(
        "Explain the difference between a Process and a Thread, and how Coroutines differ.",
        "Tell me about a challenging bug you solved in your Stage 3 project.",
        "How would you design a URL shortener for 10M daily users?"
    )

    private val _resumeDraft = MutableStateFlow(ResumeDraft())
    val resumeDraft: StateFlow<ResumeDraft> = _resumeDraft.asStateFlow()

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    fun applyJob(jobId: String) {
        _jobs.value = _jobs.value.map {
            if (it.id == jobId && !it.applied) {
                SessionRepository.awardXpAndCoins(40, 20)
                it.copy(applied = true)
            } else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.applyJob(jobId)
                syncFromBackend()
            }
        }
    }

    fun clearMockDataForLiveSession() {
        _jobs.value = emptyList()
        _alumni.value = emptyList()
    }

    suspend fun syncFromBackend() {
        if (!EduSyncApiClient.hasToken()) return
        coroutineScope {
            launch { StageRemoteApi.fetchJobs().onSuccess { _jobs.value = it } }
            launch { StageRemoteApi.fetchAlumni().onSuccess { _alumni.value = it } }
        }
        persist()
    }

    fun toggleLinkedInItem(id: String) {
        _linkedInItems.value = _linkedInItems.value.map {
            if (it.id == id) it.copy(checked = !it.checked) else it
        }
        persist()
    }

    fun toggleAlumniConnect(id: String) {
        _alumni.value = _alumni.value.map {
            if (it.id == id) it.copy(connected = !it.connected) else it
        }
        persist()
    }

    fun saveResume(draft: ResumeDraft) {
        _resumeDraft.value = draft
        SessionRepository.awardXpAndCoins(30, 15)
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.saveResume(draft)
                SessionRepository.restoreRemoteSessionIfPresent()
            }
        }
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _jobs.value.filter { it.applied }.forEach { job ->
            appendLine(PersistenceCodec.joinFields("JB", job.id))
        }
        _linkedInItems.value.forEach { item ->
            appendLine(PersistenceCodec.joinFields("LI", item.id, item.checked))
        }
        _alumni.value.forEach { member ->
            appendLine(PersistenceCodec.joinFields("AL", member.id, member.connected))
        }
        val d = _resumeDraft.value
        appendLine(
            PersistenceCodec.joinFields(
                "RD", d.fullName, d.headline, d.summary, d.skills, d.projects, d.template
            )
        )
    }

    internal fun restoreState(raw: String) {
        val appliedJobIds = mutableSetOf<String>()
        val linkedInMap = mutableMapOf<String, Boolean>()
        val alumniMap = mutableMapOf<String, Boolean>()
        var parsedDraft: ResumeDraft? = null

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "JB" -> if (p.size >= 2) appliedJobIds += p[1]
                    "LI" -> if (p.size >= 3) linkedInMap[p[1]] = p[2].toBoolean()
                    "AL" -> if (p.size >= 3) alumniMap[p[1]] = p[2].toBoolean()
                    "RD" -> if (p.size >= 7) {
                        parsedDraft = ResumeDraft(p[1], p[2], p[3], p[4], p[5], p[6])
                    }
                }
            }
        }
        _jobs.value = _jobs.value.map { it.copy(applied = it.id in appliedJobIds) }
        if (linkedInMap.isNotEmpty()) {
            _linkedInItems.value = _linkedInItems.value.map { item ->
                val checked = linkedInMap[item.id]
                if (checked != null) item.copy(checked = checked) else item
            }
        }
        if (alumniMap.isNotEmpty()) {
            _alumni.value = _alumni.value.map { member ->
                val connected = alumniMap[member.id]
                if (connected != null) member.copy(connected = connected) else member
            }
        }
        parsedDraft?.let { _resumeDraft.value = it }
    }
}
