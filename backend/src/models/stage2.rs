use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TestCaseDoc {
    pub stdin: String,
    pub expected_stdout: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodingChallengeDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub description: String,
    pub difficulty: String,
    pub languages: Vec<String>,
    pub starter_code: serde_json::Value,
    pub test_cases: Vec<TestCaseDoc>,
    pub xp_reward: i64,
    pub coin_reward: i64,
}

#[derive(Debug, Deserialize)]
pub struct CodeRunRequest {
    pub language: String,
    pub source_code: String,
    pub stdin: Option<String>,
    pub challenge_id: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct CodeRunResponse {
    pub stdout: String,
    pub stderr: String,
    pub exit_code: i32,
    pub passed_all: bool,
    pub xp_awarded: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeSolveDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub challenge_id: String,
    pub language: String,
    pub solved_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeRunHistoryDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub language: String,
    pub challenge_id: Option<String>,
    pub exit_code: i32,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeQuestMissionDto {
    pub mission_id: String,
    pub level_number: i32,
    pub world_name: String,
    pub title: String,
    pub story: String,
    pub task: String,
    pub starter_code: String,
    pub expected_output: String,
    pub hints: Vec<String>,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub required_checks: Vec<String>,
    pub unlocked: bool,
    pub completed: bool,
    pub best_code: Option<String>,
    pub last_draft: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeQuestCatalogResponse {
    pub unlocked_level: i32,
    pub completed_count: usize,
    pub total_count: usize,
    pub completed_missions: Vec<String>,
    pub missions: Vec<CodeQuestMissionDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeQuestProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default = "default_unlocked_level")]
    pub unlocked_level: i32,
    #[serde(default)]
    pub completed_missions: Vec<String>,
    #[serde(default)]
    pub xp_awarded_mission_ids: Vec<String>,
    #[serde(default)]
    pub best_code: std::collections::HashMap<String, String>,
    #[serde(default)]
    pub last_draft: std::collections::HashMap<String, String>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub updated_at: DateTime<Utc>,
}

fn default_unlocked_level() -> i32 {
    1
}

#[derive(Debug, Deserialize)]
pub struct CodeQuestRunRequest {
    pub mission_id: String,
    pub source_code: String,
}

#[derive(Debug, Serialize)]
pub struct CodeQuestRunResponse {
    pub status: String, // "PASSED" | "FAILED" | "ERROR"
    pub stdout: String,
    pub stderr: String,
    pub expected_output: String,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub xp_awarded: i64,
    pub already_completed: bool,
    pub next_mission_id: Option<String>,
    pub unlocked_level: i32,
}

#[derive(Debug, Deserialize)]
pub struct CodeQuestDraftRequest {
    pub mission_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleDifficultyConfig {
    pub key: String,          // "Easy" | "Medium" | "Hard"
    pub label: String,        // "Easy" | "Normal" | "Hard"
    pub duration_seconds: i64,
    pub xp_win: i64,
    pub xp_draw: i64,
    pub xp_participation: i64,
    pub coin_win: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleExample {
    pub input: String,
    pub output: String,
    pub explanation: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleTestCase {
    pub input_json: String,
    pub expected_json: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleProblemDto {
    pub problem_id: String,
    pub title: String,
    pub difficulty: String,
    pub description: String,
    pub examples: Vec<CodeBattleExample>,
    pub constraints: Vec<String>,
    pub function_name: String,
    pub helper_definitions: String,
    pub starter_code: String,
    pub input_mode: String, // "linked_list" | "string" | "array_target" | "standard"
    pub sample_count: usize,
    pub hidden_count: usize,
    pub sample_tests: Vec<CodeBattleTestCase>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleStatsDto {
    pub wins: i64,
    pub losses: i64,
    pub draws: i64,
    pub played: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleConfigResponse {
    pub language: String,
    pub difficulties: Vec<CodeBattleDifficultyConfig>,
    pub stats: CodeBattleStatsDto,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleMatchDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub problem_id: String,
    pub difficulty: String,
    pub opponent_name: String,
    pub is_bot: bool,
    pub status: String, // "ACTIVE" | "SETTLED"
    pub outcome: Option<String>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub started_at: DateTime<Utc>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub expires_at: DateTime<Utc>,
    pub duration_seconds: i64,
    pub xp_win: i64,
    pub xp_draw: i64,
    pub xp_participation: i64,
    pub coin_win: i64,
    pub bot_solve_time_secs: i64,
    pub bot_tests_passed: i32,
    pub user_tests_passed: i32,
    pub user_solve_time_secs: Option<i64>,
    pub xp_awarded: i64,
    #[serde(
        default,
        deserialize_with = "crate::core::time::deserialize_flexible_opt_datetime"
    )]
    pub settled_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Deserialize)]
pub struct CodeBattleStartRequest {
    pub difficulty: String,
}

#[derive(Debug, Serialize)]
pub struct CodeBattleStartResponse {
    pub match_id: String,
    pub opponent_name: String,
    pub is_bot: bool,
    pub difficulty: String,
    pub duration_seconds: i64,
    pub xp_win: i64,
    pub xp_draw: i64,
    pub started_at_ms: i64,
    pub expires_at_ms: i64,
    pub server_now_ms: i64,
    pub bot_solve_time_secs: i64,
    pub bot_tests_passed: i32,
    pub problem: CodeBattleProblemDto,
}

#[derive(Debug, Deserialize)]
pub struct CodeBattleEvalRequest {
    pub match_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeBattleTestResultDto {
    pub index: usize,
    pub is_hidden: bool,
    pub passed: bool,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct CodeBattleEvalResponse {
    pub match_id: String,
    pub is_final: bool,
    pub outcome: Option<String>, // "VICTORY" | "DEFEAT" | "DRAW" | "TIME_UP" | "FORFEIT"
    pub status_label: String,
    pub passed_count: usize,
    pub total_count: usize,
    pub solve_time_secs: Option<i64>,
    pub bot_tests_passed: i32,
    pub bot_solve_time_secs: i64,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub xp_awarded: i64,
    pub tests: Vec<CodeBattleTestResultDto>,
}

#[derive(Debug, Deserialize)]
pub struct CodeBattleForfeitRequest {
    pub match_id: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BugHunterTestCase {
    pub input_json: String,
    pub expected_json: String,
    pub label: String,
    pub is_hidden: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BugHunterTicketDto {
    pub bug_id: String,
    pub title: String,
    pub difficulty: String, // "Easy" | "Medium" | "Hard"
    pub description: String,
    pub buggy_code: String,
    pub function_name: String,
    pub sample_input: String,
    pub expected_output: String,
    pub bug_line: i32,
    pub hints: Vec<String>,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub is_solved: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BugHunterProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub solved_bugs: Vec<String>,
    #[serde(default)]
    pub xp_awarded_bugs: Vec<String>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct BugHunterVerifyRequest {
    pub bug_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BugHunterTestResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct BugHunterVerifyResponse {
    pub status: String, // "PASSED" | "FAILED" | "ERROR"
    pub passed_count: usize,
    pub total_count: usize,
    pub xp_awarded: i64,
    pub already_solved: bool,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub tests: Vec<BugHunterTestResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BossTestCase {
    pub input_json: String,
    pub expected_json: String,
    pub label: String,
    pub is_hidden: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BossBattleDto {
    pub boss_id: String,
    pub tag: String, // "ACTIVE RAID" | "WEEKLY BOSS" | "RAID BOSS"
    pub title: String,
    pub challenge_title: String,
    pub difficulty: String, // "Easy" | "Medium" | "Hard"
    pub description: String,
    pub edge_case_notes: String,
    pub sample_input: String,
    pub sample_expected: String,
    pub starter_code: String,
    pub function_name: String,
    pub hints: Vec<String>,
    pub max_hp: i32,
    pub current_hp: i32,
    pub damage_per_test: i32,
    pub total_tests: usize,
    pub passed_count: usize,
    pub best_passed_count: usize,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub is_defeated: bool,
    pub unlocked: bool,
    pub last_draft: Option<String>,
    pub best_code: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct BossEntryProgress {
    #[serde(default)]
    pub passed_count: usize,
    #[serde(default)]
    pub best_passed_count: usize,
    #[serde(default = "default_boss_hp")]
    pub current_hp: i32,
    #[serde(default)]
    pub is_defeated: bool,
    #[serde(default)]
    pub xp_awarded: bool,
    #[serde(default)]
    pub last_draft: Option<String>,
    #[serde(default)]
    pub best_code: Option<String>,
}

fn default_boss_hp() -> i32 {
    100
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BossBattleProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub bosses: std::collections::HashMap<String, BossEntryProgress>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct BossBattleActionRequest {
    pub boss_id: String,
    pub source_code: String,
}

#[derive(Debug, Deserialize)]
pub struct BossBattleDraftRequest {
    pub boss_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BossStrikeResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub damage_dealt: i32,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct BossBattleActionResponse {
    pub status: String, // "VICTORY" | "PARTIAL_DAMAGE" | "FAILED" | "ERROR" | "SAMPLE_PASSED" | "SAMPLE_FAILED"
    pub previous_hp: i32,
    pub new_hp: i32,
    pub max_hp: i32,
    pub damage_dealt: i32,
    pub passed_count: usize,
    pub total_count: usize,
    pub is_defeated: bool,
    pub already_defeated: bool,
    pub xp_awarded: i64,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub next_boss_id: Option<String>,
    pub tests: Vec<BossStrikeResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ArenaExample {
    pub input: String,
    pub output: String,
    pub explanation: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ArenaTestCase {
    pub args_json: String,     // JSON array of positional arguments passed as *args
    pub expected_json: String, // JSON expected return value
    pub label: String,
    pub is_hidden: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ArenaProblemDto {
    pub problem_id: String,
    pub title: String,
    pub difficulty: String, // "Easy" | "Medium" | "Hard"
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub description: String,
    pub constraints: Vec<String>,
    pub examples: Vec<ArenaExample>,
    pub supported_languages: Vec<String>,
    pub starter_code_by_lang: std::collections::HashMap<String, String>,
    pub function_name: String,
    pub hints: Vec<String>,
    pub sample_count: usize,
    pub hidden_count: usize,
    pub is_solved: bool,
}

#[derive(Debug, Deserialize)]
pub struct ArenaJudgeRequest {
    pub problem_id: String,
    pub language: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ArenaTestResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct ArenaJudgeResponse {
    pub status: String, // "PASSED" | "SAMPLE_PASSED" | "FAILED" | "ERROR"
    pub passed_count: usize,
    pub total_count: usize,
    pub xp_awarded: i64,
    pub already_solved: bool,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub next_problem_id: Option<String>,
    pub tests: Vec<ArenaTestResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CourseModuleDto {
    pub id: String,
    pub title: String,
    pub topics: Vec<String>,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub summary: String,
    pub code_snippet: String,
    pub completed: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LanguageCourseDto {
    pub id: String,
    pub title: String,
    pub description: String,
    pub difficulty: String,
    pub duration: String,
    pub total_xp: i64,
    pub modules: Vec<CourseModuleDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CourseProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub completed_modules: Vec<String>,
    #[serde(default)]
    pub awarded_modules: Vec<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CourseModuleCompleteRequest {
    pub course_id: String,
    pub module_id: String,
}

#[derive(Debug, Serialize)]
pub struct CourseModuleCompleteResponse {
    pub course_id: String,
    pub module_id: String,
    pub completed: bool,
    pub already_completed: bool,
    pub xp_awarded: i64,
    pub coins_awarded: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoachExample {
    pub input: String,
    pub output: String,
    pub explanation: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoachTestCase {
    pub args_json: String,
    pub expected_json: String,
    pub label: String,
    pub is_hidden: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoachDrillDto {
    pub drill_id: String,
    pub title: String,
    pub topic: String,
    pub difficulty: String, // "Easy" | "Medium" | "Hard"
    pub description: String,
    pub constraints: Vec<String>,
    pub examples: Vec<CoachExample>,
    pub filename: String,
    pub function_name: String,
    pub starter_code: String,
    pub fallback_hints: Vec<String>,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub sample_count: usize,
    pub hidden_count: usize,
    pub is_completed: bool,
    pub unlocked_hints: i32,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct CoachDrillProgressEntry {
    #[serde(default)]
    pub completed: bool,
    #[serde(default)]
    pub xp_awarded: bool,
    #[serde(default)]
    pub unlocked_hints: i32,
    #[serde(default)]
    pub best_code: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoachProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub drills: std::collections::HashMap<String, CoachDrillProgressEntry>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CoachHintRequest {
    pub drill_id: String,
    pub code: String,
    pub hint_step: i32,
}

#[derive(Debug, Serialize)]
pub struct CoachHintResponse {
    pub drill_id: String,
    pub hint_step: i32,
    pub title: String,
    pub hint_text: String,
    pub unlocked_hints: i32,
}

#[derive(Debug, Deserialize)]
pub struct CoachRunRequest {
    pub drill_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoachTestResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct CoachRunResponse {
    pub status: String, // "PASSED" | "FAILED" | "ERROR"
    pub passed_count: usize,
    pub total_count: usize,
    pub xp_awarded: i64,
    pub already_completed: bool,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub coach_nudge: String,
    pub complexity: Option<String>,
    pub improvement_tip: Option<String>,
    pub follow_up_question: Option<String>,
    pub next_drill_id: Option<String>,
    pub tests: Vec<CoachTestResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DevPathTestCase {
    pub input_json: String,
    pub expected_json: String,
    pub label: String,
    pub is_hidden: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DevPathMilestoneDto {
    pub track_id: String,
    pub milestone_id: String,
    pub order: i32,
    pub is_boss: bool,
    pub title: String,
    pub description: String,
    pub rules: String,
    pub sample_input: String,
    pub expected_output: String,
    pub filename: String,
    pub language: String,       // "python" | "c" | "cpp" | "javascript"
    pub execution_mode: String, // "python_stdout" | "python_loop_stdout" | "python_fn" | "c_stdout" | "cpp_stdout" | "js_or_html"
    pub starter_code: String,
    pub hint: String,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub is_completed: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DevPathTrackDto {
    pub key: String,
    pub title: String,
    pub description: String,
    pub milestones: Vec<DevPathMilestoneDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DevPathProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub completed_milestones: Vec<String>,
    #[serde(default)]
    pub awarded_milestones: Vec<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct DevPathRunRequest {
    pub track_id: String,
    pub milestone_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DevPathTestResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub input: String,
    pub expected: String,
    pub actual: String,
}

#[derive(Debug, Serialize)]
pub struct DevPathRunResponse {
    pub status: String, // "PASSED" | "FAILED" | "ERROR"
    pub actual_output: String,
    pub expected_output: String,
    pub xp_awarded: i64,
    pub already_completed: bool,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub next_milestone_id: Option<String>,
    pub tests: Vec<DevPathTestResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PuzzleDoorDto {
    pub door_id: String,
    pub order: i32,
    pub title: String,
    pub teaser: String,
    pub story: String,
    pub clues: Vec<String>,
    pub sample_block: String,
    pub filename: String,
    pub function_name: String,
    pub starter_code: String,
    pub hints: Vec<String>,
    pub expected_key: String,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub is_unlocked: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodePuzzleProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub unlocked_doors: Vec<String>,
    #[serde(default)]
    pub awarded_doors: Vec<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct PuzzleRunRequest {
    pub door_id: String,
    pub source_code: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PuzzleTestResultDto {
    pub index: usize,
    pub label: String,
    pub is_hidden: bool,
    pub passed: bool,
    pub actual: String,
    pub expected: String,
}

#[derive(Debug, Serialize)]
pub struct PuzzleRunResponse {
    pub status: String, // "UNLOCKED" | "WRONG_KEY" | "TEST_OK" | "ERROR"
    pub stdout: String,
    pub key_accepted: Option<String>,
    pub xp_awarded: i64,
    pub already_unlocked: bool,
    pub error_type: Option<String>,
    pub line_number: Option<i32>,
    pub feedback: String,
    pub next_door_id: Option<String>,
    pub tests: Vec<PuzzleTestResultDto>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PredictorSnippetPublicDto {
    pub snippet_id: String,
    pub language: String,
    pub filename: String,
    pub difficulty: String, // "Easy" | "Medium" | "Hard"
    pub code: String,
    pub options: Vec<String>,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub is_solved: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OutputPredictorProgressDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    #[serde(default)]
    pub current_streak: i64,
    #[serde(default)]
    pub best_streak: i64,
    #[serde(default)]
    pub solved_snippet_ids: Vec<String>,
    #[serde(default)]
    pub seen_snippet_ids: Vec<String>,
    #[serde(default)]
    pub last_snippet_id: Option<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Serialize)]
pub struct PredictorNextResponse {
    pub snippet: Option<PredictorSnippetPublicDto>,
    pub current_streak: i64,
    pub best_streak: i64,
    pub solved_count: usize,
    pub total_count: usize,
}

#[derive(Debug, Deserialize)]
pub struct PredictorNextQuery {
    pub difficulty: Option<String>,
    pub exclude_id: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct PredictorSubmitRequest {
    pub snippet_id: String,
    pub selected_index: usize,
}

#[derive(Debug, Serialize)]
pub struct PredictorSubmitResponse {
    pub is_correct: bool,
    pub correct_index: usize,
    pub correct_option: String,
    pub explanation: String,
    pub streak: i64,
    pub best_streak: i64,
    pub previous_streak: i64,
    pub xp_awarded: i64,
    pub already_solved: bool,
    pub solved_count: usize,
    pub total_count: usize,
}

#[derive(Debug, Deserialize)]
pub struct PredictorSkipRequest {
    pub snippet_id: String,
}

#[derive(Debug, Serialize)]
pub struct PredictorSkipResponse {
    pub streak: i64,
    pub best_streak: i64,
}

#[derive(Debug, Deserialize)]
pub struct PlaygroundRunRequest {
    pub language: String,
    pub source_code: String,
    #[serde(default)]
    pub stdin: String,
}

#[derive(Debug, Serialize)]
pub struct PlaygroundRunResponse {
    pub status: String, // "SUCCESS" | "ERROR" | "UNAVAILABLE"
    pub language: String,
    pub stdout: String,
    pub stderr: String,
    pub exit_code: i32,
    pub execution_time_ms: i64,
    pub runs_count: i64,
    pub error_type: Option<String>,
    pub message: Option<String>,
}
