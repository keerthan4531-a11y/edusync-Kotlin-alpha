package com.edusync.core.model

data class JobOpeningItem(
    val id: String,
    val role: String,
    val company: String,
    val location: String,
    val packageLpa: String,
    val skillsRequired: List<String>,
    val matchScore: Int,
    val applied: Boolean = false
)

data class LinkedInChecklistItem(
    val id: String,
    val title: String,
    val tip: String,
    val checked: Boolean
)

data class AlumniMember(
    val id: String,
    val name: String,
    val company: String,
    val role: String,
    val batch: String,
    val connected: Boolean = false
)

data class AptitudeQuestion(
    val id: String,
    val category: String, // "QUANTITATIVE", "LOGICAL", "VERBAL"
    val question: String,
    val options: List<String>,
    val correctIndex: Int
)

data class HiringCandidate(
    val rank: Int,
    val name: String,
    val department: String,
    val readinessPct: Int,
    val xp: Int
)

data class ResumeDraft(
    val fullName: String = "",
    val headline: String = "",
    val summary: String = "",
    val skills: String = "",
    val projects: String = "",
    val template: String = "Modern"
)
