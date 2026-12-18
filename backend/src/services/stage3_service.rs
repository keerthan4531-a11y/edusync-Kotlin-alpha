use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage3::{
    CreateProjectRequest, FileVersionDoc, ProblemStatementDoc, ProjectDoc, ProjectFileDoc,
    SendTeamMessageRequest, TeamMessageDoc, UpsertFileRequest, VerifyProjectRequest,
};
use crate::repositories::{stage3_repo::Stage3Repo, user_repo::UserRepo};
use crate::services::gamification_service::GamificationService;
use crate::ws::hub::{WsEvent, WsHub};

pub struct Stage3Service;

impl Stage3Service {
    pub async fn list_problems(db: &Database) -> Result<Vec<ProblemStatementDoc>, AppError> {
        Stage3Repo::list_problems(db).await
    }

    pub async fn create_project(
        db: &Database,
        owner_id: &str,
        req: CreateProjectRequest,
    ) -> Result<ProjectDoc, AppError> {
        let name = req.name.trim();
        if name.len() < 3 {
            return Err(AppError::BadRequest("Project name too short".to_string()));
        }
        let user = UserRepo::find_by_id(db, owner_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let proj = ProjectDoc {
            id: format!("proj-{}", Uuid::new_v4()),
            name: name.to_string(),
            description: req.description.trim().to_string(),
            owner_id: user.id.clone(),
            owner_name: user.name.clone(),
            team_name: format!("{name} Team"),
            member_ids: vec![user.id],
            problem_statement_id: req.problem_statement_id,
            status: "ACTIVE".to_string(),
            verified_by_faculty: None,
            updated_at: now_utc(),
        };
        Stage3Repo::insert_project(db, &proj).await?;

        let starter = ProjectFileDoc {
            id: format!("pf-{}", Uuid::new_v4()),
            project_id: proj.id.clone(),
            path: "main.py".to_string(),
            content: format!("# {}\nprint('EduSync Stage 3 Ready')\n", proj.name),
            language: "python".to_string(),
            updated_by: user.name,
            updated_at: now_utc(),
        };
        Stage3Repo::upsert_file(db, &starter).await?;
        Ok(proj)
    }

    pub async fn upsert_file(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        project_id: &str,
        req: UpsertFileRequest,
    ) -> Result<ProjectFileDoc, AppError> {
        let proj = Stage3Repo::find_project(db, project_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
        if !proj.member_ids.iter().any(|m| m == user_id) {
            return Err(AppError::Forbidden("Not a project team member".to_string()));
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let file = ProjectFileDoc {
            id: format!("pf-{}", Uuid::new_v4()),
            project_id: project_id.to_string(),
            path: req.path.trim().to_string(),
            content: req.content,
            language: req.language.unwrap_or_else(|| "text".to_string()),
            updated_by: user.name.clone(),
            updated_at: now_utc(),
        };
        Stage3Repo::upsert_file(db, &file).await?;

        let _ = Stage3Repo::insert_version(
            db,
            &FileVersionDoc {
                id: format!("fv-{}", Uuid::new_v4()),
                project_id: project_id.to_string(),
                file_id: file.id.clone(),
                path: file.path.clone(),
                content: file.content.clone(),
                author_name: user.name,
                created_at: now_utc(),
            },
        )
        .await;

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "PROJECT_FILE_UPDATED".to_string(),
                    payload: serde_json::json!({ "path": file.path, "updated_by": file.updated_by }),
                },
            )
            .await;

        Ok(file)
    }

    pub async fn send_message(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        project_id: &str,
        req: SendTeamMessageRequest,
    ) -> Result<TeamMessageDoc, AppError> {
        let proj = Stage3Repo::find_project(db, project_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
        if !proj.member_ids.iter().any(|m| m == user_id) {
            return Err(AppError::Forbidden("Not a project team member".to_string()));
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let msg = TeamMessageDoc {
            id: format!("tm-{}", Uuid::new_v4()),
            project_id: project_id.to_string(),
            sender_id: user.id,
            sender_name: user.name,
            message: req.message.trim().to_string(),
            created_at: now_utc(),
        };
        Stage3Repo::insert_message(db, &msg).await?;

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "TEAM_CHAT_NEW".to_string(),
                    payload: serde_json::json!({
                        "sender_name": msg.sender_name,
                        "message": msg.message
                    }),
                },
            )
            .await;

        Ok(msg)
    }

    pub async fn verify_project(
        db: &Database,
        user_id: &str,
        project_id: &str,
        req: VerifyProjectRequest,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Stage3Repo::find_project(db, project_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
        if proj.status == "VERIFIED" {
            return Err(AppError::Conflict("Project already verified".to_string()));
        }
        let updated = Stage3Repo::verify_project(db, project_id, req.faculty_advisor.trim())
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;

        let _ = GamificationService::award(
            db,
            user_id,
            100,
            50,
            &format!("Project submitted for verification: {}", updated.name),
            Some(updated.id.clone()),
        )
        .await;

        Ok(updated)
    }
}
