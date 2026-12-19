use mongodb::Database;
use serde::Deserialize;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage2::{
    CodeRunHistoryDoc, CodeRunRequest, CodeRunResponse, CodeSolveDoc, CodingChallengeDoc,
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

        let res = http
            .post(piston_url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| AppError::Internal(format!("Sandbox unreachable: {e}")))?;

        if !res.status().is_success() {
            return Err(AppError::Internal(format!(
                "Sandbox returned HTTP {}",
                res.status()
            )));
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

        Ok((
            run.stdout.unwrap_or_default(),
            run.stderr.unwrap_or_default(),
            run.code.unwrap_or(0),
        ))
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
}
