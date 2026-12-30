use mongodb::Database;
use serde::Deserialize;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage2::{
    ArenaExample, ArenaJudgeRequest, ArenaJudgeResponse, ArenaProblemDto, ArenaTestCase,
    ArenaTestResultDto, BossBattleActionRequest, BossBattleActionResponse, BossBattleDto,
    BossBattleDraftRequest, BossStrikeResultDto, BossTestCase, BugHunterTestCase,
    BugHunterTestResultDto, BugHunterTicketDto, BugHunterVerifyRequest, BugHunterVerifyResponse,
    CodeBattleConfigResponse, CodeBattleDifficultyConfig, CodeBattleEvalRequest,
    CodeBattleEvalResponse, CodeBattleExample, CodeBattleForfeitRequest, CodeBattleMatchDoc,
    CodeBattleProblemDto, CodeBattleStartRequest, CodeBattleStartResponse, CodeBattleTestCase,
    CodeBattleTestResultDto, CodeQuestCatalogResponse, CodeQuestDraftRequest,
    CodeQuestMissionDto, CodeQuestRunRequest, CodeQuestRunResponse, CodeRunHistoryDoc,
    CodeRunRequest, CodeRunResponse, CodeSolveDoc, CodingChallengeDoc,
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
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Fallback sandbox unreachable: {e}")))?;

        if !res.status().is_success() {
            return Err(AppError::Internal(format!(
                "Fallback sandbox returned HTTP {}",
                res.status()
            )));
        }

        let parsed: WandboxResponse = res
            .json()
            .await
            .map_err(|e| AppError::Internal(format!("Invalid fallback sandbox response: {e}")))?;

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

    async fn run_piston(
        http: &reqwest::Client,
        piston_url: &str,
        piston_lang: &str,
        version: &str,
        filename: &str,
        source_code: &str,
        stdin: &str,
    ) -> Result<(String, String, i32), AppError> {
        let payload = serde_json::json!({
            "language": piston_lang,
            "version": version,
            "files": [{ "name": filename, "content": source_code }],
            "stdin": stdin
        });

        let piston_attempt = http.post(piston_url).json(&payload).send().await;
        match piston_attempt {
            Ok(res) if res.status().is_success() => {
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
            Ok(res) => {
                tracing::warn!(
                    status = %res.status(),
                    url = %piston_url,
                    "Primary Piston sandbox rejected request; falling back to Wandbox"
                );
            }
            Err(e) => {
                tracing::warn!(
                    error = %e,
                    url = %piston_url,
                    "Primary Piston sandbox unreachable; falling back to Wandbox"
                );
            }
        }

        // Public emkc.org Piston became whitelist-only (401) in Feb 2026.
        // Fall back transparently to free zero-key Wandbox so all Stage 2 modes stay live.
        Self::run_wandbox(http, piston_lang, source_code, stdin).await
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

        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": "quest_mission.py", "content": req.source_code }],
            "stdin": "",
            "run_timeout": 3000
        });
        let res = http
            .post(piston_url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Sandbox unreachable: {e}")))?;
        if !res.status().is_success() {
            return Err(AppError::Internal(format!("Sandbox returned HTTP {}", res.status())));
        }
        let parsed: PistonResponse = res
            .json()
            .await
            .map_err(|e| AppError::Internal(format!("Invalid sandbox response: {e}")))?;
        let run = parsed.run.unwrap_or(PistonRun {
            stdout: Some(String::new()),
            stderr: Some("No execution output".to_string()),
            code: Some(1),
        });

        let mut stdout = Self::normalize_output(&run.stdout.unwrap_or_default());
        let mut stderr = run.stderr.unwrap_or_default();
        if stdout.len() > 4096 {
            stdout.truncate(4096);
        }
        if stderr.len() > 4096 {
            stderr.truncate(4096);
        }
        let exit_code = run.code.unwrap_or(0);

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
        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": "solution.py", "content": harness }],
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

        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": "patch.py", "content": harness }],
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

        let payload = serde_json::json!({
            "language": "python",
            "version": "3.10.0",
            "files": [{ "name": "boss_raid.py", "content": harness }],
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

        let payload = serde_json::json!({
            "language": piston_lang,
            "version": version,
            "files": [{ "name": filename, "content": harness }],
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
}
