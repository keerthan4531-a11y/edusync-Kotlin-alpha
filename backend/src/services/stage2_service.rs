use mongodb::Database;
use serde::Deserialize;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage2::{
    ArenaExample, ArenaJudgeRequest, ArenaJudgeResponse, ArenaProblemDto, ArenaTestCase,
    ArenaTestResultDto, BossBattleActionRequest, BossBattleActionResponse, BossBattleDto,
    BossBattleDraftRequest, BossStrikeResultDto, BossTestCase, BugHunterTestCase,
    BugHunterTestResultDto, BugHunterTicketDto, BugHunterVerifyRequest, BugHunterVerifyResponse,
    CoachDrillDto, CoachExample, CoachHintRequest, CoachHintResponse, CoachRunRequest,
    CoachRunResponse, CoachTestCase, CoachTestResultDto, CodeBattleConfigResponse,
    CodeBattleDifficultyConfig, CodeBattleEvalRequest, CodeBattleEvalResponse, CodeBattleExample,
    CodeBattleForfeitRequest, CodeBattleMatchDoc, CodeBattleProblemDto, CodeBattleStartRequest,
    CodeBattleStartResponse, CodeBattleTestCase, CodeBattleTestResultDto, CodeQuestCatalogResponse,
    CodeQuestDraftRequest, CodeQuestMissionDto, CodeQuestRunRequest, CodeQuestRunResponse,
    CodeRunHistoryDoc, CodeRunRequest, CodeRunResponse, CodeSolveDoc, CodingChallengeDoc,
    CourseModuleCompleteRequest, CourseModuleCompleteResponse, CourseModuleDto,
    DevPathMilestoneDto, DevPathRunRequest, DevPathRunResponse, DevPathTestResultDto,
    DevPathTrackDto, LanguageCourseDto, PlaygroundRunRequest, PlaygroundRunResponse,
    PredictorNextResponse, PredictorSkipRequest,
    PredictorSkipResponse, PredictorSnippetPublicDto, PredictorSubmitRequest,
    PredictorSubmitResponse, PuzzleDoorDto, PuzzleRunRequest, PuzzleRunResponse,
    PuzzleTestResultDto,
};
use crate::repositories::stage2_repo::Stage2Repo;
use crate::services::gamification_service::GamificationService;

#[derive(Deserialize)]
struct PistonResponse {
    run: Option<PistonRun>,
}

#[derive(Deserialize)]
struct PistonRun {
    stdout: Option<String>,
    stderr: Option<String>,
    code: Option<i32>,
}

#[derive(Deserialize)]
struct WandboxResponse {
    status: Option<String>,
    program_output: Option<String>,
    program_error: Option<String>,
    compiler_error: Option<String>,
}

#[derive(Deserialize)]
struct CodapiResponse {
    ok: Option<bool>,
    stdout: Option<String>,
    stderr: Option<String>,
}

pub struct Stage2Service;

impl Stage2Service {
    pub async fn list_challenges(db: &Database) -> Result<Vec<CodingChallengeDoc>, AppError> {
        Stage2Repo::list_challenges(db).await
    }

    pub async fn list_history(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<CodeRunHistoryDoc>, AppError> {
        Stage2Repo::list_history(db, user_id).await
    }

    async fn run_wandbox(
        http: &reqwest::Client,
        piston_lang: &str,
        source_code: &str,
        stdin: &str,
    ) -> Result<(String, String, i32), AppError> {
        let compiler = match piston_lang.to_lowercase().as_str() {
            "python" | "py" | "python3" => "cpython-3.13.18",
            "javascript" | "js" | "node" => "nodejs-18.20.4",
            "java" => "openjdk-jdk-21+35",
            "c" => "gcc-13.2.0-c",
            "c++" | "cpp" => "gcc-13.2.0",
            other => {
                return Err(AppError::BadRequest(format!(
                    "Fallback sandbox does not support language: {other}"
                )));
            }
        };

        let payload = serde_json::json!({
            "compiler": compiler,
            "code": source_code,
            "stdin": stdin
        });

        let res = http
            .post("https://wandbox.org/api/compile.json")
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (compatible; EduSync/1.0)")
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Fallback sandbox unreachable: {e}")))?;

        let status = res.status();
        let raw_body = res
            .text()
            .await
            .map_err(|e| AppError::Internal(format!("Fallback sandbox read error: {e}")))?;

        if !status.is_success() {
            let preview: String = raw_body.chars().take(180).collect();
            return Err(AppError::Internal(format!(
                "Fallback sandbox HTTP {status}: {preview}"
            )));
        }

        let parsed: WandboxResponse = serde_json::from_str(&raw_body).map_err(|e| {
            let preview: String = raw_body.chars().take(180).collect();
            AppError::Internal(format!("Invalid fallback sandbox JSON ({e}): {preview}"))
        })?;

        let stdout = parsed.program_output.unwrap_or_default();
        let comp_err = parsed.compiler_error.unwrap_or_default();
        let prog_err = parsed.program_error.unwrap_or_default();
        let stderr = if !comp_err.trim().is_empty() {
            comp_err
        } else {
            prog_err
        };
        let exit_code = parsed
            .status
            .as_deref()
            .and_then(|s| s.trim().parse::<i32>().ok())
            .unwrap_or(if stderr.is_empty() { 0 } else { 1 });

        Ok((stdout, stderr, exit_code))
    }

    async fn run_codapi(
        http: &reqwest::Client,
        lang: &str,
        source_code: &str,
    ) -> Result<(String, String, i32), AppError> {
        let sandbox = match lang.to_lowercase().as_str() {
            "python" | "py" | "python3" => "python",
            "javascript" | "js" | "node" => "javascript",
            "java" => "java",
            "c" => "c",
            "c++" | "cpp" => "cpp",
            other => {
                return Err(AppError::BadRequest(format!(
                    "Codapi fallback does not support language: {other}"
                )));
            }
        };

        let payload = serde_json::json!({
            "sandbox": sandbox,
            "version": "",
            "command": "run",
            "files": { "": source_code }
        });

        let res = http
            .post("https://api.codapi.org/v1/exec")
            .header("Accept", "application/json")
            .header("User-Agent", "EduSync-Backend/1.0")
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Codapi fallback unreachable: {e}")))?;

        let status = res.status();
        let raw_body = res
            .text()
            .await
            .map_err(|e| AppError::Internal(format!("Codapi read error: {e}")))?;
        if !status.is_success() {
            let preview: String = raw_body.chars().take(180).collect();
            return Err(AppError::Internal(format!("Codapi HTTP {status}: {preview}")));
        }

        let parsed: CodapiResponse = serde_json::from_str(&raw_body).map_err(|e| {
            let preview: String = raw_body.chars().take(180).collect();
            AppError::Internal(format!("Invalid Codapi JSON ({e}): {preview}"))
        })?;

        let ok = parsed.ok.unwrap_or(false);
        let stdout = parsed.stdout.unwrap_or_default();
        let stderr = parsed.stderr.unwrap_or_default();
        let exit_code = if ok && stderr.trim().is_empty() { 0 } else { 1 };
        Ok((stdout, stderr, exit_code))
    }

    async fn run_piston(
        http: &reqwest::Client,
        piston_url: &str,
        piston_lang: &str,
        version: &str,
        filename: &str,
        source_code: &str,
        stdin: &str,
    ) -> Result<(String, String, i32), AppError> {
        // Primary: Wandbox (free, zero-key, open-source). Optional custom self-hosted Piston override still works.
        let use_custom_piston = !piston_url.contains("wandbox.org")
            && !piston_url.contains("emkc.org/api/v2/piston/execute")
            && !piston_url.trim().is_empty();

        if use_custom_piston {
            let payload = serde_json::json!({
                "language": piston_lang,
                "version": version,
                "files": [{ "name": filename, "content": source_code }],
                "stdin": stdin
            });
            if let Ok(res) = http.post(piston_url).json(&payload).send().await {
                if res.status().is_success() {
                    if let Ok(parsed) = res.json::<PistonResponse>().await {
                        let run = parsed.run.unwrap_or(PistonRun {
                            stdout: Some(String::new()),
                            stderr: Some("No execution output".to_string()),
                            code: Some(1),
                        });
                        return Ok((
                            run.stdout.unwrap_or_default(),
                            run.stderr.unwrap_or_default(),
                            run.code.unwrap_or(0),
                        ));
                    }
                }
            }
        }

        // 1. Primary: Wandbox
        match Self::run_wandbox(http, piston_lang, source_code, stdin).await {
            Ok(out) => return Ok(out),
            Err(err) => {
                tracing::warn!(error = %err, lang = %piston_lang, "Primary Wandbox runner failed; falling back to Codapi");
            }
        }

        // 2. Fallback: Codapi (open-source nalgeon/codapi, zero API key)
        Self::run_codapi(http, piston_lang, source_code).await
    }

    /// Executes user code safely via external Piston API sandbox (NEVER local shell).
    pub async fn execute_code(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: CodeRunRequest,
    ) -> Result<CodeRunResponse, AppError> {
        let lang = req.language.trim().to_lowercase();
        if req.source_code.trim().is_empty() || req.source_code.len() > 32_000 {
            return Err(AppError::BadRequest("Invalid source code size".to_string()));
        }
        let user_stdin = req.stdin.unwrap_or_default();
        if user_stdin.len() > 16_000 {
            return Err(AppError::BadRequest("stdin exceeds maximum size".to_string()));
        }
        let (piston_lang, version, filename) = match lang.as_str() {
            "python" | "py" => ("python", "3.10.0", "main.py"),
            "javascript" | "js" => ("javascript", "18.15.0", "main.js"),
            "c++" | "cpp" => ("c++", "10.2.0", "main.cpp"),
            "c" => ("c", "10.2.0", "main.c"),
            "kotlin" | "kt" => ("kotlin", "1.8.20", "Main.kt"),
            _ => return Err(AppError::BadRequest(format!("Unsupported language: {lang}"))),
        };

        let mut stdout;
        let mut stderr;
        let mut exit_code;
        let mut passed_all;
        let mut xp_awarded = 0_i64;

        if let Some(ch_id) = req.challenge_id.as_deref().filter(|s| !s.trim().is_empty()) {
            let ch = Stage2Repo::find_challenge(db, ch_id)
                .await?
                .ok_or_else(|| AppError::NotFound("Coding challenge not found".to_string()))?;

            if ch.test_cases.is_empty() {
                let (out, err, code) = Self::run_piston(
                    http,
                    piston_url,
                    piston_lang,
                    version,
                    filename,
                    &req.source_code,
                    &user_stdin,
                )
                .await?;
                stdout = out;
                stderr = err;
                exit_code = code;
                passed_all = exit_code == 0;
            } else {
                stdout = String::new();
                stderr = String::new();
                exit_code = 0;
                passed_all = true;
                for (idx, tc) in ch.test_cases.iter().take(5).enumerate() {
                    let (out, err, code) = Self::run_piston(
                        http,
                        piston_url,
                        piston_lang,
                        version,
                        filename,
                        &req.source_code,
                        &tc.stdin,
                    )
                    .await?;
                    stdout = out;
                    stderr = err;
                    exit_code = code;
                    if code != 0 || stdout.trim() != tc.expected_stdout.trim() {
                        passed_all = false;
                        if stderr.is_empty() && code == 0 {
                            stderr = format!("Test case {} failed: output mismatch", idx + 1);
                        }
                        break;
                    }
                }
            }

            let _ = Stage2Repo::insert_history(
                db,
                &CodeRunHistoryDoc {
                    id: format!("cr-{}", Uuid::new_v4()),
                    user_id: user_id.to_string(),
                    language: lang.clone(),
                    challenge_id: Some(ch.id.clone()),
                    exit_code,
                    created_at: now_utc(),
                },
            )
            .await;

            if passed_all {
                let first = Stage2Repo::record_solve_if_first(
                    db,
                    &CodeSolveDoc {
                        id: format!("s2-{}", Uuid::new_v4()),
                        user_id: user_id.to_string(),
                        challenge_id: ch.id.clone(),
                        language: lang,
                        solved_at: now_utc(),
                    },
                )
                .await?;
                if first {
                    let _ = GamificationService::award(
                        db,
                        user_id,
                        ch.xp_reward,
                        ch.coin_reward,
                        &format!("Solved Stage 2 challenge: {}", ch.title),
                        Some(ch.id),
                    )
                    .await;
                    xp_awarded = ch.xp_reward;
                }
            }
        } else {
            let (out, err, code) = Self::run_piston(
                http,
                piston_url,
                piston_lang,
                version,
                filename,
                &req.source_code,
                &user_stdin,
            )
            .await?;
            stdout = out;
            stderr = err;
            exit_code = code;
            passed_all = exit_code == 0;

            let _ = Stage2Repo::insert_history(
                db,
                &CodeRunHistoryDoc {
                    id: format!("cr-{}", Uuid::new_v4()),
                    user_id: user_id.to_string(),
                    language: lang,
                    challenge_id: None,
                    exit_code,
                    created_at: now_utc(),
                },
            )
            .await;
        }

        Ok(CodeRunResponse {
            stdout,
            stderr,
            exit_code,
            passed_all,
            xp_awarded,
        })
    }

    fn quest_seed_catalog() -> Vec<CodeQuestMissionDto> {
        vec![
            CodeQuestMissionDto {
                mission_id: "sv-1".to_string(),
                level_number: 1,
                world_name: "Syntax Village".to_string(),
                title: "Welcome to Syntax Village".to_string(),
                story: "The mayor of Syntax Village needs a welcoming sign for arriving travelers. Store their title in a variable and greet them clearly.".to_string(),
                task: "Create a variable named `name` with value 'Adventurer', then print: Welcome, Adventurer!".to_string(),
                starter_code: "# Define variable 'name' = 'Adventurer'\n# Print: Welcome, Adventurer!\n".to_string(),
                expected_output: "Welcome, Adventurer!".to_string(),
                hints: vec![
                    "Start by assigning: name = 'Adventurer'".to_string(),
                    "Use an f-string inside print(): print(f'Welcome, {name}!')".to_string(),
                ],
                xp_reward: 50,
                coin_reward: 20,
                required_checks: vec!["assign:name".to_string(), "print_var:name".to_string()],
                unlocked: true,
                completed: false,
                best_code: None,
                last_draft: None,
            },
            CodeQuestMissionDto {
                mission_id: "sv-2".to_string(),
                level_number: 2,
                world_name: "Syntax Village".to_string(),
                title: "Village Gold Calculator".to_string(),
                story: "Three treasure chests arrived at the village hall. Add their coin counts using variables so the treasurer can record the total.".to_string(),
                task: "Create variables c1 = 15, c2 = 25, c3 = 40 and print their sum.".to_string(),
                starter_code: "# Create variables c1 = 15, c2 = 25, c3 = 40\n# Print the sum of all three variables\n".to_string(),
                expected_output: "80".to_string(),
                hints: vec![
                    "You can write: c1 = 15, or c1, c2, c3 = 15, 25, 40 on one line.".to_string(),
                    "Add them with + inside print(): print(c1 + c2 + c3)".to_string(),
                ],
                xp_reward: 60,
                coin_reward: 25,
                required_checks: vec!["assign:c1".to_string(), "assign:c2".to_string(), "assign:c3".to_string(), "operator:+".to_string()],
                unlocked: false,
                completed: false,
                best_code: None,
                last_draft: None,
            },
            CodeQuestMissionDto {
                mission_id: "lf-1".to_string(),
                level_number: 3,
                world_name: "Loop Forest".to_string(),
                title: "Count the Trees".to_string(),
                story: "Ancient trees line the forest path. Instead of writing five print statements, guide your lantern through them with a loop.".to_string(),
                task: "Use a for loop with range(1, 6) to print numbers 1 to 5, one per line.".to_string(),
                starter_code: "# Use a for loop with range(1, 6)\n# Print each number from 1 to 5 on its own line\n".to_string(),
                expected_output: "1\n2\n3\n4\n5".to_string(),
                hints: vec![
                    "Remember range(1, 6) generates 1, 2, 3, 4, 5 (stops before 6).".to_string(),
                    "Write:\nfor i in range(1, 6):\n    print(i)".to_string(),
                ],
                xp_reward: 75,
                coin_reward: 30,
                required_checks: vec!["loop".to_string()],
                unlocked: false,
                completed: false,
                best_code: None,
                last_draft: None,
            },
        ]
    }

    pub async fn list_code_quest_missions(
        db: &Database,
        user_id: &str,
    ) -> Result<CodeQuestCatalogResponse, AppError> {
        let progress = Stage2Repo::get_quest_progress(db, user_id).await?;
        let unlocked_level = progress.as_ref().map(|p| p.unlocked_level.max(1)).unwrap_or(1);
        let completed_missions = progress
            .as_ref()
            .map(|p| p.completed_missions.clone())
            .unwrap_or_default();

        let missions: Vec<CodeQuestMissionDto> = Self::quest_seed_catalog()
            .into_iter()
            .map(|mut m| {
                let is_done = completed_missions.iter().any(|id| id == &m.mission_id);
                m.completed = is_done;
                m.unlocked = m.level_number <= unlocked_level || is_done;
                m.best_code = progress
                    .as_ref()
                    .and_then(|p| p.best_code.get(&m.mission_id).cloned());
                m.last_draft = progress
                    .as_ref()
                    .and_then(|p| p.last_draft.get(&m.mission_id).cloned());
                m
            })
            .collect();

        let completed_count = missions.iter().filter(|m| m.completed).count();
        let total_count = missions.len();
        Ok(CodeQuestCatalogResponse {
            unlocked_level,
            completed_count,
            total_count,
            completed_missions,
            missions,
        })
    }

    pub async fn save_code_quest_draft(
        db: &Database,
        user_id: &str,
        req: CodeQuestDraftRequest,
    ) -> Result<(), AppError> {
        let mid = req.mission_id.trim();
        if !Self::quest_seed_catalog().iter().any(|m| m.mission_id == mid) {
            return Err(AppError::NotFound("Mission not found".to_string()));
        }
        if req.source_code.len() > 16_000 {
            return Err(AppError::BadRequest("Draft exceeds maximum size".to_string()));
        }
        Stage2Repo::upsert_quest_draft(db, user_id, mid, &req.source_code).await
    }

    fn detect_unsafe_python(code: &str) -> Option<String> {
        let blocked = [
            ("import os", "os"),
            ("from os", "os"),
            ("import sys", "sys"),
            ("from sys", "sys"),
            ("import subprocess", "subprocess"),
            ("import socket", "socket"),
            ("import shutil", "shutil"),
            ("import pathlib", "pathlib"),
            ("__import__", "__import__"),
            ("open(", "open()"),
            ("eval(", "eval()"),
            ("exec(", "exec()"),
            ("compile(", "compile()"),
        ];
        let low = code.to_lowercase();
        for (pat, label) in blocked {
            if low.contains(pat) {
                return Some(format!("For safety, `{label}` is blocked in Code Quest missions."));
            }
        }
        None
    }

    fn check_required_constructs(code: &str, checks: &[String]) -> Option<String> {
        let non_comment: String = code
            .lines()
            .filter(|l| !l.trim_start().starts_with('#'))
            .collect::<Vec<_>>()
            .join("\n");
        for rule in checks {
            if let Some(var) = rule.strip_prefix("assign:") {
                let has_assign = non_comment.contains(&format!("{var} ="))
                    || non_comment.contains(&format!("{var}="))
                    || non_comment.lines().any(|l| {
                        let lhs = l.split('=').next().unwrap_or("");
                        lhs.split(',').any(|p| p.trim() == var)
                    });
                if !has_assign {
                    return Some(format!(
                        "Make sure you store the value in a variable named '{var}'."
                    ));
                }
            } else if let Some(var) = rule.strip_prefix("print_var:") {
                if !non_comment.contains("print(") || !non_comment.contains(var) {
                    return Some(format!(
                        "Use print() with your variable '{var}' instead of hardcoding the text."
                    ));
                }
            } else if let Some(op) = rule.strip_prefix("operator:") {
                if !non_comment.contains(op) {
                    return Some(format!("Use the '{op}' operator to compute your answer."));
                }
            } else if rule == "loop" {
                let has_loop = non_comment.lines().any(|l| {
                    let t = l.trim_start();
                    t.starts_with("for ") || t.starts_with("while ")
                });
                if !has_loop {
                    return Some("Use a `for` or `while` loop to print each number.".to_string());
                }
            }
        }
        None
    }

    fn normalize_output(s: &str) -> String {
        s.replace("\r\n", "\n")
            .lines()
            .map(|l| l.trim_end())
            .collect::<Vec<_>>()
            .join("\n")
            .trim_end()
            .to_string()
    }

    fn parse_python_error(stderr: &str) -> (Option<String>, Option<i32>, String) {
        let mut line_num: Option<i32> = None;
        for line in stderr.lines() {
            if let Some(pos) = line.find("line ") {
                let digits: String = line[pos + 5..]
                    .chars()
                    .take_while(|c| c.is_ascii_digit())
                    .collect();
                if let Ok(n) = digits.parse::<i32>() {
                    line_num = Some(n);
                }
            }
        }
        let last_line = stderr
            .lines()
            .rev()
            .find(|l| !l.trim().is_empty())
            .unwrap_or("Execution error")
            .trim()
            .to_string();
        let error_type = last_line
            .split(':')
            .next()
            .filter(|t| t.ends_with("Error") || t.ends_with("Exception"))
            .map(|s| s.to_string());
        let tip = match error_type.as_deref() {
            Some("SyntaxError") => "Check quotes, parentheses, and colons (:).",
            Some("IndentationError") => "Indent code inside loops/blocks with 4 spaces.",
            Some("NameError") => "Check spelling of variable names and make sure they are defined first.",
            Some("TypeError") => "Check that you are combining compatible types (e.g., str vs int).",
            _ => "Review the highlighted line and try again.",
        };
        (error_type, line_num, format!("{last_line}\nTip: {tip}"))
    }

    /// Executes Code Quest Python securely inside external Piston API sandbox (NEVER local exec/shell).
    pub async fn run_code_quest(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: CodeQuestRunRequest,
    ) -> Result<CodeQuestRunResponse, AppError> {
        let catalog = Self::quest_seed_catalog();
        let idx = catalog
            .iter()
            .position(|m| m.mission_id == req.mission_id.trim())
            .ok_or_else(|| AppError::NotFound("Quest mission not found".to_string()))?;
        let mission = &catalog[idx];
        let next_mission_id = catalog.get(idx + 1).map(|m| m.mission_id.clone());

        let progress = Stage2Repo::get_quest_progress(db, user_id).await?;
        let current_unlocked = progress.as_ref().map(|p| p.unlocked_level.max(1)).unwrap_or(1);
        let already_completed = progress
            .as_ref()
            .map(|p| p.completed_missions.iter().any(|id| id == &mission.mission_id))
            .unwrap_or(false);

        if mission.level_number > current_unlocked && !already_completed {
            return Err(AppError::Forbidden(format!(
                "Clear Level {} first to unlock this mission.",
                mission.level_number - 1
            )));
        }

        if req.source_code.trim().is_empty() {
            return Ok(CodeQuestRunResponse {
                status: "FAILED".to_string(),
                stdout: String::new(),
                stderr: String::new(),
                expected_output: mission.expected_output.clone(),
                error_type: None,
                line_number: None,
                feedback: "Write your Python solution before running the mission.".to_string(),
                xp_awarded: 0,
                already_completed,
                next_mission_id,
                unlocked_level: current_unlocked,
            });
        }
        if req.source_code.len() > 32_000 {
            return Err(AppError::BadRequest("Invalid source code size".to_string()));
        }

        let _ = Stage2Repo::upsert_quest_draft(db, user_id, &mission.mission_id, &req.source_code).await;

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(CodeQuestRunResponse {
                status: "ERROR".to_string(),
                stdout: String::new(),
                stderr: msg.clone(),
                expected_output: mission.expected_output.clone(),
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                xp_awarded: 0,
                already_completed,
                next_mission_id,
                unlocked_level: current_unlocked,
            });
        }

        let (raw_stdout, mut stderr, exit_code) = Self::run_piston(
            http,
            piston_url,
            "python",
            "3.10.0",
            "quest_mission.py",
            &req.source_code,
            "",
        )
        .await?;

        let mut stdout = Self::normalize_output(&raw_stdout);
        if stdout.len() > 4096 {
            stdout.truncate(4096);
        }
        if stderr.len() > 4096 {
            stderr.truncate(4096);
        }

        if exit_code != 0 || !stderr.trim().is_empty() {
            let (err_type, line_no, feedback) = Self::parse_python_error(&stderr);
            return Ok(CodeQuestRunResponse {
                status: "ERROR".to_string(),
                stdout,
                stderr,
                expected_output: mission.expected_output.clone(),
                error_type: err_type,
                line_number: line_no,
                feedback,
                xp_awarded: 0,
                already_completed,
                next_mission_id,
                unlocked_level: current_unlocked,
            });
        }

        let expected_norm = Self::normalize_output(&mission.expected_output);
        if stdout != expected_norm {
            return Ok(CodeQuestRunResponse {
                status: "FAILED".to_string(),
                stdout,
                stderr: String::new(),
                expected_output: mission.expected_output.clone(),
                error_type: None,
                line_number: None,
                feedback: "Output doesn't match yet — compare case, spaces, and punctuation carefully.".to_string(),
                xp_awarded: 0,
                already_completed,
                next_mission_id,
                unlocked_level: current_unlocked,
            });
        }

        if let Some(rule_msg) = Self::check_required_constructs(&req.source_code, &mission.required_checks) {
            return Ok(CodeQuestRunResponse {
                status: "FAILED".to_string(),
                stdout,
                stderr: String::new(),
                expected_output: mission.expected_output.clone(),
                error_type: None,
                line_number: None,
                feedback: rule_msg,
                xp_awarded: 0,
                already_completed,
                next_mission_id,
                unlocked_level: current_unlocked,
            });
        }

        let next_unlocked = (mission.level_number + 1).max(current_unlocked);
        let first_clear = Stage2Repo::record_quest_pass(
            db,
            user_id,
            &mission.mission_id,
            &req.source_code,
            next_unlocked,
        )
        .await?;

        let xp_awarded = if first_clear {
            let _ = GamificationService::award(
                db,
                user_id,
                mission.xp_reward,
                mission.coin_reward,
                &format!("Cleared Code Quest: {}", mission.title),
                Some(mission.mission_id.clone()),
            )
            .await;
            mission.xp_reward
        } else {
            0
        };

        Ok(CodeQuestRunResponse {
            status: "PASSED".to_string(),
            stdout,
            stderr: String::new(),
            expected_output: mission.expected_output.clone(),
            error_type: None,
            line_number: None,
            feedback: if first_clear {
                format!("Mission Cleared! +{} XP earned.", mission.xp_reward)
            } else {
                "Mission Cleared! Already cleared • Replay".to_string()
            },
            xp_awarded,
            already_completed: !first_clear,
            next_mission_id,
            unlocked_level: next_unlocked,
        })
    }

    fn battle_difficulties() -> Vec<CodeBattleDifficultyConfig> {
        vec![
            CodeBattleDifficultyConfig {
                key: "Easy".to_string(),
                label: "Easy".to_string(),
                duration_seconds: 300, // 05:00
                xp_win: 100,
                xp_draw: 40,
                xp_participation: 15,
                coin_win: 40,
            },
            CodeBattleDifficultyConfig {
                key: "Medium".to_string(),
                label: "Normal".to_string(),
                duration_seconds: 480, // 08:00
                xp_win: 150,
                xp_draw: 60,
                xp_participation: 20,
                coin_win: 60,
            },
            CodeBattleDifficultyConfig {
                key: "Hard".to_string(),
                label: "Hard".to_string(),
                duration_seconds: 600, // 10:00
                xp_win: 225,
                xp_draw: 90,
                xp_participation: 30,
                coin_win: 90,
            },
        ]
    }

    fn battle_problem_catalog() -> Vec<(CodeBattleProblemDto, Vec<CodeBattleTestCase>)> {
        vec![
            (
                CodeBattleProblemDto {
                    problem_id: "reverse-linked-list".to_string(),
                    title: "Reverse Linked List".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Given the head of a singly linked list, reverse the list in-place or by links and return the new head node.".to_string(),
                    examples: vec![
                        CodeBattleExample {
                            input: "head = [1, 2, 3, 4, 5]".to_string(),
                            output: "[5, 4, 3, 2, 1]".to_string(),
                            explanation: Some("Each node's next pointer is reversed so 5 becomes the new head.".to_string()),
                        },
                        CodeBattleExample {
                            input: "head = [1, 2]".to_string(),
                            output: "[2, 1]".to_string(),
                            explanation: None,
                        },
                    ],
                    constraints: vec![
                        "0 <= number of nodes <= 256".to_string(),
                        "-5000 <= Node.val <= 5000".to_string(),
                        "Return None when head is None.".to_string(),
                    ],
                    function_name: "reverse_list".to_string(),
                    helper_definitions: "class ListNode:\n    def __init__(self, val=0, next=None):\n        self.val = val\n        self.next = next".to_string(),
                    starter_code: "def reverse_list(head):\n    # Return the head of the reversed linked list\n    pass\n".to_string(),
                    input_mode: "linked_list".to_string(),
                    sample_count: 2,
                    hidden_count: 2,
                    sample_tests: vec![
                        CodeBattleTestCase { input_json: "[1,2,3,4,5]".to_string(), expected_json: "[5,4,3,2,1]".to_string() },
                        CodeBattleTestCase { input_json: "[1,2]".to_string(), expected_json: "[2,1]".to_string() },
                    ],
                },
                vec![
                    CodeBattleTestCase { input_json: "[]".to_string(), expected_json: "[]".to_string() },
                    CodeBattleTestCase { input_json: "[9,7,3]".to_string(), expected_json: "[3,7,9]".to_string() },
                ],
            ),
            (
                CodeBattleProblemDto {
                    problem_id: "valid-parentheses".to_string(),
                    title: "Valid Parentheses".to_string(),
                    difficulty: "Medium".to_string(),
                    description: "Given a string s containing only '(', ')', '{', '}', '[' and ']', return True if every bracket closes in the correct order.".to_string(),
                    examples: vec![
                        CodeBattleExample {
                            input: "s = \"()[]{}\"".to_string(),
                            output: "True".to_string(),
                            explanation: Some("Every opening bracket matches the right closing bracket.".to_string()),
                        },
                        CodeBattleExample {
                            input: "s = \"(]\"".to_string(),
                            output: "False".to_string(),
                            explanation: None,
                        },
                    ],
                    constraints: vec![
                        "1 <= len(s) <= 1000".to_string(),
                        "Return a Python bool (True or False).".to_string(),
                    ],
                    function_name: "is_valid".to_string(),
                    helper_definitions: String::new(),
                    starter_code: "def is_valid(s):\n    # Return True if parentheses are balanced, else False\n    pass\n".to_string(),
                    input_mode: "string".to_string(),
                    sample_count: 2,
                    hidden_count: 2,
                    sample_tests: vec![
                        CodeBattleTestCase { input_json: "\"()[]{}\"".to_string(), expected_json: "true".to_string() },
                        CodeBattleTestCase { input_json: "\"(]\"".to_string(), expected_json: "false".to_string() },
                    ],
                },
                vec![
                    CodeBattleTestCase { input_json: "\"({[]})\"".to_string(), expected_json: "true".to_string() },
                    CodeBattleTestCase { input_json: "\"(((\"".to_string(), expected_json: "false".to_string() },
                ],
            ),
            (
                CodeBattleProblemDto {
                    problem_id: "longest-unique-substring".to_string(),
                    title: "Longest Unique Substring".to_string(),
                    difficulty: "Hard".to_string(),
                    description: "Given a string s, return the length of the longest contiguous substring without repeating characters.".to_string(),
                    examples: vec![
                        CodeBattleExample {
                            input: "s = \"abcabcbb\"".to_string(),
                            output: "3".to_string(),
                            explanation: Some("The answer is \"abc\", with length 3.".to_string()),
                        },
                        CodeBattleExample {
                            input: "s = \"bbbbb\"".to_string(),
                            output: "1".to_string(),
                            explanation: None,
                        },
                    ],
                    constraints: vec![
                        "0 <= len(s) <= 5000".to_string(),
                        "Use a sliding window for O(n) time.".to_string(),
                    ],
                    function_name: "length_of_longest_substring".to_string(),
                    helper_definitions: String::new(),
                    starter_code: "def length_of_longest_substring(s):\n    # Return an integer length\n    pass\n".to_string(),
                    input_mode: "string".to_string(),
                    sample_count: 2,
                    hidden_count: 2,
                    sample_tests: vec![
                        CodeBattleTestCase { input_json: "\"abcabcbb\"".to_string(), expected_json: "3".to_string() },
                        CodeBattleTestCase { input_json: "\"bbbbb\"".to_string(), expected_json: "1".to_string() },
                    ],
                },
                vec![
                    CodeBattleTestCase { input_json: "\"pwwkew\"".to_string(), expected_json: "3".to_string() },
                    CodeBattleTestCase { input_json: "\"\"".to_string(), expected_json: "0".to_string() },
                ],
            ),
        ]
    }

    pub async fn code_battle_config(
        db: &Database,
        user_id: &str,
    ) -> Result<CodeBattleConfigResponse, AppError> {
        let stats = Stage2Repo::get_battle_stats(db, user_id).await?;
        Ok(CodeBattleConfigResponse {
            language: "Python".to_string(),
            difficulties: Self::battle_difficulties(),
            stats,
        })
    }

    pub async fn start_code_battle(
        db: &Database,
        user_id: &str,
        req: CodeBattleStartRequest,
    ) -> Result<CodeBattleStartResponse, AppError> {
        let raw = req.difficulty.trim().to_lowercase();
        let diff_key = match raw.as_str() {
            "easy" => "Easy",
            "medium" | "normal" => "Medium",
            "hard" => "Hard",
            _ => "Medium",
        };
        let cfg = Self::battle_difficulties()
            .into_iter()
            .find(|d| d.key == diff_key)
            .unwrap();

        let catalog = Self::battle_problem_catalog();
        let (problem, hidden) = catalog
            .into_iter()
            .find(|(p, _)| p.difficulty == diff_key)
            .unwrap();
        let total_cases = (problem.sample_tests.len() + hidden.len()) as i32;

        let now = now_utc();
        let expires_at = now + chrono::Duration::seconds(cfg.duration_seconds);
        let match_id = format!("cb-{}", Uuid::new_v4());

        // Deterministic honest AI rival curve stored on the match record
        let bot_solve_time_secs = match diff_key {
            "Easy" => 155,
            "Medium" => 260,
            _ => 390,
        };
        let bot_tests_passed = match diff_key {
            "Easy" => (total_cases - 1).max(1),
            "Medium" => total_cases,
            _ => (total_cases - 1).max(1),
        };

        let doc = CodeBattleMatchDoc {
            id: match_id.clone(),
            user_id: user_id.to_string(),
            problem_id: problem.problem_id.clone(),
            difficulty: diff_key.to_string(),
            opponent_name: "AlgoNinja".to_string(),
            is_bot: true,
            status: "ACTIVE".to_string(),
            outcome: None,
            started_at: now,
            expires_at,
            duration_seconds: cfg.duration_seconds,
            xp_win: cfg.xp_win,
            xp_draw: cfg.xp_draw,
            xp_participation: cfg.xp_participation,
            coin_win: cfg.coin_win,
            bot_solve_time_secs,
            bot_tests_passed,
            user_tests_passed: 0,
            user_solve_time_secs: None,
            xp_awarded: 0,
            settled_at: None,
        };
        Stage2Repo::insert_battle_match(db, &doc).await?;

        Ok(CodeBattleStartResponse {
            match_id,
            opponent_name: doc.opponent_name,
            is_bot: doc.is_bot,
            difficulty: doc.difficulty,
            duration_seconds: doc.duration_seconds,
            xp_win: doc.xp_win,
            xp_draw: doc.xp_draw,
            started_at_ms: now.timestamp_millis(),
            expires_at_ms: expires_at.timestamp_millis(),
            server_now_ms: now.timestamp_millis(),
            bot_solve_time_secs: doc.bot_solve_time_secs,
            bot_tests_passed: doc.bot_tests_passed,
            problem,
        })
    }

    fn build_battle_harness(
        problem: &CodeBattleProblemDto,
        source_code: &str,
        tests: &[CodeBattleTestCase],
    ) -> (String, usize) {
        let mut prefix = String::from("import json\n");
        if problem.input_mode == "linked_list" {
            prefix.push_str(
                "class ListNode:\n    def __init__(self, val=0, next=None):\n        self.val = val\n        self.next = next\n\n\
def _to_ll(arr):\n    dummy = ListNode(0)\n    cur = dummy\n    for v in arr:\n        cur.next = ListNode(v)\n        cur = cur.next\n    return dummy.next\n\n\
def _from_ll(node):\n    out = []\n    seen = set()\n    cur = node\n    while cur is not None:\n        if id(cur) in seen or len(out) >= 256:\n            raise RuntimeError('Cycle detected in returned linked list')\n        seen.add(id(cur))\n        out.append(cur.val)\n        cur = cur.next\n    return out\n\n",
            );
        }
        let user_line_offset = prefix.lines().count();
        let cases_json = serde_json::to_string(tests).unwrap_or_else(|_| "[]".to_string());
        let call_expr = if problem.input_mode == "linked_list" {
            format!("_from_ll({}(_to_ll(inp)))", problem.function_name)
        } else {
            format!("{}(inp)", problem.function_name)
        };

        let mut script = String::new();
        script.push_str(&prefix);
        script.push_str(source_code);
        script.push_str(&format!(
            "\n\n_cases = json.loads({:?})\n_results = []\nfor _tc in _cases:\n    inp = json.loads(_tc['input_json'])\n    exp = json.loads(_tc['expected_json'])\n    try:\n        act = {call_expr}\n        ok = (act == exp)\n        _results.append({{'passed': ok, 'actual': json.dumps(act)}})\n    except Exception as _e:\n        _results.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_results))\n",
            cases_json
        ));
        (script, user_line_offset)
    }

    pub async fn eval_code_battle(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: CodeBattleEvalRequest,
        is_final: bool,
    ) -> Result<CodeBattleEvalResponse, AppError> {
        let m = Stage2Repo::find_battle_match(db, &req.match_id, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Battle match not found".to_string()))?;
        let (problem, hidden) = Self::battle_problem_catalog()
            .into_iter()
            .find(|(p, _)| p.problem_id == m.problem_id)
            .ok_or_else(|| AppError::NotFound("Problem not found".to_string()))?;

        let sample_count = problem.sample_tests.len();
        let mut tests_to_run = problem.sample_tests.clone();
        if is_final {
            tests_to_run.extend(hidden);
        }
        let total_count = tests_to_run.len();

        let now = now_utc();
        let elapsed_secs = (now - m.started_at).num_seconds().max(0);
        let timed_out = now >= m.expires_at;

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(CodeBattleEvalResponse {
                match_id: m.id,
                is_final: false,
                outcome: None,
                status_label: "Blocked Import".to_string(),
                passed_count: 0,
                total_count,
                solve_time_secs: None,
                bot_tests_passed: m.bot_tests_passed,
                bot_solve_time_secs: m.bot_solve_time_secs,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                xp_awarded: 0,
                tests: Vec::new(),
            });
        }

        let (harness, offset) = Self::build_battle_harness(&problem, &req.source_code, &tests_to_run);
        let (stdout, stderr, exit_code) = Self::run_piston(
            http,
            piston_url,
            "python",
            "3.10.0",
            "solution.py",
            &harness,
            "",
        )
        .await?;

        if !stderr.trim().is_empty() || exit_code != 0 {
            let (err_type, raw_line, feedback) = Self::parse_python_error(&stderr);
            let adj_line = raw_line.map(|ln| (ln - offset as i32).max(1));
            return Ok(CodeBattleEvalResponse {
                match_id: m.id,
                is_final: false,
                outcome: None,
                status_label: err_type.clone().unwrap_or_else(|| "Runtime Error".to_string()),
                passed_count: 0,
                total_count,
                solve_time_secs: None,
                bot_tests_passed: m.bot_tests_passed,
                bot_solve_time_secs: m.bot_solve_time_secs,
                error_type: err_type,
                line_number: adj_line,
                feedback,
                xp_awarded: 0,
                tests: Vec::new(),
            });
        }

        let marker = "__EDUSYNC_JSON__";
        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix(marker))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut test_results = Vec::new();
        let mut passed_count = 0usize;
        for (idx, tc) in tests_to_run.iter().enumerate() {
            let row = parsed_arr.get(idx);
            let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
            if ok {
                passed_count += 1;
            }
            let actual = row
                .and_then(|v| v.get("actual"))
                .and_then(|v| v.as_str())
                .unwrap_or("—")
                .to_string();
            let is_hidden = idx >= sample_count;
            test_results.push(CodeBattleTestResultDto {
                index: idx + 1,
                is_hidden,
                passed: ok,
                input: if is_hidden { String::new() } else { tc.input_json.clone() },
                expected: if is_hidden { String::new() } else { tc.expected_json.clone() },
                actual: if is_hidden { String::new() } else { actual },
            });
        }

        if !is_final {
            return Ok(CodeBattleEvalResponse {
                match_id: m.id,
                is_final: false,
                outcome: None,
                status_label: if passed_count == total_count { "Sample Tests Passed".to_string() } else { "Sample Mismatch".to_string() },
                passed_count,
                total_count,
                solve_time_secs: None,
                bot_tests_passed: m.bot_tests_passed,
                bot_solve_time_secs: m.bot_solve_time_secs,
                error_type: None,
                line_number: None,
                feedback: format!("{passed_count} / {total_count} sample tests passed."),
                xp_awarded: 0,
                tests: test_results,
            });
        }

        let user_passed = passed_count as i32;
        let outcome = if timed_out {
            "TIME_UP"
        } else if user_passed > m.bot_tests_passed
            || (user_passed == m.bot_tests_passed && elapsed_secs < m.bot_solve_time_secs)
        {
            "VICTORY"
        } else if user_passed == m.bot_tests_passed && elapsed_secs == m.bot_solve_time_secs {
            "DRAW"
        } else {
            "DEFEAT"
        };

        let reward_xp = match outcome {
            "VICTORY" => m.xp_win,
            "DRAW" => m.xp_draw,
            _ => m.xp_participation,
        };
        let reward_coins = if outcome == "VICTORY" { m.coin_win } else { 10 };

        let settled_now = Stage2Repo::settle_battle_match_if_active(
            db,
            &m.id,
            user_id,
            outcome,
            user_passed,
            Some(elapsed_secs),
            reward_xp,
        )
        .await?;

        let xp_awarded = if settled_now {
            let _ = GamificationService::award(
                db,
                user_id,
                reward_xp,
                reward_coins,
                &format!("Code Battle ({}): {}", m.difficulty, outcome),
                Some(m.id.clone()),
            )
            .await;
            reward_xp
        } else {
            0
        };

        let feedback = match outcome {
            "VICTORY" => format!("All checks evaluated — you beat {}!", m.opponent_name),
            "DRAW" => "Dead heat! You and your rival tied on score and time.".to_string(),
            "TIME_UP" => "Time expired before submission completed.".to_string(),
            _ => format!("{} finished ahead this round. Review the test breakdown and rematch!", m.opponent_name),
        };

        Ok(CodeBattleEvalResponse {
            match_id: m.id,
            is_final: true,
            outcome: Some(outcome.to_string()),
            status_label: if passed_count == total_count { "Accepted".to_string() } else { "Wrong Answer".to_string() },
            passed_count,
            total_count,
            solve_time_secs: Some(elapsed_secs),
            bot_tests_passed: m.bot_tests_passed,
            bot_solve_time_secs: m.bot_solve_time_secs,
            error_type: None,
            line_number: None,
            feedback,
            xp_awarded,
            tests: test_results,
        })
    }

    pub async fn forfeit_code_battle(
        db: &Database,
        user_id: &str,
        req: CodeBattleForfeitRequest,
    ) -> Result<serde_json::Value, AppError> {
        let _ = Stage2Repo::settle_battle_match_if_active(
            db,
            &req.match_id,
            user_id,
            "FORFEIT",
            0,
            None,
            0,
        )
        .await?;
        Ok(serde_json::json!({ "forfeited": true }))
    }

    fn bug_hunter_catalog() -> Vec<(BugHunterTicketDto, Vec<BugHunterTestCase>)> {
        vec![
            (
                BugHunterTicketDto {
                    bug_id: "find-max".to_string(),
                    title: "Find Maximum Element in Array".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Find and return the largest number in a non-empty list of integers (including all-negative lists).".to_string(),
                    buggy_code: "def find_max(arr):\n    max_val = 0\n    for i in arr:\n        if i < max_val:\n            max_val = i\n    return max_val\n".to_string(),
                    function_name: "find_max".to_string(),
                    sample_input: "[3, 7, 2, 9, 4]".to_string(),
                    expected_output: "9".to_string(),
                    bug_line: 4,
                    hints: vec![
                        "Check the comparison operator inside the loop: `<` finds smaller numbers instead of larger ones.".to_string(),
                        "Initialize `max_val = arr[0]` so negative-only lists like `[-5, -2, -9]` work correctly.".to_string(),
                    ],
                    xp_reward: 50,
                    coin_reward: 20,
                    is_solved: false,
                },
                vec![
                    BugHunterTestCase { input_json: "[3, 7, 2, 9, 4]".to_string(), expected_json: "9".to_string(), label: "Sample".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "[-5, -2, -9]".to_string(), expected_json: "-2".to_string(), label: "All negative".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "[42]".to_string(), expected_json: "42".to_string(), label: "Edge Case #1".to_string(), is_hidden: true },
                ],
            ),
            (
                BugHunterTicketDto {
                    bug_id: "count-vowels".to_string(),
                    title: "Count Vowels in Sentence".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Count total vowel characters (a, e, i, o, u — case insensitive) in a string.".to_string(),
                    buggy_code: "def count_vowels(s):\n    vowels = 'aeiou'\n    count = 0\n    for ch in s:\n        if ch in vowels:\n            count += 2\n    return count\n".to_string(),
                    function_name: "count_vowels".to_string(),
                    sample_input: "'hello world'".to_string(),
                    expected_output: "3".to_string(),
                    bug_line: 6,
                    hints: vec![
                        "Check how much `count` increases for each matching vowel.".to_string(),
                        "Lowercase `ch` with `ch.lower()` so uppercase vowels are counted too.".to_string(),
                    ],
                    xp_reward: 50,
                    coin_reward: 20,
                    is_solved: false,
                },
                vec![
                    BugHunterTestCase { input_json: "\"hello world\"".to_string(), expected_json: "3".to_string(), label: "Sample".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "\"AEIOU\"".to_string(), expected_json: "5".to_string(), label: "Uppercase".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "\"rhythm\"".to_string(), expected_json: "0".to_string(), label: "Edge Case #1".to_string(), is_hidden: true },
                ],
            ),
            (
                BugHunterTicketDto {
                    bug_id: "palindrome-check".to_string(),
                    title: "Palindrome Checker".to_string(),
                    difficulty: "Medium".to_string(),
                    description: "Return True if a string reads the same forwards and backwards (ignoring case and spaces).".to_string(),
                    buggy_code: "def is_palindrome(s):\n    cleaned = s.replace(' ', '')\n    return cleaned == cleaned[1:]\n".to_string(),
                    function_name: "is_palindrome".to_string(),
                    sample_input: "'Race car'".to_string(),
                    expected_output: "True".to_string(),
                    bug_line: 3,
                    hints: vec![
                        "Convert the cleaned string to lowercase using `.lower()`.".to_string(),
                        "Reverse a Python string using slice `[::-1]`, not `[1:]`.".to_string(),
                    ],
                    xp_reward: 75,
                    coin_reward: 30,
                    is_solved: false,
                },
                vec![
                    BugHunterTestCase { input_json: "\"Race car\"".to_string(), expected_json: "true".to_string(), label: "Sample".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "\"hello\"".to_string(), expected_json: "false".to_string(), label: "Non-palindrome".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "\"Never odd or even\"".to_string(), expected_json: "true".to_string(), label: "Edge Case #1".to_string(), is_hidden: true },
                ],
            ),
            (
                BugHunterTicketDto {
                    bug_id: "second-largest".to_string(),
                    title: "Second Largest Unique Value".to_string(),
                    difficulty: "Hard".to_string(),
                    description: "Return the second largest distinct integer in a list, or None if fewer than 2 distinct values exist.".to_string(),
                    buggy_code: "def second_largest(nums):\n    nums.sort()\n    return nums[-2]\n".to_string(),
                    function_name: "second_largest".to_string(),
                    sample_input: "[5, 5, 3, 1]".to_string(),
                    expected_output: "3".to_string(),
                    bug_line: 2,
                    hints: vec![
                        "Remove duplicates first using `set(nums)` before sorting.".to_string(),
                        "Return `None` if `len(unique) < 2`.".to_string(),
                    ],
                    xp_reward: 110,
                    coin_reward: 45,
                    is_solved: false,
                },
                vec![
                    BugHunterTestCase { input_json: "[5, 5, 3, 1]".to_string(), expected_json: "3".to_string(), label: "Sample".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "[7, 7, 7]".to_string(), expected_json: "null".to_string(), label: "All equal".to_string(), is_hidden: false },
                    BugHunterTestCase { input_json: "[-10, -2, -5]".to_string(), expected_json: "-5".to_string(), label: "Edge Case #1".to_string(), is_hidden: true },
                ],
            ),
        ]
    }

    pub async fn list_bug_tickets(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<BugHunterTicketDto>, AppError> {
        let solved = Stage2Repo::get_bug_progress(db, user_id)
            .await?
            .map(|p| p.solved_bugs)
            .unwrap_or_default();
        Ok(Self::bug_hunter_catalog()
            .into_iter()
            .map(|(mut t, _)| {
                t.is_solved = solved.iter().any(|id| id == &t.bug_id);
                t
            })
            .collect())
    }

    pub async fn verify_bug_fix(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: BugHunterVerifyRequest,
    ) -> Result<BugHunterVerifyResponse, AppError> {
        let (ticket, cases) = Self::bug_hunter_catalog()
            .into_iter()
            .find(|(t, _)| t.bug_id == req.bug_id.trim())
            .ok_or_else(|| AppError::NotFound("Bug ticket not found".to_string()))?;

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(BugHunterVerifyResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                tests: Vec::new(),
            });
        }

        let prefix = "import json\n";
        let offset = 1usize;
        let cases_json = serde_json::to_string(&cases).unwrap_or_else(|_| "[]".to_string());
        let harness = format!(
            "{prefix}{}\n\n_cases = json.loads({:?})\n_res = []\nfor _tc in _cases:\n    inp = json.loads(_tc['input_json'])\n    exp = json.loads(_tc['expected_json'])\n    try:\n        act = {}(inp)\n        _res.append({{'passed': (act == exp), 'actual': json.dumps(act)}})\n    except Exception as _e:\n        _res.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
            req.source_code, cases_json, ticket.function_name
        );

        let (stdout, stderr, exit_code) = Self::run_piston(
            http,
            piston_url,
            "python",
            "3.10.0",
            "patch.py",
            &harness,
            "",
        )
        .await?;

        if !stderr.trim().is_empty() || exit_code != 0 {
            let (err_type, raw_line, feedback) = Self::parse_python_error(&stderr);
            return Ok(BugHunterVerifyResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - offset as i32).max(1)),
                feedback,
                tests: Vec::new(),
            });
        }

        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix("__EDUSYNC_JSON__"))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut results = Vec::new();
        let mut passed_count = 0usize;
        for (idx, tc) in cases.iter().enumerate() {
            let row = parsed_arr.get(idx);
            let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
            if ok {
                passed_count += 1;
            }
            let actual = row
                .and_then(|v| v.get("actual"))
                .and_then(|v| v.as_str())
                .unwrap_or("—")
                .to_string();
            results.push(BugHunterTestResultDto {
                index: idx + 1,
                label: tc.label.clone(),
                is_hidden: tc.is_hidden,
                passed: ok,
                input: if tc.is_hidden { String::new() } else { tc.input_json.clone() },
                expected: if tc.is_hidden { String::new() } else { tc.expected_json.clone() },
                actual: if tc.is_hidden { String::new() } else { actual },
            });
        }

        if passed_count == cases.len() {
            let first = Stage2Repo::record_bug_solve(db, user_id, &ticket.bug_id).await?;
            let xp_awarded = if first {
                let _ = GamificationService::award(
                    db,
                    user_id,
                    ticket.xp_reward,
                    ticket.coin_reward,
                    &format!("Fixed Bug Hunter ticket: {}", ticket.title),
                    Some(ticket.bug_id.clone()),
                )
                .await;
                ticket.xp_reward
            } else {
                0
            };
            Ok(BugHunterVerifyResponse {
                status: "PASSED".to_string(),
                passed_count,
                total_count: cases.len(),
                xp_awarded,
                already_solved: !first,
                error_type: None,
                line_number: None,
                feedback: if first {
                    format!("Bug Fixed! +{} XP earned.", ticket.xp_reward)
                } else {
                    "Already solved • Replay passed!".to_string()
                },
                tests: results,
            })
        } else {
            Ok(BugHunterVerifyResponse {
                status: "FAILED".to_string(),
                passed_count,
                total_count: cases.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: None,
                line_number: None,
                feedback: format!("{passed_count} / {} tests passed. Inspect the failing case below.", cases.len()),
                tests: results,
            })
        }
    }

    fn boss_battle_catalog() -> Vec<(BossBattleDto, Vec<BossTestCase>)> {
        vec![
            (
                BossBattleDto {
                    boss_id: "boss-second-largest".to_string(),
                    tag: "ACTIVE RAID".to_string(),
                    title: "Sentinel of Arrays".to_string(),
                    challenge_title: "Second Largest Element".to_string(),
                    difficulty: "Medium".to_string(),
                    description: "Implement find_second_largest(arr) to return the second largest distinct integer in the list.".to_string(),
                    edge_case_notes: "Ignore duplicate maximum values, handle all-negative lists, and return None when fewer than 2 distinct numbers exist (including single-element or empty lists).".to_string(),
                    sample_input: "[4, 7, 2, 9, 1]".to_string(),
                    sample_expected: "7".to_string(),
                    starter_code: "def find_second_largest(arr):\n    # Return the second largest distinct value, or None if fewer than 2\n    pass\n".to_string(),
                    function_name: "find_second_largest".to_string(),
                    hints: vec![
                        "Use set(arr) to remove duplicate numbers before comparing.".to_string(),
                        "If fewer than 2 distinct values remain, return None.".to_string(),
                        "Sort the unique values and return index -2 (or track top two values in one pass).".to_string(),
                    ],
                    max_hp: 100,
                    current_hp: 100,
                    damage_per_test: 20,
                    total_tests: 5,
                    passed_count: 0,
                    best_passed_count: 0,
                    xp_reward: 250,
                    coin_reward: 100,
                    is_defeated: false,
                    unlocked: true,
                    last_draft: None,
                    best_code: None,
                },
                vec![
                    BossTestCase { input_json: "[4, 7, 2, 9, 1]".to_string(), expected_json: "7".to_string(), label: "Sample Strike".to_string(), is_hidden: false },
                    BossTestCase { input_json: "[5, 9, 9, 3]".to_string(), expected_json: "5".to_string(), label: "Hidden Strike #2".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[-10, -3, -20, -3]".to_string(), expected_json: "-10".to_string(), label: "Hidden Strike #3".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[8, 8, 8]".to_string(), expected_json: "null".to_string(), label: "Hidden Strike #4".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[42]".to_string(), expected_json: "null".to_string(), label: "Hidden Strike #5".to_string(), is_hidden: true },
                ],
            ),
            (
                BossBattleDto {
                    boss_id: "boss-first-unique".to_string(),
                    tag: "WEEKLY BOSS".to_string(),
                    title: "Cipher Keeper".to_string(),
                    challenge_title: "First Unique Character".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Implement first_unique_char(s) to return the 0-based index of the first character that appears exactly once.".to_string(),
                    edge_case_notes: "Return -1 if every character repeats or if the string is empty.".to_string(),
                    sample_input: "\"edusync\"".to_string(),
                    sample_expected: "0".to_string(),
                    starter_code: "def first_unique_char(s):\n    # Return index of first non-repeating character, or -1 if none\n    pass\n".to_string(),
                    function_name: "first_unique_char".to_string(),
                    hints: vec![
                        "Count how many times each character appears using a dictionary.".to_string(),
                        "Loop over s with enumerate(s) and return the first index whose count is 1.".to_string(),
                        "Return -1 after the loop finishes if no unique character was found.".to_string(),
                    ],
                    max_hp: 100,
                    current_hp: 100,
                    damage_per_test: 20,
                    total_tests: 5,
                    passed_count: 0,
                    best_passed_count: 0,
                    xp_reward: 180,
                    coin_reward: 70,
                    is_defeated: false,
                    unlocked: true,
                    last_draft: None,
                    best_code: None,
                },
                vec![
                    BossTestCase { input_json: "\"edusync\"".to_string(), expected_json: "0".to_string(), label: "Sample Strike".to_string(), is_hidden: false },
                    BossTestCase { input_json: "\"leetcode\"".to_string(), expected_json: "0".to_string(), label: "Hidden Strike #2".to_string(), is_hidden: true },
                    BossTestCase { input_json: "\"loveleetcode\"".to_string(), expected_json: "2".to_string(), label: "Hidden Strike #3".to_string(), is_hidden: true },
                    BossTestCase { input_json: "\"aabbcc\"".to_string(), expected_json: "-1".to_string(), label: "Hidden Strike #4".to_string(), is_hidden: true },
                    BossTestCase { input_json: "\"\"".to_string(), expected_json: "-1".to_string(), label: "Hidden Strike #5".to_string(), is_hidden: true },
                ],
            ),
            (
                BossBattleDto {
                    boss_id: "boss-merge-intervals".to_string(),
                    tag: "RAID BOSS".to_string(),
                    title: "Chronos Warden".to_string(),
                    challenge_title: "Merge Overlapping Intervals".to_string(),
                    difficulty: "Hard".to_string(),
                    description: "Implement merge_intervals(intervals) to combine all overlapping [start, end] ranges into sorted non-overlapping intervals.".to_string(),
                    edge_case_notes: "Input intervals may be unsorted or touch at endpoints (e.g., [1, 4] and [4, 5] merge to [1, 5]). Return [] for an empty list.".to_string(),
                    sample_input: "[[1, 3], [2, 6], [8, 10], [15, 18]]".to_string(),
                    sample_expected: "[[1, 6], [8, 10], [15, 18]]".to_string(),
                    starter_code: "def merge_intervals(intervals):\n    # Return sorted list of merged non-overlapping [start, end] intervals\n    pass\n".to_string(),
                    function_name: "merge_intervals".to_string(),
                    hints: vec![
                        "Handle empty input first: if not intervals: return [].".to_string(),
                        "Sort intervals by their start coordinate: intervals.sort(key=lambda x: x[0]).".to_string(),
                        "Compare each interval's start with merged[-1][1] and extend with max(end) when overlapping.".to_string(),
                    ],
                    max_hp: 100,
                    current_hp: 100,
                    damage_per_test: 20,
                    total_tests: 5,
                    passed_count: 0,
                    best_passed_count: 0,
                    xp_reward: 350,
                    coin_reward: 140,
                    is_defeated: false,
                    unlocked: false,
                    last_draft: None,
                    best_code: None,
                },
                vec![
                    BossTestCase { input_json: "[[1, 3], [2, 6], [8, 10], [15, 18]]".to_string(), expected_json: "[[1, 6], [8, 10], [15, 18]]".to_string(), label: "Sample Strike".to_string(), is_hidden: false },
                    BossTestCase { input_json: "[[1, 4], [4, 5]]".to_string(), expected_json: "[[1, 5]]".to_string(), label: "Hidden Strike #2".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[[5, 7], [1, 3], [2, 6]]".to_string(), expected_json: "[[1, 7]]".to_string(), label: "Hidden Strike #3".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[[1, 2]]".to_string(), expected_json: "[[1, 2]]".to_string(), label: "Hidden Strike #4".to_string(), is_hidden: true },
                    BossTestCase { input_json: "[]".to_string(), expected_json: "[]".to_string(), label: "Hidden Strike #5".to_string(), is_hidden: true },
                ],
            ),
        ]
    }

    pub async fn list_bosses(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<BossBattleDto>, AppError> {
        let progress = Stage2Repo::get_boss_progress(db, user_id).await?;
        let active_defeated = progress
            .as_ref()
            .and_then(|p| p.bosses.get("boss-second-largest"))
            .map(|e| e.is_defeated)
            .unwrap_or(false);

        Ok(Self::boss_battle_catalog()
            .into_iter()
            .map(|(mut b, _)| {
                if let Some(entry) = progress.as_ref().and_then(|p| p.bosses.get(&b.boss_id)) {
                    b.current_hp = entry.current_hp;
                    b.passed_count = entry.passed_count;
                    b.best_passed_count = entry.best_passed_count;
                    b.is_defeated = entry.is_defeated;
                    b.last_draft = entry.last_draft.clone();
                    b.best_code = entry.best_code.clone();
                }
                if b.boss_id == "boss-merge-intervals" {
                    b.unlocked = active_defeated;
                }
                b
            })
            .collect())
    }

    pub async fn save_boss_draft(
        db: &Database,
        user_id: &str,
        req: BossBattleDraftRequest,
    ) -> Result<(), AppError> {
        Stage2Repo::upsert_boss_draft(db, user_id, req.boss_id.trim(), &req.source_code).await
    }

    pub async fn execute_boss_action(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: BossBattleActionRequest,
        sample_only: bool,
    ) -> Result<BossBattleActionResponse, AppError> {
        let catalog = Self::boss_battle_catalog();
        let pos = catalog
            .iter()
            .position(|(b, _)| b.boss_id == req.boss_id.trim())
            .ok_or_else(|| AppError::NotFound("Boss raid not found".to_string()))?;
        let next_boss_id = catalog.get(pos + 1).map(|(b, _)| b.boss_id.clone());
        let (boss, all_cases) = &catalog[pos];

        let prev_progress = Stage2Repo::get_boss_progress(db, user_id).await?;
        let prev_entry = prev_progress
            .as_ref()
            .and_then(|p| p.bosses.get(&boss.boss_id));
        let prev_hp = prev_entry.map(|e| e.current_hp).unwrap_or(boss.max_hp);
        let already_defeated = prev_entry.map(|e| e.is_defeated).unwrap_or(false);

        let cases_to_run: Vec<BossTestCase> = if sample_only {
            all_cases.iter().filter(|c| !c.is_hidden).cloned().collect()
        } else {
            all_cases.clone()
        };

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(BossBattleActionResponse {
                status: "ERROR".to_string(),
                previous_hp: prev_hp,
                new_hp: prev_hp,
                max_hp: boss.max_hp,
                damage_dealt: 0,
                passed_count: 0,
                total_count: cases_to_run.len(),
                is_defeated: already_defeated,
                already_defeated,
                xp_awarded: 0,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                next_boss_id,
                tests: Vec::new(),
            });
        }

        let prefix = "import json\n";
        let offset = 1usize;
        let cases_json = serde_json::to_string(&cases_to_run).unwrap_or_else(|_| "[]".to_string());
        let harness = format!(
            "{prefix}{}\n\n_cases = json.loads({:?})\n_res = []\nfor _tc in _cases:\n    inp = json.loads(_tc['input_json'])\n    exp = json.loads(_tc['expected_json'])\n    try:\n        act = {}(inp)\n        _res.append({{'passed': (act == exp), 'actual': json.dumps(act)}})\n    except Exception as _e:\n        _res.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
            req.source_code, cases_json, boss.function_name
        );

        let (stdout, stderr, exit_code) = Self::run_piston(
            http,
            piston_url,
            "python",
            "3.10.0",
            "boss_raid.py",
            &harness,
            "",
        )
        .await?;

        if !stderr.trim().is_empty() || exit_code != 0 {
            let (err_type, raw_line, feedback) = Self::parse_python_error(&stderr);
            return Ok(BossBattleActionResponse {
                status: "ERROR".to_string(),
                previous_hp: prev_hp,
                new_hp: prev_hp,
                max_hp: boss.max_hp,
                damage_dealt: 0,
                passed_count: 0,
                total_count: cases_to_run.len(),
                is_defeated: already_defeated,
                already_defeated,
                xp_awarded: 0,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - offset as i32).max(1)),
                feedback,
                next_boss_id,
                tests: Vec::new(),
            });
        }

        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix("__EDUSYNC_JSON__"))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut results = Vec::new();
        let mut passed_count = 0usize;
        for (idx, tc) in cases_to_run.iter().enumerate() {
            let row = parsed_arr.get(idx);
            let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
            if ok {
                passed_count += 1;
            }
            let actual = row
                .and_then(|v| v.get("actual"))
                .and_then(|v| v.as_str())
                .unwrap_or("—")
                .to_string();
            results.push(BossStrikeResultDto {
                index: idx + 1,
                label: tc.label.clone(),
                is_hidden: tc.is_hidden,
                passed: ok,
                damage_dealt: if !sample_only && ok { boss.damage_per_test } else { 0 },
                input: if tc.is_hidden { String::new() } else { tc.input_json.clone() },
                expected: if tc.is_hidden { String::new() } else { tc.expected_json.clone() },
                actual: if tc.is_hidden { String::new() } else { actual },
            });
        }

        if sample_only {
            let ok = passed_count == cases_to_run.len();
            return Ok(BossBattleActionResponse {
                status: if ok { "SAMPLE_PASSED".to_string() } else { "SAMPLE_FAILED".to_string() },
                previous_hp: prev_hp,
                new_hp: prev_hp,
                max_hp: boss.max_hp,
                damage_dealt: 0,
                passed_count,
                total_count: cases_to_run.len(),
                is_defeated: already_defeated,
                already_defeated,
                xp_awarded: 0,
                error_type: None,
                line_number: None,
                feedback: if ok {
                    "Sample check passed! Tap Attack Boss to run all 5 strikes.".to_string()
                } else {
                    "Sample output didn't match expected value. Review the comparison below.".to_string()
                },
                next_boss_id,
                tests: results,
            });
        }

        let (recorded_prev_hp, new_hp, defeated_now, award_xp_now) = Stage2Repo::record_boss_attack(
            db,
            user_id,
            &boss.boss_id,
            boss.max_hp,
            boss.damage_per_test,
            passed_count,
            all_cases.len(),
            &req.source_code,
        )
        .await?;

        let xp_awarded = if award_xp_now {
            let _ = GamificationService::award(
                db,
                user_id,
                boss.xp_reward,
                boss.coin_reward,
                &format!("Defeated Boss Raid: {}", boss.title),
                Some(boss.boss_id.clone()),
            )
            .await;
            boss.xp_reward
        } else {
            0
        };

        let strike_damage = (passed_count as i32) * boss.damage_per_test;
        let status = if passed_count == all_cases.len() {
            "VICTORY"
        } else if passed_count > 0 {
            "PARTIAL_DAMAGE"
        } else {
            "FAILED"
        };

        let feedback = match status {
            "VICTORY" => {
                if award_xp_now {
                    format!("Boss Defeated! +{} XP earned.", boss.xp_reward)
                } else {
                    "Already defeated • Replay cleared!".to_string()
                }
            }
            "PARTIAL_DAMAGE" => format!(
                "Boss Hit! {} / {} Strikes Landed ({} HP dealt)",
                passed_count,
                all_cases.len(),
                strike_damage
            ),
            _ => "Attack Missed (0 / 5 Passed)".to_string(),
        };

        Ok(BossBattleActionResponse {
            status: status.to_string(),
            previous_hp: recorded_prev_hp,
            new_hp,
            max_hp: boss.max_hp,
            damage_dealt: strike_damage,
            passed_count,
            total_count: all_cases.len(),
            is_defeated: defeated_now,
            already_defeated,
            xp_awarded,
            error_type: None,
            line_number: None,
            feedback,
            next_boss_id,
            tests: results,
        })
    }

    fn detect_unsafe_js(code: &str) -> Option<String> {
        let lower = code.to_lowercase();
        let blocked = [
            "require(", "import ", "child_process", "process.", "fs.", "fetch(", "xmlhttprequest", "eval(", "new function(",
        ];
        for tok in blocked {
            if lower.contains(tok) {
                return Some(format!("Restricted JavaScript API detected (`{tok}`). Pure algorithm code only."));
            }
        }
        None
    }

    fn arena_catalog() -> Vec<(ArenaProblemDto, Vec<ArenaTestCase>)> {
        let mut two_sum_starter = std::collections::HashMap::new();
        two_sum_starter.insert(
            "python".to_string(),
            "def twoSum(nums, target):\n    # Return indices [i, j] such that nums[i] + nums[j] == target\n    pass\n".to_string(),
        );
        two_sum_starter.insert(
            "javascript".to_string(),
            "function twoSum(nums, target) {\n    // Return indices [i, j] such that nums[i] + nums[j] === target\n    return [];\n}\n".to_string(),
        );

        let mut rev_starter = std::collections::HashMap::new();
        rev_starter.insert(
            "python".to_string(),
            "def reverseString(s):\n    # Return the reversed string\n    pass\n".to_string(),
        );
        rev_starter.insert(
            "javascript".to_string(),
            "function reverseString(s) {\n    // Return the reversed string\n    return \"\";\n}\n".to_string(),
        );

        let mut fact_starter = std::collections::HashMap::new();
        fact_starter.insert(
            "python".to_string(),
            "def factorial(n):\n    # Return n! for non-negative integer n\n    pass\n".to_string(),
        );
        fact_starter.insert(
            "javascript".to_string(),
            "function factorial(n) {\n    // Return n! for non-negative integer n\n    return 1;\n}\n".to_string(),
        );

        let mut sub_starter = std::collections::HashMap::new();
        sub_starter.insert(
            "python".to_string(),
            "def maxSubArray(nums):\n    # Return the largest contiguous subarray sum\n    pass\n".to_string(),
        );
        sub_starter.insert(
            "javascript".to_string(),
            "function maxSubArray(nums) {\n    // Return the largest contiguous subarray sum\n    return 0;\n}\n".to_string(),
        );

        vec![
            (
                ArenaProblemDto {
                    problem_id: "two-sum".to_string(),
                    title: "Two Sum".to_string(),
                    difficulty: "Easy".to_string(),
                    xp_reward: 100,
                    coin_reward: 50,
                    description: "Given a list of integers nums and an integer target, return the indices [i, j] of two distinct numbers that add up to target.".to_string(),
                    constraints: vec![
                        "Do not use the same element twice (i != j).".to_string(),
                        "Exactly one valid answer exists for each input.".to_string(),
                        "Return the pair in ascending index order [i, j].".to_string(),
                    ],
                    examples: vec![
                        ArenaExample {
                            input: "nums = [2, 7, 11, 15], target = 9".to_string(),
                            output: "[0, 1]".to_string(),
                            explanation: Some("nums[0] + nums[1] = 2 + 7 = 9.".to_string()),
                        },
                        ArenaExample {
                            input: "nums = [3, 2, 4], target = 6".to_string(),
                            output: "[1, 2]".to_string(),
                            explanation: None,
                        },
                    ],
                    supported_languages: vec!["python".to_string(), "javascript".to_string()],
                    starter_code_by_lang: two_sum_starter,
                    function_name: "twoSum".to_string(),
                    hints: vec![
                        "Store each number's index in a dictionary / Map as you scan the list.".to_string(),
                        "For each element x, compute complement = target - x and check if it was seen before.".to_string(),
                    ],
                    sample_count: 2,
                    hidden_count: 2,
                    is_solved: false,
                },
                vec![
                    ArenaTestCase { args_json: "[[2, 7, 11, 15], 9]".to_string(), expected_json: "[0, 1]".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[[3, 2, 4], 6]".to_string(), expected_json: "[1, 2]".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[[3, 3], 6]".to_string(), expected_json: "[0, 1]".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    ArenaTestCase { args_json: "[[-3, 4, 3, 90], 0]".to_string(), expected_json: "[0, 2]".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
            ),
            (
                ArenaProblemDto {
                    problem_id: "reverse-string".to_string(),
                    title: "Reverse String".to_string(),
                    difficulty: "Easy".to_string(),
                    xp_reward: 75,
                    coin_reward: 35,
                    description: "Write a function that accepts a string s and returns a new string with all characters in reverse order.".to_string(),
                    constraints: vec![
                        "Preserve character casing exactly.".to_string(),
                        "Handle empty strings safely.".to_string(),
                    ],
                    examples: vec![
                        ArenaExample {
                            input: "s = \"hello\"".to_string(),
                            output: "\"olleh\"".to_string(),
                            explanation: None,
                        },
                        ArenaExample {
                            input: "s = \"Hannah\"".to_string(),
                            output: "\"hannaH\"".to_string(),
                            explanation: None,
                        },
                    ],
                    supported_languages: vec!["python".to_string(), "javascript".to_string()],
                    starter_code_by_lang: rev_starter,
                    function_name: "reverseString".to_string(),
                    hints: vec![
                        "In Python, slice with step -1: s[::-1].".to_string(),
                        "In JavaScript, split into characters, reverse, and join back.".to_string(),
                    ],
                    sample_count: 2,
                    hidden_count: 2,
                    is_solved: false,
                },
                vec![
                    ArenaTestCase { args_json: "[\"hello\"]".to_string(), expected_json: "\"olleh\"".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[\"Hannah\"]".to_string(), expected_json: "\"hannaH\"".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[\"a\"]".to_string(), expected_json: "\"a\"".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    ArenaTestCase { args_json: "[\"\"]".to_string(), expected_json: "\"\"".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
            ),
            (
                ArenaProblemDto {
                    problem_id: "factorial".to_string(),
                    title: "Factorial".to_string(),
                    difficulty: "Medium".to_string(),
                    xp_reward: 120,
                    coin_reward: 60,
                    description: "Given a non-negative integer n, return n! (the product of all positive integers up to n).".to_string(),
                    constraints: vec![
                        "0 <= n <= 15".to_string(),
                        "By definition, factorial(0) == 1.".to_string(),
                    ],
                    examples: vec![
                        ArenaExample {
                            input: "n = 5".to_string(),
                            output: "120".to_string(),
                            explanation: Some("5 * 4 * 3 * 2 * 1 = 120.".to_string()),
                        },
                        ArenaExample {
                            input: "n = 3".to_string(),
                            output: "6".to_string(),
                            explanation: None,
                        },
                    ],
                    supported_languages: vec!["python".to_string(), "javascript".to_string()],
                    starter_code_by_lang: fact_starter,
                    function_name: "factorial".to_string(),
                    hints: vec![
                        "Base case: when n <= 1, return 1.".to_string(),
                        "Recursive step: return n * factorial(n - 1) (or multiply in a loop from 2 to n).".to_string(),
                    ],
                    sample_count: 2,
                    hidden_count: 2,
                    is_solved: false,
                },
                vec![
                    ArenaTestCase { args_json: "[5]".to_string(), expected_json: "120".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[3]".to_string(), expected_json: "6".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[0]".to_string(), expected_json: "1".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    ArenaTestCase { args_json: "[7]".to_string(), expected_json: "5040".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
            ),
            (
                ArenaProblemDto {
                    problem_id: "max-subarray".to_string(),
                    title: "Maximum Subarray".to_string(),
                    difficulty: "Hard".to_string(),
                    xp_reward: 180,
                    coin_reward: 85,
                    description: "Given an integer array nums, find the contiguous non-empty subarray with the largest sum and return its sum.".to_string(),
                    constraints: vec![
                        "1 <= len(nums) <= 10000".to_string(),
                        "Array may contain all negative integers.".to_string(),
                    ],
                    examples: vec![
                        ArenaExample {
                            input: "nums = [-2, 1, -3, 4, -1, 2, 1, -5, 4]".to_string(),
                            output: "6".to_string(),
                            explanation: Some("Subarray [4, -1, 2, 1] has the largest sum 6.".to_string()),
                        },
                        ArenaExample {
                            input: "nums = [1]".to_string(),
                            output: "1".to_string(),
                            explanation: None,
                        },
                    ],
                    supported_languages: vec!["python".to_string(), "javascript".to_string()],
                    starter_code_by_lang: sub_starter,
                    function_name: "maxSubArray".to_string(),
                    hints: vec![
                        "Initialize both current and best sums to nums[0] so all-negative lists work.".to_string(),
                        "At each element x: cur = max(x, cur + x) and best = max(best, cur).".to_string(),
                    ],
                    sample_count: 2,
                    hidden_count: 2,
                    is_solved: false,
                },
                vec![
                    ArenaTestCase { args_json: "[[-2, 1, -3, 4, -1, 2, 1, -5, 4]]".to_string(), expected_json: "6".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[[1]]".to_string(), expected_json: "1".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    ArenaTestCase { args_json: "[[-5, -2, -9]]".to_string(), expected_json: "-2".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    ArenaTestCase { args_json: "[[5, 4, -1, 7, 8]]".to_string(), expected_json: "23".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
            ),
        ]
    }

    pub async fn list_arena_problems(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<ArenaProblemDto>, AppError> {
        let solved = Stage2Repo::list_solved_ids(db, user_id).await?;
        Ok(Self::arena_catalog()
            .into_iter()
            .map(|(mut p, _)| {
                p.is_solved = solved.iter().any(|id| id == &p.problem_id);
                p
            })
            .collect())
    }

    pub async fn judge_arena_problem(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: ArenaJudgeRequest,
        sample_only: bool,
    ) -> Result<ArenaJudgeResponse, AppError> {
        let catalog = Self::arena_catalog();
        let pos = catalog
            .iter()
            .position(|(p, _)| p.problem_id == req.problem_id.trim())
            .ok_or_else(|| AppError::NotFound("Arena problem not found".to_string()))?;
        let next_problem_id = catalog.get(pos + 1).map(|(p, _)| p.problem_id.clone());
        let (problem, all_cases) = &catalog[pos];

        let lang = match req.language.trim().to_lowercase().as_str() {
            "python" | "py" => "python",
            "javascript" | "js" => "javascript",
            other => {
                return Err(AppError::BadRequest(format!(
                    "Unsupported Arena language: {other}"
                )));
            }
        };

        let cases_to_run: Vec<ArenaTestCase> = if sample_only {
            all_cases.iter().filter(|c| !c.is_hidden).cloned().collect()
        } else {
            all_cases.clone()
        };

        let unsafe_msg = if lang == "python" {
            Self::detect_unsafe_python(&req.source_code)
        } else {
            Self::detect_unsafe_js(&req.source_code)
        };
        if let Some(msg) = unsafe_msg {
            return Ok(ArenaJudgeResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases_to_run.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                next_problem_id,
                tests: Vec::new(),
            });
        }

        let cases_json = serde_json::to_string(&cases_to_run).unwrap_or_else(|_| "[]".to_string());
        let (piston_lang, version, filename, harness, offset) = if lang == "python" {
            let prefix = "import json\n";
            let script = format!(
                "{prefix}{}\n\n_cases = json.loads({:?})\n_res = []\nfor _tc in _cases:\n    args = json.loads(_tc['args_json'])\n    exp = json.loads(_tc['expected_json'])\n    try:\n        act = {}(*args)\n        _res.append({{'passed': (act == exp), 'actual': json.dumps(act)}})\n    except Exception as _e:\n        _res.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
                req.source_code, cases_json, problem.function_name
            );
            ("python", "3.10.0", "solution.py", script, 1usize)
        } else {
            let script = format!(
                "{}\n\nconst _cases = JSON.parse({});\nconst _res = [];\nfor (const _tc of _cases) {{\n  const args = JSON.parse(_tc.args_json);\n  const exp = JSON.parse(_tc.expected_json);\n  try {{\n    const act = {}(...args);\n    _res.push({{ passed: JSON.stringify(act) === JSON.stringify(exp), actual: JSON.stringify(act) }});\n  }} catch (e) {{\n    _res.push({{ passed: false, actual: (e && e.name ? e.name : 'Error') + ': ' + (e && e.message ? e.message : String(e)) }});\n  }}\n}}\nconsole.log('__EDUSYNC_JSON__' + JSON.stringify(_res));\n",
                req.source_code,
                serde_json::to_string(&cases_json).unwrap_or_else(|_| "\"[]\"".to_string()),
                problem.function_name
            );
            ("javascript", "18.15.0", "solution.js", script, 0usize)
        };

        let (stdout, stderr, exit_code) = Self::run_piston(
            http,
            piston_url,
            piston_lang,
            version,
            filename,
            &harness,
            "",
        )
        .await?;

        if !stderr.trim().is_empty() || exit_code != 0 {
            let (err_type, raw_line, feedback) = if lang == "python" {
                Self::parse_python_error(&stderr)
            } else {
                (Some("RuntimeError".to_string()), None, stderr.lines().take(3).collect::<Vec<_>>().join(" "))
            };
            return Ok(ArenaJudgeResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases_to_run.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - offset as i32).max(1)),
                feedback,
                next_problem_id,
                tests: Vec::new(),
            });
        }

        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix("__EDUSYNC_JSON__"))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut results = Vec::new();
        let mut passed_count = 0usize;
        for (idx, tc) in cases_to_run.iter().enumerate() {
            let row = parsed_arr.get(idx);
            let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
            if ok {
                passed_count += 1;
            }
            let actual = row
                .and_then(|v| v.get("actual"))
                .and_then(|v| v.as_str())
                .unwrap_or("—")
                .to_string();
            results.push(ArenaTestResultDto {
                index: idx + 1,
                label: tc.label.clone(),
                is_hidden: tc.is_hidden,
                passed: ok,
                input: if tc.is_hidden { String::new() } else { tc.args_json.clone() },
                expected: if tc.is_hidden { String::new() } else { tc.expected_json.clone() },
                actual: if tc.is_hidden { String::new() } else { actual },
            });
        }

        if sample_only {
            let ok = passed_count == cases_to_run.len();
            return Ok(ArenaJudgeResponse {
                status: if ok { "SAMPLE_PASSED".to_string() } else { "FAILED".to_string() },
                passed_count,
                total_count: cases_to_run.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: None,
                line_number: None,
                feedback: if ok {
                    format!("Sample Cases Passed ({passed_count} / {}). Tap Submit to run hidden test cases & claim XP.", cases_to_run.len())
                } else {
                    format!("Wrong Answer ({passed_count} / {} Sample Cases Passed)", cases_to_run.len())
                },
                next_problem_id,
                tests: results,
            });
        }

        if passed_count == all_cases.len() {
            let first = Stage2Repo::record_solve_if_first(
                db,
                &CodeSolveDoc {
                    id: format!("s2-{}", Uuid::new_v4()),
                    user_id: user_id.to_string(),
                    challenge_id: problem.problem_id.clone(),
                    language: lang.to_string(),
                    solved_at: now_utc(),
                },
            )
            .await?;
            let xp_awarded = if first {
                let _ = GamificationService::award(
                    db,
                    user_id,
                    problem.xp_reward,
                    problem.coin_reward,
                    &format!("Solved Coding Arena: {}", problem.title),
                    Some(problem.problem_id.clone()),
                )
                .await;
                problem.xp_reward
            } else {
                0
            };
            Ok(ArenaJudgeResponse {
                status: "PASSED".to_string(),
                passed_count,
                total_count: all_cases.len(),
                xp_awarded,
                already_solved: !first,
                error_type: None,
                line_number: None,
                feedback: if first {
                    format!("Accepted! ({passed_count} / {} Passed) • +{} XP earned.", all_cases.len(), problem.xp_reward)
                } else {
                    format!("Accepted! ({passed_count} / {} Passed) • Already solved.", all_cases.len())
                },
                next_problem_id,
                tests: results,
            })
        } else {
            Ok(ArenaJudgeResponse {
                status: "FAILED".to_string(),
                passed_count,
                total_count: all_cases.len(),
                xp_awarded: 0,
                already_solved: false,
                error_type: None,
                line_number: None,
                feedback: format!("Wrong Answer ({passed_count} / {} Passed)", all_cases.len()),
                next_problem_id,
                tests: results,
            })
        }
    }

    fn course_catalog() -> Vec<LanguageCourseDto> {
        vec![
            LanguageCourseDto {
                id: "c".to_string(),
                title: "C Programming Mastery".to_string(),
                description: "Fundamentals of C programming — the foundation of modern systems languages.".to_string(),
                difficulty: "Beginner".to_string(),
                duration: "6 Weeks".to_string(),
                total_xp: 500,
                modules: vec![
                    CourseModuleDto {
                        id: "c_1".to_string(),
                        title: "Introduction to C".to_string(),
                        topics: vec!["History".to_string(), "Environment".to_string(), "First Program".to_string()],
                        xp_reward: 30,
                        coin_reward: 15,
                        summary: "Set up a C compiler, understand the compilation pipeline, and write your first main() program.".to_string(),
                        code_snippet: "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, EduSync!\\n\");\n    return 0;\n}".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "c_2".to_string(),
                        title: "Variables & Data Types".to_string(),
                        topics: vec!["Types".to_string(), "Constants".to_string(), "Type Casting".to_string()],
                        xp_reward: 40,
                        coin_reward: 15,
                        summary: "Work with int, float, double, char, const qualifiers, and explicit type conversions safely.".to_string(),
                        code_snippet: "int score = 95;\nconst float weight = 0.5f;\ndouble weighted = (double)score * weight;\nprintf(\"%.1f\\n\", weighted);".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "c_3".to_string(),
                        title: "Operators & Control Flow".to_string(),
                        topics: vec!["Loops".to_string(), "Switch".to_string(), "Bitwise".to_string()],
                        xp_reward: 50,
                        coin_reward: 15,
                        summary: "Control execution using for/while loops, switch statements, and bitwise masks.".to_string(),
                        code_snippet: "for (int i = 1; i <= 5; i++) {\n    if (i & 1) printf(\"%d odd\\n\", i);\n}".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "c_4".to_string(),
                        title: "Pointers & Memory".to_string(),
                        topics: vec!["Pointer Basics".to_string(), "malloc/free".to_string(), "Arrays".to_string()],
                        xp_reward: 65,
                        coin_reward: 15,
                        summary: "Understand memory addresses, pointer arithmetic, dynamic allocation with malloc, and freeing heap memory.".to_string(),
                        code_snippet: "int *arr = malloc(3 * sizeof(int));\nif (arr != NULL) {\n    arr[0] = 10;\n    free(arr);\n}".to_string(),
                        completed: false,
                    },
                ],
            },
            LanguageCourseDto {
                id: "cpp".to_string(),
                title: "C++ Object-Oriented Programming".to_string(),
                description: "Master OOP concepts, inheritance, polymorphism, templates, and the STL.".to_string(),
                difficulty: "Intermediate".to_string(),
                duration: "5 Weeks".to_string(),
                total_xp: 600,
                modules: vec![
                    CourseModuleDto {
                        id: "cpp_1".to_string(),
                        title: "C++ Basics & I/O".to_string(),
                        topics: vec!["Namespaces".to_string(), "cin/cout".to_string(), "References".to_string()],
                        xp_reward: 35,
                        coin_reward: 15,
                        summary: "Use standard streams, namespaces, and references to write cleaner, safer C++ code.".to_string(),
                        code_snippet: "#include <iostream>\n\nint main() {\n    int x = 10;\n    int& ref = x;\n    ref += 5;\n    std::cout << x << '\\n';\n}".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "cpp_2".to_string(),
                        title: "OOP Fundamentals".to_string(),
                        topics: vec!["Classes".to_string(), "Constructors".to_string(), "Encapsulation".to_string()],
                        xp_reward: 45,
                        coin_reward: 15,
                        summary: "Design reusable classes with constructors, member initializer lists, and private invariants.".to_string(),
                        code_snippet: "class Counter {\n    int value = 0;\npublic:\n    void inc() { ++value; }\n    int get() const { return value; }\n};".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "cpp_3".to_string(),
                        title: "Inheritance & Polymorphism".to_string(),
                        topics: vec!["Virtual Functions".to_string(), "Override".to_string()],
                        xp_reward: 60,
                        coin_reward: 15,
                        summary: "Build extensible hierarchies using virtual methods, override checks, and base pointers.".to_string(),
                        code_snippet: "struct Shape {\n    virtual double area() const = 0;\n    virtual ~Shape() = default;\n};\nstruct Square : Shape {\n    double s;\n    double area() const override { return s * s; }\n};".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "cpp_4".to_string(),
                        title: "STL Containers & Algorithms".to_string(),
                        topics: vec!["Vector".to_string(), "Map".to_string(), "Sort".to_string()],
                        xp_reward: 65,
                        coin_reward: 15,
                        summary: "Leverage std::vector, std::unordered_map, and std::sort to solve problems efficiently.".to_string(),
                        code_snippet: "#include <algorithm>\n#include <vector>\n\nstd::vector<int> nums{5, 2, 9, 1};\nstd::sort(nums.begin(), nums.end());".to_string(),
                        completed: false,
                    },
                ],
            },
            LanguageCourseDto {
                id: "python".to_string(),
                title: "Python Programming & Data Science".to_string(),
                description: "Learn Python for automation, data structures, and ML workflows.".to_string(),
                difficulty: "Intermediate".to_string(),
                duration: "8 Weeks".to_string(),
                total_xp: 800,
                modules: vec![
                    CourseModuleDto {
                        id: "py_1".to_string(),
                        title: "Python Basics".to_string(),
                        topics: vec!["Variables".to_string(), "Types".to_string(), "Slicing".to_string()],
                        xp_reward: 30,
                        coin_reward: 15,
                        summary: "Explore dynamic typing, f-strings, and slice notation for clean sequence handling.".to_string(),
                        code_snippet: "word = \"EduSync\"\nprint(word[:3], word[::-1])".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "py_2".to_string(),
                        title: "Control Structures & Functions".to_string(),
                        topics: vec!["Loops".to_string(), "Lambda".to_string(), "Recursion".to_string()],
                        xp_reward: 45,
                        coin_reward: 15,
                        summary: "Compose readable functions, default parameters, lambdas, and recursive base cases.".to_string(),
                        code_snippet: "def fact(n):\n    return 1 if n <= 1 else n * fact(n - 1)\n\nprint(fact(5))".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "py_3".to_string(),
                        title: "Data Structures".to_string(),
                        topics: vec!["Lists".to_string(), "Dicts".to_string(), "Sets".to_string(), "Tuples".to_string()],
                        xp_reward: 55,
                        coin_reward: 15,
                        summary: "Choose between lists, dictionaries, sets, and tuples based on lookup and mutability needs.".to_string(),
                        code_snippet: "counts = {}\nfor ch in \"banana\":\n    counts[ch] = counts.get(ch, 0) + 1\nprint(counts)".to_string(),
                        completed: false,
                    },
                    CourseModuleDto {
                        id: "py_4".to_string(),
                        title: "Boss: Snake Charmer Engine".to_string(),
                        topics: vec!["Grid Movement".to_string(), "Coordinates".to_string()],
                        xp_reward: 100,
                        coin_reward: 25,
                        summary: "Track 2D grid coordinates across directional move commands using tuples and dicts.".to_string(),
                        code_snippet: "def move(commands):\n    x, y = 0, 0\n    delta = {'U': (0, 1), 'D': (0, -1), 'R': (1, 0), 'L': (-1, 0)}\n    for cmd in commands:\n        dx, dy = delta.get(cmd, (0, 0))\n        x, y = x + dx, y + dy\n    return (x, y)".to_string(),
                        completed: false,
                    },
                ],
            },
        ]
    }

    pub async fn list_courses(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<LanguageCourseDto>, AppError> {
        let completed = Stage2Repo::get_course_progress(db, user_id)
            .await?
            .map(|p| p.completed_modules)
            .unwrap_or_default();

        Ok(Self::course_catalog()
            .into_iter()
            .map(|mut c| {
                for m in &mut c.modules {
                    let key = format!("{}:{}", c.id, m.id);
                    m.completed = completed.iter().any(|k| k == &key);
                }
                c
            })
            .collect())
    }

    pub async fn complete_course_module(
        db: &Database,
        user_id: &str,
        req: CourseModuleCompleteRequest,
    ) -> Result<CourseModuleCompleteResponse, AppError> {
        let course = Self::course_catalog()
            .into_iter()
            .find(|c| c.id == req.course_id.trim())
            .ok_or_else(|| AppError::NotFound("Course not found".to_string()))?;
        let module = course
            .modules
            .into_iter()
            .find(|m| m.id == req.module_id.trim())
            .ok_or_else(|| AppError::NotFound("Module not found".to_string()))?;

        let key = format!("{}:{}", course.id, module.id);
        let first = Stage2Repo::record_course_module_complete(db, user_id, &key).await?;
        let (xp_awarded, coins_awarded) = if first {
            let _ = GamificationService::award(
                db,
                user_id,
                module.xp_reward,
                module.coin_reward,
                &format!("Completed course module: {}", module.title),
                Some(key),
            )
            .await;
            (module.xp_reward, module.coin_reward)
        } else {
            (0, 0)
        };

        Ok(CourseModuleCompleteResponse {
            course_id: course.id,
            module_id: module.id,
            completed: true,
            already_completed: !first,
            xp_awarded,
            coins_awarded,
        })
    }

    fn coach_drill_catalog() -> Vec<(CoachDrillDto, Vec<CoachTestCase>, &'static str, &'static str)> {
        vec![
            (
                CoachDrillDto {
                    drill_id: "valid-parentheses".to_string(),
                    title: "Valid Parentheses".to_string(),
                    topic: "Stacks".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Given a string s containing only '(', ')', '{', '}', '[' and ']', return True if every opening bracket is closed by the same type in the correct nesting order.".to_string(),
                    constraints: vec![
                        "0 <= len(s) <= 10000".to_string(),
                        "An empty string \"\" is considered valid (return True).".to_string(),
                        "Return a Python bool (True or False).".to_string(),
                    ],
                    examples: vec![
                        CoachExample {
                            input: "s = \"()[]{}\"".to_string(),
                            output: "True".to_string(),
                            explanation: Some("Each bracket opens and closes in matching order.".to_string()),
                        },
                        CoachExample {
                            input: "s = \"(]\"".to_string(),
                            output: "False".to_string(),
                            explanation: Some("Mismatched bracket types.".to_string()),
                        },
                        CoachExample {
                            input: "s = \"([)]\"".to_string(),
                            output: "False".to_string(),
                            explanation: Some("Brackets close in the wrong interleaved order.".to_string()),
                        },
                    ],
                    filename: "valid_parentheses.py".to_string(),
                    function_name: "isValid".to_string(),
                    starter_code: "def isValid(s):\n    stack = []\n    # Complete guided solution\n    return len(stack) == 0\n".to_string(),
                    fallback_hints: vec![
                        "Use a dictionary mapping each closing bracket to its expected opening bracket (e.g., ')' -> '('). Push opening brackets onto the stack.".to_string(),
                        "When you see a closing bracket, check if the stack is empty FIRST before popping, then compare the popped value against the map.".to_string(),
                        "Pseudocode:\n1. pairs = {')': '(', ']': '[', '}': '{'}\n2. For each char ch in s:\n   - If ch in pairs: if stack empty or top != pairs[ch], return False; pop stack\n   - Else: push ch onto stack\n3. Return whether stack is empty.".to_string(),
                    ],
                    xp_reward: 60,
                    coin_reward: 25,
                    sample_count: 3,
                    hidden_count: 6,
                    is_completed: false,
                    unlocked_hints: 0,
                },
                vec![
                    CoachTestCase { args_json: "[\"()\"]".to_string(), expected_json: "true".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[\"()[]{}\"]".to_string(), expected_json: "true".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[\"(]\"]".to_string(), expected_json: "false".to_string(), label: "Sample #3".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[\"([)]\"]".to_string(), expected_json: "false".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\"{[]}\"]".to_string(), expected_json: "true".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\"\"]".to_string(), expected_json: "true".to_string(), label: "Hidden Case #3".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\"(\"]".to_string(), expected_json: "false".to_string(), label: "Hidden Case #4".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\")(\"]".to_string(), expected_json: "false".to_string(), label: "Hidden Case #5".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\"]\"]".to_string(), expected_json: "false".to_string(), label: "Hidden Case #6".to_string(), is_hidden: true },
                ],
                "Time: O(n) • Space: O(n)",
                "How would you handle a string that also contains regular letters or digits alongside brackets?",
            ),
            (
                CoachDrillDto {
                    drill_id: "two-sum-coach".to_string(),
                    title: "Two Sum".to_string(),
                    topic: "Hash Maps".to_string(),
                    difficulty: "Easy".to_string(),
                    description: "Given a list of integers nums and an integer target, return indices [i, j] (i < j) of the two distinct numbers that add up to target.".to_string(),
                    constraints: vec![
                        "Do not reuse the same element twice.".to_string(),
                        "Return the pair in ascending order [i, j].".to_string(),
                    ],
                    examples: vec![
                        CoachExample {
                            input: "nums = [2, 7, 11, 15], target = 9".to_string(),
                            output: "[0, 1]".to_string(),
                            explanation: Some("nums[0] + nums[1] == 9.".to_string()),
                        },
                        CoachExample {
                            input: "nums = [3, 3], target = 6".to_string(),
                            output: "[0, 1]".to_string(),
                            explanation: None,
                        },
                    ],
                    filename: "two_sum.py".to_string(),
                    function_name: "twoSum".to_string(),
                    starter_code: "def twoSum(nums, target):\n    seen = {}\n    # Return [i, j] in ascending order\n    return []\n".to_string(),
                    fallback_hints: vec![
                        "Think about what number you need to reach target when standing at element x: complement = target - x.".to_string(),
                        "Check if complement is already in `seen` BEFORE storing the current element so duplicates like [3, 3] don't match the same index.".to_string(),
                        "Pseudocode:\n1. seen = {}\n2. Loop i, num in enumerate(nums):\n   - need = target - num\n   - If need in seen: return [seen[need], i]\n   - seen[num] = i".to_string(),
                    ],
                    xp_reward: 70,
                    coin_reward: 30,
                    sample_count: 2,
                    hidden_count: 2,
                    is_completed: false,
                    unlocked_hints: 0,
                },
                vec![
                    CoachTestCase { args_json: "[[2, 7, 11, 15], 9]".to_string(), expected_json: "[0, 1]".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[[3, 3], 6]".to_string(), expected_json: "[0, 1]".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[[3, 2, 4], 6]".to_string(), expected_json: "[1, 2]".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[[-3, 4, 3, 90], 0]".to_string(), expected_json: "[0, 2]".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
                "Time: O(n) • Space: O(n)",
                "If the input array were already sorted, how could you reduce extra space to O(1)?",
            ),
            (
                CoachDrillDto {
                    drill_id: "valid-anagram".to_string(),
                    title: "Valid Anagram".to_string(),
                    topic: "Strings".to_string(),
                    difficulty: "Medium".to_string(),
                    description: "Given two strings s and t, return True if t is an anagram of s (same characters with identical frequencies), and False otherwise.".to_string(),
                    constraints: vec![
                        "Lowercase English letters only.".to_string(),
                        "Two strings of different lengths can never be anagrams.".to_string(),
                    ],
                    examples: vec![
                        CoachExample {
                            input: "s = \"anagram\", t = \"nagaram\"".to_string(),
                            output: "True".to_string(),
                            explanation: None,
                        },
                        CoachExample {
                            input: "s = \"rat\", t = \"car\"".to_string(),
                            output: "False".to_string(),
                            explanation: None,
                        },
                    ],
                    filename: "valid_anagram.py".to_string(),
                    function_name: "isAnagram".to_string(),
                    starter_code: "def isAnagram(s, t):\n    # Compare character frequencies cleanly\n    pass\n".to_string(),
                    fallback_hints: vec![
                        "Start with a quick early exit: if len(s) != len(t), return False.".to_string(),
                        "Count each character in s using a dictionary, then subtract counts while scanning t.".to_string(),
                        "Pseudocode:\n1. If len(s) != len(t): return False\n2. Build counts dict from s\n3. Subtract each ch in t; return False if missing or < 0\n4. Return True".to_string(),
                    ],
                    xp_reward: 90,
                    coin_reward: 35,
                    sample_count: 2,
                    hidden_count: 2,
                    is_completed: false,
                    unlocked_hints: 0,
                },
                vec![
                    CoachTestCase { args_json: "[\"anagram\", \"nagaram\"]".to_string(), expected_json: "true".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[\"rat\", \"car\"]".to_string(), expected_json: "false".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[\"\", \"\"]".to_string(), expected_json: "true".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[\"aacc\", \"ccac\"]".to_string(), expected_json: "false".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
                "Time: O(n) • Space: O(1) alphabet",
                "How would your solution adapt if the inputs contained full Unicode characters?",
            ),
            (
                CoachDrillDto {
                    drill_id: "longest-common-prefix".to_string(),
                    title: "Longest Common Prefix".to_string(),
                    topic: "Strings".to_string(),
                    difficulty: "Hard".to_string(),
                    description: "Given a list of strings strs, return the longest shared prefix string across all elements. Return \"\" if there is no common prefix.".to_string(),
                    constraints: vec![
                        "0 <= len(strs) <= 200".to_string(),
                        "Return \"\" for an empty list.".to_string(),
                    ],
                    examples: vec![
                        CoachExample {
                            input: "strs = [\"flower\", \"flow\", \"flight\"]".to_string(),
                            output: "\"fl\"".to_string(),
                            explanation: None,
                        },
                        CoachExample {
                            input: "strs = [\"dog\", \"racecar\", \"car\"]".to_string(),
                            output: "\"\"".to_string(),
                            explanation: None,
                        },
                    ],
                    filename: "longest_prefix.py".to_string(),
                    function_name: "longestCommonPrefix".to_string(),
                    starter_code: "def longestCommonPrefix(strs):\n    # Return the longest shared prefix, or \"\"\n    pass\n".to_string(),
                    fallback_hints: vec![
                        "Handle empty input first: if not strs: return \"\". Then use strs[0] as your starting candidate prefix.".to_string(),
                        "Scan each remaining string and shrink the prefix from the right until word.startswith(prefix) is True.".to_string(),
                        "Pseudocode:\n1. If not strs: return \"\"\n2. prefix = strs[0]\n3. For word in strs[1:]:\n   - While not word.startswith(prefix): prefix = prefix[:-1]\n   - If not prefix: return \"\"\n4. Return prefix".to_string(),
                    ],
                    xp_reward: 120,
                    coin_reward: 50,
                    sample_count: 2,
                    hidden_count: 2,
                    is_completed: false,
                    unlocked_hints: 0,
                },
                vec![
                    CoachTestCase { args_json: "[[\"flower\", \"flow\", \"flight\"]]".to_string(), expected_json: "\"fl\"".to_string(), label: "Sample #1".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[[\"dog\", \"racecar\", \"car\"]]".to_string(), expected_json: "\"\"".to_string(), label: "Sample #2".to_string(), is_hidden: false },
                    CoachTestCase { args_json: "[[]]".to_string(), expected_json: "\"\"".to_string(), label: "Hidden Case #1".to_string(), is_hidden: true },
                    CoachTestCase { args_json: "[[\"interview\", \"inter\", \"internal\"]]".to_string(), expected_json: "\"inter\"".to_string(), label: "Hidden Case #2".to_string(), is_hidden: true },
                ],
                "Time: O(S) total chars • Space: O(1)",
                "How could a Trie or binary search solve this when strings are extremely long?",
            ),
        ]
    }

    pub async fn list_coach_drills(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<CoachDrillDto>, AppError> {
        let progress = Stage2Repo::get_coach_progress(db, user_id).await?;
        Ok(Self::coach_drill_catalog()
            .into_iter()
            .map(|(mut d, _, _, _)| {
                if let Some(entry) = progress.as_ref().and_then(|p| p.drills.get(&d.drill_id)) {
                    d.is_completed = entry.completed;
                    d.unlocked_hints = entry.unlocked_hints.clamp(0, 3);
                }
                d
            })
            .collect())
    }

    pub async fn get_coach_hint(
        db: &Database,
        user_id: &str,
        req: CoachHintRequest,
    ) -> Result<CoachHintResponse, AppError> {
        let (drill, _, _, _) = Self::coach_drill_catalog()
            .into_iter()
            .find(|(d, _, _, _)| d.drill_id == req.drill_id.trim())
            .ok_or_else(|| AppError::NotFound("Code Coach drill not found".to_string()))?;

        let step = req.hint_step.clamp(1, 3);
        let unlocked = Stage2Repo::record_coach_hint_step(db, user_id, &drill.drill_id, step).await?;
        let base_hint = drill
            .fallback_hints
            .get((step - 1) as usize)
            .cloned()
            .unwrap_or_else(|| "Break the task down into smaller edge cases first.".to_string());

        let (title, tailored) = match step {
            1 => ("Step 1 • Concept & Approach", base_hint),
            2 => {
                let extra = if req.code.contains("pass") || req.code.trim().lines().count() <= 4 {
                    "\n\nDraft check: You're still near the starter scaffold — try writing the loop over the input first."
                } else {
                    ""
                };
                ("Step 2 • Edge Case Check", format!("{base_hint}{extra}"))
            }
            _ => ("Step 3 • Structured Pseudocode", base_hint),
        };

        Ok(CoachHintResponse {
            drill_id: drill.drill_id,
            hint_step: step,
            title: title.to_string(),
            hint_text: tailored,
            unlocked_hints: unlocked,
        })
    }

    pub async fn run_coach_drill(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: CoachRunRequest,
    ) -> Result<CoachRunResponse, AppError> {
        let catalog = Self::coach_drill_catalog();
        let pos = catalog
            .iter()
            .position(|(d, _, _, _)| d.drill_id == req.drill_id.trim())
            .ok_or_else(|| AppError::NotFound("Code Coach drill not found".to_string()))?;
        let next_drill_id = catalog.get(pos + 1).map(|(d, _, _, _)| d.drill_id.clone());
        let (drill, cases, complexity, follow_up) = &catalog[pos];

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(CoachRunResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases.len(),
                xp_awarded: 0,
                already_completed: false,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                coach_nudge: "Remove restricted imports and write pure algorithm logic.".to_string(),
                complexity: None,
                improvement_tip: None,
                follow_up_question: None,
                next_drill_id,
                tests: Vec::new(),
            });
        }

        let prefix = "import json\n";
        let offset = 1usize;
        let cases_json = serde_json::to_string(cases).unwrap_or_else(|_| "[]".to_string());
        let harness = format!(
            "{prefix}{}\n\n_cases = json.loads({:?})\n_res = []\nfor _tc in _cases:\n    args = json.loads(_tc['args_json'])\n    exp = json.loads(_tc['expected_json'])\n    try:\n        act = {}(*args)\n        _res.append({{'passed': (act == exp), 'actual': json.dumps(act)}})\n    except Exception as _e:\n        _res.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
            req.source_code, cases_json, drill.function_name
        );

        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": drill.filename, "content": harness }],
            "stdin": "",
            "run_timeout": 3000
        });
        let res = http
            .post(piston_url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Sandbox unreachable: {e}")))?;
        let parsed: PistonResponse = res
            .json()
            .await
            .map_err(|e| AppError::Internal(format!("Invalid sandbox response: {e}")))?;
        let run = parsed.run.unwrap_or(PistonRun {
            stdout: Some(String::new()),
            stderr: Some("No execution output".to_string()),
            code: Some(1),
        });
        let stdout = run.stdout.unwrap_or_default();
        let stderr = run.stderr.unwrap_or_default();

        if !stderr.trim().is_empty() || run.code.unwrap_or(0) != 0 {
            let (err_type, raw_line, feedback) = Self::parse_python_error(&stderr);
            return Ok(CoachRunResponse {
                status: "ERROR".to_string(),
                passed_count: 0,
                total_count: cases.len(),
                xp_awarded: 0,
                already_completed: false,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - offset as i32).max(1)),
                feedback,
                coach_nudge: "Check syntax and indentation on the highlighted line — your code draft is safe.".to_string(),
                complexity: None,
                improvement_tip: None,
                follow_up_question: None,
                next_drill_id,
                tests: Vec::new(),
            });
        }

        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix("__EDUSYNC_JSON__"))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut results = Vec::new();
        let mut passed_count = 0usize;
        for (idx, tc) in cases.iter().enumerate() {
            let row = parsed_arr.get(idx);
            let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
            if ok {
                passed_count += 1;
            }
            let actual = row
                .and_then(|v| v.get("actual"))
                .and_then(|v| v.as_str())
                .unwrap_or("—")
                .to_string();
            results.push(CoachTestResultDto {
                index: idx + 1,
                label: tc.label.clone(),
                is_hidden: tc.is_hidden,
                passed: ok,
                input: if tc.is_hidden { String::new() } else { tc.args_json.clone() },
                expected: if tc.is_hidden { String::new() } else { tc.expected_json.clone() },
                actual: if tc.is_hidden { String::new() } else { actual },
            });
        }

        if passed_count == cases.len() {
            let first = Stage2Repo::record_coach_completion(db, user_id, &drill.drill_id, &req.source_code).await?;
            let xp_awarded = if first {
                let _ = GamificationService::award(
                    db,
                    user_id,
                    drill.xp_reward,
                    drill.coin_reward,
                    &format!("Completed Code Coach drill: {}", drill.title),
                    Some(drill.drill_id.clone()),
                )
                .await;
                drill.xp_reward
            } else {
                0
            };
            let tip = if req.source_code.lines().count() <= 14 {
                "Clean and concise implementation with clear control flow.".to_string()
            } else {
                "Good correctness! Consider simplifying redundant branches or lookup logic for readability.".to_string()
            };
            Ok(CoachRunResponse {
                status: "PASSED".to_string(),
                passed_count,
                total_count: cases.len(),
                xp_awarded,
                already_completed: !first,
                error_type: None,
                line_number: None,
                feedback: format!("All Tests Passed! ({passed_count} / {})", cases.len()),
                coach_nudge: "Nice work — review the complexity note and try the follow-up question.".to_string(),
                complexity: Some((*complexity).to_string()),
                improvement_tip: Some(tip),
                follow_up_question: Some((*follow_up).to_string()),
                next_drill_id,
                tests: results,
            })
        } else {
            Ok(CoachRunResponse {
                status: "FAILED".to_string(),
                passed_count,
                total_count: cases.len(),
                xp_awarded: 0,
                already_completed: false,
                error_type: None,
                line_number: None,
                feedback: format!("{passed_count} / {} Tests Passed — Almost There", cases.len()),
                coach_nudge: "Trace an empty input, an unmatched closing bracket, or interleaved nesting to catch the failing case.".to_string(),
                complexity: None,
                improvement_tip: None,
                follow_up_question: None,
                next_drill_id,
                tests: results,
            })
        }
    }

    fn dev_paths_catalog() -> Vec<DevPathTrackDto> {
        vec![
            DevPathTrackDto {
                key: "python".to_string(),
                title: "Python Track".to_string(),
                description: "From variables and loops to coordinate tracking.".to_string(),
                milestones: vec![
                    DevPathMilestoneDto {
                        track_id: "python".to_string(),
                        milestone_id: "py_1".to_string(),
                        order: 1,
                        is_boss: false,
                        title: "Intro & Variables".to_string(),
                        description: "Create a variable named y with value 100 and print(y).".to_string(),
                        rules: "Assign y = 100 and print its value to standard output.".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "100".to_string(),
                        filename: "lesson_01.py".to_string(),
                        language: "python".to_string(),
                        execution_mode: "python_stdout".to_string(),
                        starter_code: "# Define variable y = 100 and print it\n".to_string(),
                        hint: "Write y = 100 on the first line, then print(y) on the next line.".to_string(),
                        xp_reward: 50,
                        coin_reward: 20,
                        is_completed: false,
                    },
                    DevPathMilestoneDto {
                        track_id: "python".to_string(),
                        milestone_id: "py_2".to_string(),
                        order: 2,
                        is_boss: false,
                        title: "Loops (For)".to_string(),
                        description: "Use a for loop with range(3) to print 0, 1, and 2 on separate lines.".to_string(),
                        rules: "Must use a `for` loop with `range(3)` rather than 3 separate print calls.".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "0\n1\n2".to_string(),
                        filename: "lesson_02.py".to_string(),
                        language: "python".to_string(),
                        execution_mode: "python_loop_stdout".to_string(),
                        starter_code: "# Use a for loop with range(3) to print 0, 1, 2\n".to_string(),
                        hint: "Write: for i in range(3): and indent print(i) underneath.".to_string(),
                        xp_reward: 60,
                        coin_reward: 25,
                        is_completed: false,
                    },
                    DevPathMilestoneDto {
                        track_id: "python".to_string(),
                        milestone_id: "py_boss".to_string(),
                        order: 3,
                        is_boss: true,
                        title: "Snake Charmer Game".to_string(),
                        description: "Implement snake_charmer(moves) to compute the final (x, y) coordinates from directional commands.".to_string(),
                        rules: "Start at (x, y) = (0, 0).\n'U' -> y + 1, 'D' -> y - 1, 'R' -> x + 1, 'L' -> x - 1.\nReturn tuple (x, y).".to_string(),
                        sample_input: "moves = 'UUURR'".to_string(),
                        expected_output: "(2, 3)".to_string(),
                        filename: "snake_charmer.py".to_string(),
                        language: "python".to_string(),
                        execution_mode: "python_fn".to_string(),
                        starter_code: "def snake_charmer(moves):\n    x, y = 0, 0\n    # Update (x, y) for each U/D/L/R move\n    return (x, y)\n".to_string(),
                        hint: "Loop through each character m in moves, adjust x or y for U/D/L/R, and return (x, y).".to_string(),
                        xp_reward: 200,
                        coin_reward: 80,
                        is_completed: false,
                    },
                ],
            },
            DevPathTrackDto {
                key: "c".to_string(),
                title: "C Track".to_string(),
                description: "Compiled C syntax, stdio output, and heap memory hygiene.".to_string(),
                milestones: vec![
                    DevPathMilestoneDto {
                        track_id: "c".to_string(),
                        milestone_id: "c_1".to_string(),
                        order: 1,
                        is_boss: false,
                        title: "Introduction & Hello".to_string(),
                        description: "Write a C program that prints Hello C to standard output.".to_string(),
                        rules: "Include <stdio.h> and print exactly: Hello C".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "Hello C".to_string(),
                        filename: "lesson_01.c".to_string(),
                        language: "c".to_string(),
                        execution_mode: "c_stdout".to_string(),
                        starter_code: "#include <stdio.h>\n\nint main(void) {\n    // Print Hello C\n    return 0;\n}\n".to_string(),
                        hint: "Use printf(\"Hello C\\n\"); inside main().".to_string(),
                        xp_reward: 60,
                        coin_reward: 25,
                        is_completed: false,
                    },
                    DevPathMilestoneDto {
                        track_id: "c".to_string(),
                        milestone_id: "c_boss".to_string(),
                        order: 2,
                        is_boss: true,
                        title: "Memory Leak Monster".to_string(),
                        description: "Allocate an integer on the heap with malloc, store and print 42, then call free(ptr).".to_string(),
                        rules: "Must call both `malloc` and `free` and print 42.".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "42".to_string(),
                        filename: "memory_boss.c".to_string(),
                        language: "c".to_string(),
                        execution_mode: "c_stdout".to_string(),
                        starter_code: "#include <stdio.h>\n#include <stdlib.h>\n\nint main(void) {\n    // Allocate int with malloc, set 42, print it, then free\n    return 0;\n}\n".to_string(),
                        hint: "Use int* ptr = malloc(sizeof(int)); *ptr = 42; printf(\"%d\\n\", *ptr); free(ptr);".to_string(),
                        xp_reward: 220,
                        coin_reward: 90,
                        is_completed: false,
                    },
                ],
            },
            DevPathTrackDto {
                key: "cpp".to_string(),
                title: "C++ Track".to_string(),
                description: "Classes, streams, and polymorphic inheritance in modern C++.".to_string(),
                milestones: vec![
                    DevPathMilestoneDto {
                        track_id: "cpp".to_string(),
                        milestone_id: "cpp_1".to_string(),
                        order: 1,
                        is_boss: false,
                        title: "Intro & Classes".to_string(),
                        description: "Create a Greeter class with a greet() method that prints Hello C++.".to_string(),
                        rules: "Define class Greeter, invoke g.greet(), and output: Hello C++".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "Hello C++".to_string(),
                        filename: "lesson_01.cpp".to_string(),
                        language: "cpp".to_string(),
                        execution_mode: "cpp_stdout".to_string(),
                        starter_code: "#include <iostream>\n\nclass Greeter {\npublic:\n    void greet() {\n        // Print Hello C++\n    }\n};\n\nint main() {\n    Greeter g;\n    g.greet();\n    return 0;\n}\n".to_string(),
                        hint: "Inside greet(), write std::cout << \"Hello C++\" << std::endl;".to_string(),
                        xp_reward: 70,
                        coin_reward: 30,
                        is_completed: false,
                    },
                    DevPathMilestoneDto {
                        track_id: "cpp".to_string(),
                        milestone_id: "cpp_boss".to_string(),
                        order: 2,
                        is_boss: true,
                        title: "Class Inheritance Dragon".to_string(),
                        description: "Derive Dog from Animal and override speak() so it prints Woof!.".to_string(),
                        rules: "Use public inheritance and `override`, outputting: Woof!".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "Woof!".to_string(),
                        filename: "inheritance_boss.cpp".to_string(),
                        language: "cpp".to_string(),
                        execution_mode: "cpp_stdout".to_string(),
                        starter_code: "#include <iostream>\n\nclass Animal {\npublic:\n    virtual void speak() { std::cout << \"Generic\\n\"; }\n};\n\n// Create Dog inheriting from Animal and override speak()\n\nint main() {\n    // Instantiate Dog and call speak()\n    return 0;\n}\n".to_string(),
                        hint: "Use class Dog : public Animal { public: void speak() override { std::cout << \"Woof!\\n\"; } };".to_string(),
                        xp_reward: 220,
                        coin_reward: 90,
                        is_completed: false,
                    },
                ],
            },
            DevPathTrackDto {
                key: "web".to_string(),
                title: "Web Track".to_string(),
                description: "HTML markup fundamentals and JavaScript output.".to_string(),
                milestones: vec![
                    DevPathMilestoneDto {
                        track_id: "web".to_string(),
                        milestone_id: "web_1".to_string(),
                        order: 1,
                        is_boss: false,
                        title: "HTML Headings".to_string(),
                        description: "Output an <h1> heading containing Hello Web.".to_string(),
                        rules: "Write either `console.log('<h1>Hello Web</h1>')` (JS runner) or raw `<h1>Hello Web</h1>` markup (HTML structural check).".to_string(),
                        sample_input: "(none)".to_string(),
                        expected_output: "<h1>Hello Web</h1>".to_string(),
                        filename: "index.html".to_string(),
                        language: "javascript".to_string(),
                        execution_mode: "js_or_html".to_string(),
                        starter_code: "// Log <h1>Hello Web</h1> or write the HTML tag\n".to_string(),
                        hint: "Use console.log('<h1>Hello Web</h1>'); or write <h1>Hello Web</h1> directly.".to_string(),
                        xp_reward: 50,
                        coin_reward: 20,
                        is_completed: false,
                    },
                ],
            },
        ]
    }

    pub async fn list_dev_paths(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<DevPathTrackDto>, AppError> {
        let completed = Stage2Repo::get_dev_path_progress(db, user_id)
            .await?
            .map(|p| p.completed_milestones)
            .unwrap_or_default();
        Ok(Self::dev_paths_catalog()
            .into_iter()
            .map(|mut t| {
                for m in &mut t.milestones {
                    let key = format!("{}:{}", t.key, m.milestone_id);
                    m.is_completed = completed.iter().any(|k| k == &key);
                }
                t
            })
            .collect())
    }

    pub async fn run_dev_path_milestone(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: DevPathRunRequest,
    ) -> Result<DevPathRunResponse, AppError> {
        let track = Self::dev_paths_catalog()
            .into_iter()
            .find(|t| t.key == req.track_id.trim())
            .ok_or_else(|| AppError::NotFound("Track not found".to_string()))?;
        let pos = track
            .milestones
            .iter()
            .position(|m| m.milestone_id == req.milestone_id.trim())
            .ok_or_else(|| AppError::NotFound("Milestone not found".to_string()))?;
        let next_milestone_id = track.milestones.get(pos + 1).map(|m| m.milestone_id.clone());
        let ms = &track.milestones[pos];

        let code = req.source_code.as_str();
        if code.trim().is_empty() {
            return Ok(DevPathRunResponse {
                status: "FAILED".to_string(),
                actual_output: String::new(),
                expected_output: ms.expected_output.clone(),
                xp_awarded: 0,
                already_completed: false,
                error_type: None,
                line_number: None,
                feedback: "Write your solution before running.".to_string(),
                next_milestone_id,
                tests: Vec::new(),
            });
        }

        if ms.execution_mode == "js_or_html" {
            let trimmed = code.trim();
            if trimmed.starts_with('<') {
                let ok = trimmed.replace(' ', "").to_lowercase().contains("<h1>helloweb</h1>");
                if ok {
                    let key = format!("{}:{}", track.key, ms.milestone_id);
                    let first = Stage2Repo::record_dev_path_complete(db, user_id, &key).await?;
                    let xp = if first {
                        let _ = GamificationService::award(db, user_id, ms.xp_reward, ms.coin_reward, &format!("Dev Path: {}", ms.title), Some(key)).await;
                        ms.xp_reward
                    } else { 0 };
                    return Ok(DevPathRunResponse {
                        status: "PASSED".to_string(),
                        actual_output: trimmed.to_string(),
                        expected_output: ms.expected_output.clone(),
                        xp_awarded: xp,
                        already_completed: !first,
                        error_type: None,
                        line_number: None,
                        feedback: "Milestone Cleared! (HTML structural check passed)".to_string(),
                        next_milestone_id,
                        tests: Vec::new(),
                    });
                }
                return Ok(DevPathRunResponse {
                    status: "FAILED".to_string(),
                    actual_output: trimmed.to_string(),
                    expected_output: ms.expected_output.clone(),
                    xp_awarded: 0,
                    already_completed: false,
                    error_type: None,
                    line_number: None,
                    feedback: "HTML tag check failed — expected <h1>Hello Web</h1>.".to_string(),
                    next_milestone_id,
                    tests: Vec::new(),
                });
            }
        }

        if ms.language == "python" {
            if let Some(msg) = Self::detect_unsafe_python(code) {
                return Ok(DevPathRunResponse {
                    status: "ERROR".to_string(),
                    actual_output: String::new(),
                    expected_output: ms.expected_output.clone(),
                    xp_awarded: 0,
                    already_completed: false,
                    error_type: Some("RestrictedImport".to_string()),
                    line_number: None,
                    feedback: msg,
                    next_milestone_id,
                    tests: Vec::new(),
                });
            }
        } else if ms.language == "javascript" {
            if let Some(msg) = Self::detect_unsafe_js(code) {
                return Ok(DevPathRunResponse {
                    status: "ERROR".to_string(),
                    actual_output: String::new(),
                    expected_output: ms.expected_output.clone(),
                    xp_awarded: 0,
                    already_completed: false,
                    error_type: Some("RestrictedImport".to_string()),
                    line_number: None,
                    feedback: msg,
                    next_milestone_id,
                    tests: Vec::new(),
                });
            }
        }

        let (piston_lang, version, filename, run_code, offset) = if ms.execution_mode == "python_fn" {
            let harness = format!(
                "import json\n{code}\n\n_cases = [('UUURR', [2, 3]), ('DDLL', [-2, -2]), ('UDLR', [0, 0]), ('', [0, 0])]\n_res = []\nfor _mv, _exp in _cases:\n    try:\n        _act = snake_charmer(_mv)\n        _ok = isinstance(_act, tuple) and list(_act) == _exp\n        _res.append({{'passed': _ok, 'actual': repr(_act)}})\n    except Exception as _e:\n        _res.append({{'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}'}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n"
            );
            ("python", "3.10.0", "snake_charmer.py", harness, 1usize)
        } else if ms.language == "python" {
            ("python", "3.10.0", ms.filename.as_str(), code.to_string(), 0usize)
        } else if ms.language == "c" {
            ("c", "10.2.0", ms.filename.as_str(), code.to_string(), 0usize)
        } else if ms.language == "cpp" {
            ("c++", "10.2.0", ms.filename.as_str(), code.to_string(), 0usize)
        } else {
            ("javascript", "18.15.0", "index.js", code.to_string(), 0usize)
        };

        let payload = serde_json::json!({
            "language": piston_lang,
            "version": version,
            "files": [{ "name": filename, "content": run_code }],
            "stdin": "",
            "run_timeout": 3000
        });
        let res = http
            .post(piston_url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Sandbox unreachable: {e}")))?;
        let parsed: PistonResponse = res
            .json()
            .await
            .map_err(|e| AppError::Internal(format!("Invalid sandbox response: {e}")))?;
        let run = parsed.run.unwrap_or(PistonRun {
            stdout: Some(String::new()),
            stderr: Some("No execution output".to_string()),
            code: Some(1),
        });
        let stdout = run.stdout.unwrap_or_default();
        let stderr = run.stderr.unwrap_or_default();

        if !stderr.trim().is_empty() || run.code.unwrap_or(0) != 0 {
            let (err_type, raw_line, feedback) = if ms.language == "python" {
                Self::parse_python_error(&stderr)
            } else {
                (Some("Compile/RuntimeError".to_string()), None, stderr.lines().take(3).collect::<Vec<_>>().join(" "))
            };
            return Ok(DevPathRunResponse {
                status: "ERROR".to_string(),
                actual_output: String::new(),
                expected_output: ms.expected_output.clone(),
                xp_awarded: 0,
                already_completed: false,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - offset as i32).max(1)),
                feedback,
                next_milestone_id,
                tests: Vec::new(),
            });
        }

        if ms.execution_mode == "python_fn" {
            let cases = [("'UUURR'", "(2, 3)", false), ("'DDLL'", "(-2, -2)", true), ("'UDLR'", "(0, 0)", true), ("''", "(0, 0)", true)];
            let json_slice = stdout.lines().find_map(|l| l.strip_prefix("__EDUSYNC_JSON__")).unwrap_or("[]");
            let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();
            let mut tests = Vec::new();
            let mut passed = 0usize;
            for (i, (inp, exp, hidden)) in cases.iter().enumerate() {
                let row = parsed_arr.get(i);
                let ok = row.and_then(|v| v.get("passed")).and_then(|v| v.as_bool()).unwrap_or(false);
                if ok { passed += 1; }
                let act = row.and_then(|v| v.get("actual")).and_then(|v| v.as_str()).unwrap_or("—").to_string();
                tests.push(DevPathTestResultDto {
                    index: i + 1,
                    label: if *hidden { format!("Hidden Case #{i}") } else { "Sample Case".to_string() },
                    is_hidden: *hidden,
                    passed: ok,
                    input: if *hidden { String::new() } else { (*inp).to_string() },
                    expected: if *hidden { String::new() } else { (*exp).to_string() },
                    actual: if *hidden { String::new() } else { act },
                });
            }
            let first_actual = tests.first().map(|t| t.actual.clone()).unwrap_or_default();
            if passed == cases.len() {
                let key = format!("{}:{}", track.key, ms.milestone_id);
                let first = Stage2Repo::record_dev_path_complete(db, user_id, &key).await?;
                let xp = if first {
                    let _ = GamificationService::award(db, user_id, ms.xp_reward, ms.coin_reward, &format!("Defeated Dev Path Boss: {}", ms.title), Some(key)).await;
                    ms.xp_reward
                } else { 0 };
                return Ok(DevPathRunResponse {
                    status: "PASSED".to_string(),
                    actual_output: first_actual,
                    expected_output: ms.expected_output.clone(),
                    xp_awarded: xp,
                    already_completed: !first,
                    error_type: None,
                    line_number: None,
                    feedback: "Track Boss Defeated!".to_string(),
                    next_milestone_id,
                    tests,
                });
            }
            return Ok(DevPathRunResponse {
                status: "FAILED".to_string(),
                actual_output: first_actual,
                expected_output: ms.expected_output.clone(),
                xp_awarded: 0,
                already_completed: false,
                error_type: None,
                line_number: None,
                feedback: format!("{passed} / {} test cases passed. Verify U/D/L/R coordinate updates.", cases.len()),
                next_milestone_id,
                tests,
            });
        }

        let norm_out = stdout.trim().replace("\r\n", "\n");
        let norm_exp = ms.expected_output.trim().replace("\r\n", "\n");
        let mut rule_ok = norm_out == norm_exp;
        let mut fail_msg = "Output Doesn't Match".to_string();

        if rule_ok && ms.execution_mode == "python_loop_stdout" && !(code.contains("for ") && code.contains("range(")) {
            rule_ok = false;
            fail_msg = "Use a `for` loop with `range(3)` rather than separate print statements.".to_string();
        }
        if rule_ok && ms.milestone_id == "c_boss" && !(code.contains("malloc") && code.contains("free")) {
            rule_ok = false;
            fail_msg = "Make sure to allocate memory with `malloc` and release it with `free`.".to_string();
        }
        if rule_ok && ms.milestone_id == "cpp_boss" && !(code.contains("Animal") && code.contains("override")) {
            rule_ok = false;
            fail_msg = "Derive Dog from Animal and mark speak() with `override`.".to_string();
        }

        if rule_ok {
            let key = format!("{}:{}", track.key, ms.milestone_id);
            let first = Stage2Repo::record_dev_path_complete(db, user_id, &key).await?;
            let xp = if first {
                let _ = GamificationService::award(db, user_id, ms.xp_reward, ms.coin_reward, &format!("Dev Path: {}", ms.title), Some(key)).await;
                ms.xp_reward
            } else { 0 };
            Ok(DevPathRunResponse {
                status: "PASSED".to_string(),
                actual_output: norm_out,
                expected_output: norm_exp,
                xp_awarded: xp,
                already_completed: !first,
                error_type: None,
                line_number: None,
                feedback: if ms.is_boss { "Track Boss Defeated!".to_string() } else { "Milestone Cleared!".to_string() },
                next_milestone_id,
                tests: Vec::new(),
            })
        } else {
            Ok(DevPathRunResponse {
                status: "FAILED".to_string(),
                actual_output: norm_out,
                expected_output: norm_exp,
                xp_awarded: 0,
                already_completed: false,
                error_type: None,
                line_number: None,
                feedback: fail_msg,
                next_milestone_id,
                tests: Vec::new(),
            })
        }
    }

    fn puzzle_catalog() -> Vec<PuzzleDoorDto> {
        vec![
            PuzzleDoorDto {
                door_id: "fib-lock".to_string(),
                order: 1,
                title: "Fibonacci Password".to_string(),
                teaser: "Compute the 0-based Fibonacci sequence to unlock the vault.".to_string(),
                story: "The ancient vault door requires a Fibonacci sequence function to release its magnetic lock.".to_string(),
                clues: vec![
                    "0-based indexing: F(0) = 0, F(1) = 1.".to_string(),
                    "Rule: F(n) = F(n - 1) + F(n - 2) for n >= 2.".to_string(),
                    "Implement fib(n) returning the nth value, then print(fib(10)).".to_string(),
                ],
                sample_block: "F(5) -> 5\nF(6) -> 8".to_string(),
                filename: "vault_door_1.py".to_string(),
                function_name: "fib".to_string(),
                starter_code: "def fib(n):\n    # Compute and return the nth Fibonacci number (F(0) = 0, F(1) = 1)\n    pass\n\n# Call fib(10) and print the unlocking key\n".to_string(),
                hints: vec![
                    "Handle base cases first: if n <= 0 return 0, and if n == 1 return 1.".to_string(),
                    "Track two variables (a, b = 0, 1) in a loop for _ in range(2, n + 1): a, b = b, a + b, then return b.".to_string(),
                ],
                expected_key: "55".to_string(),
                xp_reward: 80,
                coin_reward: 35,
                is_unlocked: false,
            },
            PuzzleDoorDto {
                door_id: "cipher-lock".to_string(),
                order: 2,
                title: "Caesar Shift Password".to_string(),
                teaser: "Decode uppercase ciphertext shifted backwards by a key.".to_string(),
                story: "Decipher the encrypted gate password 'KHOOR' shifted backwards by 3 letters.".to_string(),
                clues: vec![
                    "Shift every uppercase A-Z letter backwards by `shift` positions.".to_string(),
                    "Wrap around the alphabet (e.g., shifting 'A' back by 1 gives 'Z').".to_string(),
                    "Implement caesar_decode(text, shift) and print(caesar_decode('KHOOR', 3)).".to_string(),
                ],
                sample_block: "caesar_decode('DEF', 3) -> 'ABC'\ncaesar_decode('ABC', 3) -> 'XYZ'".to_string(),
                filename: "vault_door_2.py".to_string(),
                function_name: "caesar_decode".to_string(),
                starter_code: "def caesar_decode(text, shift):\n    # Shift each uppercase A-Z letter backwards by `shift` with wrap-around\n    pass\n\n# Call caesar_decode('KHOOR', 3) and print the password\n".to_string(),
                hints: vec![
                    "Convert letter c to 0..25 with ord(c) - ord('A'), subtract shift modulo 26, then add ord('A').".to_string(),
                    "Use chr((ord(c) - ord('A') - shift) % 26 + ord('A')) for each letter in text.".to_string(),
                ],
                expected_key: "HELLO".to_string(),
                xp_reward: 100,
                coin_reward: 45,
                is_unlocked: false,
            },
        ]
    }

    pub async fn list_puzzle_doors(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<PuzzleDoorDto>, AppError> {
        let unlocked = Stage2Repo::get_puzzle_progress(db, user_id)
            .await?
            .map(|p| p.unlocked_doors)
            .unwrap_or_default();
        Ok(Self::puzzle_catalog()
            .into_iter()
            .map(|mut d| {
                d.is_unlocked = unlocked.iter().any(|id| id == &d.door_id);
                d
            })
            .collect())
    }

    pub async fn run_puzzle_door(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: PuzzleRunRequest,
        attempt_unlock: bool,
    ) -> Result<PuzzleRunResponse, AppError> {
        let catalog = Self::puzzle_catalog();
        let pos = catalog
            .iter()
            .position(|d| d.door_id == req.door_id.trim())
            .ok_or_else(|| AppError::NotFound("Puzzle door not found".to_string()))?;
        let next_door_id = catalog.get(pos + 1).map(|d| d.door_id.clone());
        let door = &catalog[pos];

        if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
            return Ok(PuzzleRunResponse {
                status: "ERROR".to_string(),
                stdout: String::new(),
                key_accepted: None,
                xp_awarded: 0,
                already_unlocked: false,
                error_type: Some("RestrictedImport".to_string()),
                line_number: None,
                feedback: msg,
                next_door_id,
                tests: Vec::new(),
            });
        }

        let harness = if door.door_id == "fib-lock" {
            format!(
                "import json\n{}\n\n_res = []\nfor _n, _exp in [(0, 0), (1, 1), (2, 1), (5, 5), (10, 55)]:\n    try:\n        _act = fib(_n)\n        _res.append({{'label': f'F({{_n}})', 'passed': (_act == _exp), 'actual': repr(_act), 'expected': repr(_exp), 'hidden': False}})\n    except Exception as _e:\n        _res.append({{'label': f'F({{_n}})', 'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}', 'expected': repr(_exp), 'hidden': False}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
                req.source_code
            )
        } else {
            format!(
                "import json\n{}\n\n_res = []\nfor _idx, (_txt, _sh, _exp, _hid) in enumerate([('DEF', 3, 'ABC', False), ('ABC', 3, 'XYZ', False), ('KHOOR', 3, 'HELLO', True), ('ZRUOG', 3, 'WORLD', True)]):\n    try:\n        _act = caesar_decode(_txt, _sh)\n        _res.append({{'label': f'Check #{{_idx+1}}' if _hid else f'decode({{_txt}}, {{_sh}})', 'passed': (_act == _exp), 'actual': repr(_act), 'expected': repr(_exp), 'hidden': _hid}})\n    except Exception as _e:\n        _res.append({{'label': f'Check #{{_idx+1}}' if _hid else f'decode({{_txt}}, {{_sh}})', 'passed': False, 'actual': f'{{type(_e).__name__}}: {{_e}}', 'expected': repr(_exp), 'hidden': _hid}})\nprint('__EDUSYNC_JSON__' + json.dumps(_res))\n",
                req.source_code
            )
        };

        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": door.filename, "content": harness }],
            "stdin": "",
            "run_timeout": 3000
        });
        let res = http
            .post(piston_url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Sandbox unreachable: {e}")))?;
        let parsed: PistonResponse = res
            .json()
            .await
            .map_err(|e| AppError::Internal(format!("Invalid sandbox response: {e}")))?;
        let run = parsed.run.unwrap_or(PistonRun {
            stdout: Some(String::new()),
            stderr: Some("No execution output".to_string()),
            code: Some(1),
        });
        let stdout = run.stdout.unwrap_or_default();
        let stderr = run.stderr.unwrap_or_default();

        if !stderr.trim().is_empty() || run.code.unwrap_or(0) != 0 {
            let (err_type, raw_line, feedback) = Self::parse_python_error(&stderr);
            return Ok(PuzzleRunResponse {
                status: "ERROR".to_string(),
                stdout: String::new(),
                key_accepted: None,
                xp_awarded: 0,
                already_unlocked: false,
                error_type: err_type,
                line_number: raw_line.map(|ln| (ln - 1).max(1)),
                feedback,
                next_door_id,
                tests: Vec::new(),
            });
        }

        let user_stdout = stdout
            .lines()
            .filter(|l| !l.starts_with("__EDUSYNC_JSON__"))
            .collect::<Vec<_>>()
            .join("\n")
            .trim()
            .to_string();

        let json_slice = stdout
            .lines()
            .find_map(|l| l.strip_prefix("__EDUSYNC_JSON__"))
            .unwrap_or("[]");
        let parsed_arr: Vec<serde_json::Value> = serde_json::from_str(json_slice).unwrap_or_default();

        let mut tests = Vec::new();
        let mut passed_count = 0usize;
        for (idx, row) in parsed_arr.iter().enumerate() {
            let ok = row.get("passed").and_then(|v| v.as_bool()).unwrap_or(false);
            if ok { passed_count += 1; }
            let hidden = row.get("hidden").and_then(|v| v.as_bool()).unwrap_or(false);
            tests.push(PuzzleTestResultDto {
                index: idx + 1,
                label: row.get("label").and_then(|v| v.as_str()).unwrap_or("Check").to_string(),
                is_hidden: hidden,
                passed: ok,
                actual: if hidden { String::new() } else { row.get("actual").and_then(|v| v.as_str()).unwrap_or("—").to_string() },
                expected: if hidden { String::new() } else { row.get("expected").and_then(|v| v.as_str()).unwrap_or("—").to_string() },
            });
        }

        let all_fn_ok = !tests.is_empty() && passed_count == tests.len();
        if !attempt_unlock {
            return Ok(PuzzleRunResponse {
                status: if all_fn_ok { "TEST_OK".to_string() } else { "WRONG_KEY".to_string() },
                stdout: user_stdout,
                key_accepted: None,
                xp_awarded: 0,
                already_unlocked: false,
                error_type: None,
                line_number: None,
                feedback: if all_fn_ok {
                    "Sample & function checks passed! Tap Unlock Door to release the lock.".to_string()
                } else {
                    "Some checks failed — review the results below before unlocking.".to_string()
                },
                next_door_id,
                tests,
            });
        }

        if all_fn_ok {
            let first = Stage2Repo::record_puzzle_unlock(db, user_id, &door.door_id).await?;
            let xp_awarded = if first {
                let _ = GamificationService::award(
                    db,
                    user_id,
                    door.xp_reward,
                    door.coin_reward,
                    &format!("Unlocked Code Puzzle: {}", door.title),
                    Some(door.door_id.clone()),
                )
                .await;
                door.xp_reward
            } else {
                0
            };
            Ok(PuzzleRunResponse {
                status: "UNLOCKED".to_string(),
                stdout: user_stdout,
                key_accepted: Some(door.expected_key.clone()),
                xp_awarded,
                already_unlocked: !first,
                error_type: None,
                line_number: None,
                feedback: if first {
                    format!("Vault Unlocked! Key Accepted: {} (+{} XP earned)", door.expected_key, door.xp_reward)
                } else {
                    format!("Vault Unlocked! Key Accepted: {} (Already unlocked • Replay)", door.expected_key)
                },
                next_door_id,
                tests,
            })
        } else {
            let hint_msg = if door.door_id == "fib-lock" {
                "Vault Remains Locked — Wrong Key. Check base cases F(0) = 0, F(1) = 1, and make sure fib(n) returns the value (hardcoding print(55) won't unlock)."
            } else {
                "Vault Remains Locked — Wrong Key. Check modulo-26 wrap-around when shifting letters backwards."
            };
            Ok(PuzzleRunResponse {
                status: "WRONG_KEY".to_string(),
                stdout: user_stdout,
                key_accepted: None,
                xp_awarded: 0,
                already_unlocked: false,
                error_type: None,
                line_number: None,
                feedback: hint_msg.to_string(),
                next_door_id,
                tests,
            })
        }
    }

    fn predictor_catalog() -> Vec<(&'static str, &'static str, &'static str, &'static str, &'static str, Vec<&'static str>, usize, &'static str, i64, i64)> {
        // (id, language, filename, difficulty, code, options, correct_index, explanation, xp, coins)
        // All 10 snippets verified via isolated Python 3.10 (-I) subprocess.
        vec![
            (
                "oq1",
                "Python",
                "trace_slice.py",
                "Easy",
                "x = [1, 2, 3]\nprint(x[::-1])",
                vec!["[1, 2, 3]", "[3, 2, 1]", "3", "SyntaxError"],
                1,
                "Step 1: x holds [1, 2, 3].\nStep 2: Slicing [start:stop:step] with step = -1 walks backwards from the last element.\nResult: Returns a new reversed list [3, 2, 1] without mutating x.",
                25,
                10,
            ),
            (
                "oq2",
                "Python",
                "trace_cast.py",
                "Easy",
                "a = '5' + '5'\nprint(int(a) * 2)",
                vec!["10", "55", "110", "25"],
                2,
                "Step 1: '+' joins strings, so '5' + '5' becomes '55' (not 10).\nStep 2: int('55') converts it to integer 55.\nResult: 55 * 2 prints 110.",
                25,
                10,
            ),
            (
                "oq3",
                "Python",
                "trace_division.py",
                "Easy",
                "print(type(1 / 2))",
                vec!["<class 'int'>", "<class 'float'>", "<class 'double'>", "0.5"],
                1,
                "Step 1: In Python 3, true division '/' always yields a float (even for whole numbers).\nStep 2: 1 / 2 evaluates to 0.5.\nResult: type(0.5) prints <class 'float'>.",
                25,
                10,
            ),
            (
                "oq4",
                "Python",
                "trace_range.py",
                "Easy",
                "for i in range(1, 5, 2):\n    print(i)",
                vec!["1\n3", "1\n2\n3\n4", "2\n4", "1\n3\n5"],
                0,
                "Step 1: range(1, 5, 2) starts at 1, stops before 5, stepping by 2.\nStep 2: Generated values are 1 and 3 (5 is excluded).\nResult: Prints 1 then 3 on separate lines.",
                25,
                10,
            ),
            (
                "oq5",
                "Python",
                "trace_alias.py",
                "Medium",
                "a = [1, 2]\nb = a\nb.append(3)\nprint(len(a), len(b))",
                vec!["2 3", "3 3", "2 2", "TypeError"],
                1,
                "Step 1: b = a does NOT copy the list — both variables reference the same object.\nStep 2: b.append(3) mutates that shared list to [1, 2, 3].\nResult: Both len(a) and len(b) are 3, printing 3 3.",
                35,
                15,
            ),
            (
                "oq6",
                "Python",
                "trace_dict_get.py",
                "Medium",
                "d = {'a': 1, 'b': 2}\nprint(d.get('c', 0) + d['a'])",
                vec!["KeyError", "0", "1", "3"],
                2,
                "Step 1: d.get('c', 0) safely returns the default 0 instead of raising KeyError.\nStep 2: d['a'] evaluates to 1.\nResult: 0 + 1 prints 1.",
                35,
                15,
            ),
            (
                "oq7",
                "Python",
                "trace_default_arg.py",
                "Medium",
                "def f(x, acc=[]):\n    acc.append(x)\n    return acc\nprint(f(1))\nprint(f(2))",
                vec!["[1]\n[2]", "[1]\n[1, 2]", "[1, 2]\n[1, 2]", "TypeError"],
                1,
                "Step 1: Default mutable list acc=[] is created once when def f executes.\nStep 2: f(1) appends 1 and returns [1].\nStep 3: f(2) reuses that same list, printing [1, 2].",
                35,
                15,
            ),
            (
                "oq8",
                "Python",
                "trace_neg_slice.py",
                "Hard",
                "nums = [10, 20, 30, 40]\nprint(nums[-3:-1])",
                vec!["[20, 30]", "[20, 30, 40]", "[10, 20]", "IndexError"],
                0,
                "Step 1: Index -3 points to 20; index -1 points to 40.\nStep 2: Slice end index -1 is exclusive.\nResult: Returns [20, 30].",
                45,
                20,
            ),
            (
                "oq9",
                "Python",
                "trace_truthy.py",
                "Hard",
                "print(bool(\"False\"), bool(\"\"), bool([]))",
                vec!["False False False", "True False False", "True True False", "ValueError"],
                1,
                "Step 1: Any non-empty string (even \"False\") is truthy -> True.\nStep 2: Empty string \"\" and empty list [] are falsy -> False.\nResult: Prints True False False.",
                45,
                20,
            ),
            (
                "oq10",
                "Python",
                "trace_comp.py",
                "Hard",
                "x = [i * i for i in range(4) if i % 2 == 0]\nprint(sum(x))",
                vec!["4", "10", "14", "6"],
                0,
                "Step 1: range(4) produces 0, 1, 2, 3.\nStep 2: Even filter (i % 2 == 0) keeps 0 and 2.\nStep 3: Squares are [0, 4], and sum([0, 4]) prints 4.",
                45,
                20,
            ),
        ]
    }

    pub async fn next_predictor_snippet(
        db: &Database,
        user_id: &str,
        difficulty: Option<&str>,
        exclude_id: Option<&str>,
    ) -> Result<PredictorNextResponse, AppError> {
        let progress = Stage2Repo::get_predictor_progress(db, user_id).await?;
        let current_streak = progress.as_ref().map(|p| p.current_streak).unwrap_or(0);
        let best_streak = progress.as_ref().map(|p| p.best_streak).unwrap_or(0);
        let solved = progress.as_ref().map(|p| p.solved_snippet_ids.as_slice()).unwrap_or(&[]);
        let seen = progress.as_ref().map(|p| p.seen_snippet_ids.as_slice()).unwrap_or(&[]);
        let last_id = progress.as_ref().and_then(|p| p.last_snippet_id.as_deref());

        let catalog = Self::predictor_catalog();
        let total_count = catalog.len();
        let normalized = difficulty
            .map(|d| d.trim().to_ascii_lowercase())
            .filter(|d| !d.is_empty() && d != "all");

        let pool: Vec<_> = catalog
            .into_iter()
            .filter(|s| match normalized.as_deref() {
                Some("normal") | Some("medium") => s.3.eq_ignore_ascii_case("Medium"),
                Some("easy") => s.3.eq_ignore_ascii_case("Easy"),
                Some("hard") => s.3.eq_ignore_ascii_case("Hard"),
                _ => true,
            })
            .collect();

        let pick = pool
            .iter()
            .find(|s| !seen.iter().any(|x| x == s.0) && exclude_id != Some(s.0))
            .or_else(|| pool.iter().find(|s| exclude_id != Some(s.0) && last_id != Some(s.0)))
            .or_else(|| pool.iter().find(|s| exclude_id != Some(s.0)))
            .or_else(|| pool.first());

        let snippet = if let Some(s) = pick {
            let _ = Stage2Repo::mark_predictor_seen(db, user_id, s.0).await;
            Some(PredictorSnippetPublicDto {
                snippet_id: s.0.to_string(),
                language: s.1.to_string(),
                filename: s.2.to_string(),
                difficulty: s.3.to_string(),
                code: s.4.to_string(),
                options: s.5.iter().map(|o| (*o).to_string()).collect(),
                xp_reward: s.8,
                coin_reward: s.9,
                is_solved: solved.iter().any(|id| id == s.0),
            })
        } else {
            None
        };

        Ok(PredictorNextResponse {
            snippet,
            current_streak,
            best_streak,
            solved_count: solved.len(),
            total_count,
        })
    }

    pub async fn submit_predictor_answer(
        db: &Database,
        user_id: &str,
        req: PredictorSubmitRequest,
    ) -> Result<PredictorSubmitResponse, AppError> {
        let catalog = Self::predictor_catalog();
        let total_count = catalog.len();
        let s = catalog
            .into_iter()
            .find(|item| item.0 == req.snippet_id.trim())
            .ok_or_else(|| AppError::NotFound("Snippet not found".to_string()))?;

        let is_correct = req.selected_index == s.6;
        let (first_solve, prev_streak, new_streak, new_best, solved_count) =
            Stage2Repo::record_predictor_answer(db, user_id, s.0, is_correct).await?;

        let xp_awarded = if first_solve {
            let _ = GamificationService::award(
                db,
                user_id,
                s.8,
                s.9,
                &format!("Solved Output Predictor: {}", s.0),
                Some(s.0.to_string()),
            )
            .await;
            s.8
        } else {
            0
        };

        Ok(PredictorSubmitResponse {
            is_correct,
            correct_index: s.6,
            correct_option: s.5[s.6].to_string(),
            explanation: s.7.to_string(),
            streak: new_streak,
            best_streak: new_best,
            previous_streak: prev_streak,
            xp_awarded,
            already_solved: is_correct && !first_solve,
            solved_count,
            total_count,
        })
    }

    pub async fn skip_predictor_snippet(
        db: &Database,
        user_id: &str,
        req: PredictorSkipRequest,
    ) -> Result<PredictorSkipResponse, AppError> {
        let (streak, best_streak) =
            Stage2Repo::reset_predictor_streak(db, user_id, req.snippet_id.trim()).await?;
        Ok(PredictorSkipResponse {
            streak,
            best_streak,
        })
    }

    pub async fn run_playground(
        db: &Database,
        http: &reqwest::Client,
        piston_url: &str,
        user_id: &str,
        req: PlaygroundRunRequest,
    ) -> Result<PlaygroundRunResponse, AppError> {
        let lang = req.language.trim().to_lowercase();
        let (norm_lang, version, filename) = match lang.as_str() {
            "python" | "py" | "python3" => ("python", "3.10.0", "main.py"),
            "javascript" | "js" | "node" => ("javascript", "18.15.0", "main.js"),
            "c++" | "cpp" => ("c++", "10.2.0", "main.cpp"),
            _ => {
                return Err(AppError::BadRequest(format!(
                    "Unsupported Playground language: {lang}"
                )));
            }
        };

        if req.source_code.trim().is_empty() || req.source_code.len() > 32_000 {
            return Err(AppError::BadRequest("Invalid source code size".to_string()));
        }
        if req.stdin.len() > 16_000 {
            return Err(AppError::BadRequest("stdin exceeds maximum size".to_string()));
        }

        if norm_lang == "python" {
            if let Some(msg) = Self::detect_unsafe_python(&req.source_code) {
                let runs_count = Stage2Repo::count_user_runs(db, user_id).await.unwrap_or(0);
                return Ok(PlaygroundRunResponse {
                    status: "ERROR".to_string(),
                    language: norm_lang.to_string(),
                    stdout: String::new(),
                    stderr: msg.clone(),
                    exit_code: 1,
                    execution_time_ms: 0,
                    runs_count,
                    error_type: Some("RestrictedImport".to_string()),
                    message: Some(msg),
                });
            }
        }

        let started = std::time::Instant::now();
        let exec = Self::run_piston(
            http,
            piston_url,
            norm_lang,
            version,
            filename,
            &req.source_code,
            &req.stdin,
        )
        .await;
        let elapsed_ms = started.elapsed().as_millis() as i64;

        match exec {
            Ok((raw_out, raw_err, exit_code)) => {
                // Enforce 8 KB combined stdout/stderr cap cleanly
                let cap = 8192usize;
                let stdout: String = raw_out.chars().take(cap).collect();
                let remain = cap.saturating_sub(stdout.len()).max(1024);
                let stderr: String = raw_err.chars().take(remain).collect();

                let _ = Stage2Repo::insert_history(
                    db,
                    &CodeRunHistoryDoc {
                        id: format!("cr-{}", Uuid::new_v4()),
                        user_id: user_id.to_string(),
                        language: norm_lang.to_string(),
                        challenge_id: Some("playground".to_string()),
                        exit_code,
                        created_at: now_utc(),
                    },
                )
                .await;
                let runs_count = Stage2Repo::count_user_runs(db, user_id).await.unwrap_or(1);

                let (status, error_type) = if exit_code == 0 {
                    ("SUCCESS".to_string(), None)
                } else {
                    let err_kind = if norm_lang == "c++" && stderr.to_lowercase().contains("error:") {
                        "CompileError"
                    } else if norm_lang == "python" && stderr.contains("SyntaxError") {
                        "SyntaxError"
                    } else if stderr.to_lowercase().contains("timeout")
                        || stderr.to_lowercase().contains("timed out")
                    {
                        "TimedOut"
                    } else {
                        "RuntimeError"
                    };
                    ("ERROR".to_string(), Some(err_kind.to_string()))
                };

                Ok(PlaygroundRunResponse {
                    status,
                    language: norm_lang.to_string(),
                    stdout,
                    stderr,
                    exit_code,
                    execution_time_ms: elapsed_ms,
                    runs_count,
                    error_type,
                    message: None,
                })
            }
            Err(err) => {
                let runs_count = Stage2Repo::count_user_runs(db, user_id).await.unwrap_or(0);
                Ok(PlaygroundRunResponse {
                    status: "UNAVAILABLE".to_string(),
                    language: norm_lang.to_string(),
                    stdout: String::new(),
                    stderr: String::new(),
                    exit_code: -1,
                    execution_time_ms: elapsed_ms,
                    runs_count,
                    error_type: Some("RuntimeUnavailable".to_string()),
                    message: Some(format!(
                        "The {} sandbox runtime is temporarily unavailable ({}).",
                        norm_lang,
                        err
                    )),
                })
            }
        }
    }
}
