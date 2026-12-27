package com.edusync.mobile

import androidx.fragment.app.Fragment

/**
 * Resolves whether the global top bar should display the home "(Symbol) EduSync"
 * brand lockup or a concise, module-appropriate page heading across all 12 modules.
 */
object TopBarTitleResolver {

    data class HeaderState(
        val isHome: Boolean,
        val title: String
    )

    private val HOME_FRAGMENTS = setOf(
        "StudentHomeFragment",
        "FacultyDashboardFragment",
        "HodDashboardFragment",
        "AiAdminModelsFragment"
    )

    private val TITLES = mapOf(
        // Shared / App shell
        "MailFragment" to "Mail",
        "NotificationsFragment" to "Notifications",
        "StaffProfileFragment" to "Profile",
        "EditStaffProfileFragment" to "Edit Profile",
        "ProfileFragment" to "Profile",
        "EditProfileFragment" to "Edit Profile",
        "EduSyncCertificatesFragment" to "EduSync Certificates",
        "OtherCertificatesFragment" to "Other Certificates",
        "ExperienceFragment" to "Experience",
        "StudentProjectsFragment" to "Projects",
        "AboutFragment" to "About",
        "SettingsFragment" to "Settings",
        "AppSettingsFragment" to "Assistant",
        "UiAppearanceFragment" to "Appearance",
        "DashboardShellFragment" to "Dashboard",

        // Student portal
        "StagesFragment" to "Stages",
        "LearningPathFragment" to "Learning Path",
        "ClassroomsFragment" to "Classrooms",
        "ClassroomDetailFragment" to "Classroom",
        "PendingClassworkFragment" to "Pending Classworks",

        // Faculty portal
        "FacultyClassroomsFragment" to "Classrooms",
        "FacultyClassroomDetailFragment" to "Classroom",
        "FacultyStudentsFragment" to "Students",
        "FacultyScheduleFragment" to "Schedule",
        "FacultySubmissionsFragment" to "Submissions",
        "FacultyAcademicsFragment" to "Academics",
        "FacultyAiFragment" to "AI Co-Pilot",

        // HOD portal
        "HodFacultyFragment" to "Faculty",
        "HodCurriculumFragment" to "Curriculum",
        "HodApprovalsFragment" to "Approvals",
        "HodAnalyticsFragment" to "Analytics",
        "HodReportsFragment" to "Reports",
        "HodResourcesFragment" to "Resources",
        "HodSettingsFragment" to "Department Settings",
        "HodAiFragment" to "HOD AI",

        // AI Admin portal
        "AiAdminRoutingFragment" to "Routing",
        "AiAdminTelemetryFragment" to "Telemetry",
        "AiAdminStudioFragment" to "Studio",

        // Stage 1 — Communication
        "Stage1HomeFragment" to "Stage 1",
        "ListeningFragment" to "Listening",
        "SpeakingFragment" to "Speaking",
        "ReadingFragment" to "Reading",
        "WritingFragment" to "Writing",
        "VocabularyFragment" to "Vocabulary",
        "AiConvoFragment" to "AI Conversation",

        // Stage 2 — Coding
        "Stage2HomeFragment" to "Stage 2",
        "CodingArenaFragment" to "Coding Arena",
        "LanguageCoursesFragment" to "Courses",
        "DeveloperPathsFragment" to "Developer Paths",
        "CodePlaygroundFragment" to "Playground",
        "CodePuzzleFragment" to "Code Puzzle",
        "CodeQuestFragment" to "Code Quest",
        "CodeBattleFragment" to "Code Battle",
        "CodeCoachFragment" to "Code Coach",
        "AiCodeReviewFragment" to "Code Review",
        "BugHunterFragment" to "Bug Hunter",
        "OutputPredictorFragment" to "Output Predictor",
        "BossBattleFragment" to "Boss Battle",
        "CodingShopFragment" to "Coding Shop",

        // Stage 3 — Projects
        "Stage3HomeFragment" to "Stage 3",
        "ProjectsFragment" to "Projects",
        "ProjectWorkspaceFragment" to "Workspace",
        "ProjectAiFragment" to "Project AI",
        "ProblemStatementsFragment" to "Problem Statements",
        "RepoExplorerFragment" to "Repo Explorer",
        "TeamsFragment" to "Teams",
        "TeamChatFragment" to "Team Chat",

        // Stage 4 — Career
        "Stage4HomeFragment" to "Stage 4",
        "AptitudeTestsFragment" to "Aptitude Tests",
        "MockInterviewFragment" to "Mock Interview",
        "ResumeBuilderFragment" to "Resume Builder",
        "ResumeScorerFragment" to "Resume Scorer",
        "PortfolioFragment" to "Portfolio",
        "LinkedInChecklistFragment" to "LinkedIn",
        "JobPortalFragment" to "Jobs",
        "JobMatcherFragment" to "Job Matcher",
        "HiringLeaderboardFragment" to "Leaderboard",
        "AlumniNetworkFragment" to "Alumni"
    )

    fun resolve(fragment: Fragment?): HeaderState {
        if (fragment == null) {
            return HeaderState(isHome = true, title = "EduSync")
        }
        val simpleName = fragment::class.java.simpleName
        if (simpleName in HOME_FRAGMENTS) {
            return HeaderState(isHome = true, title = "EduSync")
        }
        val mapped = TITLES[simpleName] ?: humanizeFragmentName(simpleName)
        return HeaderState(isHome = false, title = mapped)
    }

    private fun humanizeFragmentName(simpleName: String): String {
        val base = simpleName.removeSuffix("Fragment").ifBlank { "EduSync" }
        return base.replace(Regex("([a-z])([A-Z])"), "$1 $2").trim()
    }
}
