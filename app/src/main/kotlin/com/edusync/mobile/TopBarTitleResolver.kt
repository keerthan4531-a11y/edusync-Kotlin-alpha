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
        "ListeningHubFragment" to "Listening",
        "ListeningFragment" to "Listening",
        "SpeakingHubFragment" to "Speaking",
        "SpeakingLevelHubFragment" to "Speaking",
        "SpeakingFragment" to "Speaking",
        "SpeakingPracticeFragment" to "Speaking",
        "ReadingHubFragment" to "Reading",
        "ReadingFragment" to "Reading",
        "ReadingQuizFragment" to "Quiz",
        "WritingHubFragment" to "Writing",
        "WritingLevelHubFragment" to "Writing",
        "WritingFragment" to "Writing",
        "WritingEditorFragment" to "Write",
        "VocabularyFragment" to "Vocabulary",
        "DailyWordFragment" to "Daily Word",
        "WordListFragment" to "Word List",
        "FlashcardsFragment" to "Flashcards",
        "VocabQuizFragment" to "Quiz",
        "AiConvoFragment" to "AI English Coach",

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
        if (simpleName == "SpeakingLevelHubFragment" || simpleName == "SpeakingFragment") {
            val modeTitle = when (fragment.arguments?.getString("arg_speak_mode")) {
                "shadowing" -> "Listen & Speak"
                "practice" -> "Practice"
                else -> "Speak It"
            }
            return HeaderState(isHome = false, title = modeTitle)
        }
        if (simpleName == "SpeakingPracticeFragment") {
            val modeTitle = when (fragment.arguments?.getString("arg_speak_mode")) {
                "shadowing" -> "Listen & Speak"
                "practice" -> "Practice"
                else -> "Speak It"
            }
            val levelTitle = when (fragment.arguments?.getString("arg_speak_diff")) {
                "EASY" -> "Easy"
                "HARD" -> "Hard"
                else -> "Normal"
            }
            return HeaderState(isHome = false, title = "$modeTitle • $levelTitle")
        }
        if (simpleName == "WritingLevelHubFragment" || simpleName == "WritingFragment") {
            val modeTitle = when (fragment.arguments?.getString("arg_write_mode")) {
                "out" -> "Write Out"
                "about" -> "Write About"
                else -> "Write In"
            }
            return HeaderState(isHome = false, title = modeTitle)
        }
        if (simpleName == "WritingEditorFragment") {
            val modeTitle = when (fragment.arguments?.getString("arg_write_mode")) {
                "out" -> "Write Out"
                "about" -> "Write About"
                else -> "Write In"
            }
            val levelTitle = when (fragment.arguments?.getString("arg_write_diff")) {
                "EASY" -> "Easy"
                "HARD" -> "Hard"
                else -> "Normal"
            }
            return HeaderState(isHome = false, title = "$modeTitle • $levelTitle")
        }
        if (simpleName == "ListeningFragment") {
            val modeTitle = when (fragment.arguments?.getString("arg_listening_mode")) {
                "MCQ" -> "MCQ"
                "FILL_BLANKS" -> "Fill Blanks"
                "DIRECTIONS" -> "Directions"
                "TONE_ANALYSIS" -> "Tone Analysis"
                else -> "Listening"
            }
            return HeaderState(isHome = false, title = modeTitle)
        }
        val mapped = TITLES[simpleName] ?: humanizeFragmentName(simpleName)
        return HeaderState(isHome = false, title = mapped)
    }

    private fun humanizeFragmentName(simpleName: String): String {
        val base = simpleName.removeSuffix("Fragment").ifBlank { "EduSync" }
        return base.replace(Regex("([a-z])([A-Z])"), "$1 $2").trim()
    }
}
