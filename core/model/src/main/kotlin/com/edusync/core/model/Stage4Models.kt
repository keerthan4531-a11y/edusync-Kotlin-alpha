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
    val fullName: String = "Aarav Kumar",
    val headline: String = "Android & Full-Stack Developer",
    val summary: String = "Passionate CS undergrad building Kotlin & Next.js apps.",
    val skills: String = "Kotlin, Python, SQL, Jetpack/XML, Next.js",
    val projects: String = "EduSync Campus Assistant, Smart Energy Optimizer",
    val template: String = "Modern"
)
