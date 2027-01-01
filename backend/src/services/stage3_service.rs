use mongodb::{bson::Document, Database};
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage3::{
    AddMemberRequest, CreateProjectRequest, DeleteFileResponse, DiscoverTeamDto, FileVersionDoc,
    ProblemStatementDoc, ProjectDoc, ProjectFileDoc, SendTeamMessageRequest, TeamMessageDoc,
    UpdateProjectRequest, UpsertFileRequest, VerifyProjectRequest,
};
use crate::repositories::{stage3_repo::Stage3Repo, user_repo::UserRepo};
use crate::services::gamification_service::GamificationService;
use crate::ws::hub::{WsEvent, WsHub};

const MAX_PROJECT_MEMBERS: usize = 8;
const MAX_FILE_BYTES: usize = 200 * 1024;
const MAX_MESSAGE_CHARS: usize = 2000;
const MAX_PATH_CHARS: usize = 200;
const MAX_PROJECT_NAME_CHARS: usize = 80;
const MAX_DESCRIPTION_CHARS: usize = 1000;

pub struct Stage3Service;

impl Stage3Service {
    fn validate_file_path(raw: &str) -> Result<String, AppError> {
        let normalized = raw.trim().replace('\\', "/");
        if normalized.is_empty() {
            return Err(AppError::BadRequest("File path cannot be empty".to_string()));
        }
        if normalized.len() > MAX_PATH_CHARS {
            return Err(AppError::BadRequest(format!(
                "File path exceeds maximum length ({MAX_PATH_CHARS} chars)"
            )));
        }
        if normalized.starts_with('/')
            || normalized.contains('\0')
            || normalized.chars().any(|c| c.is_control())
        {
            return Err(AppError::BadRequest("Invalid file path".to_string()));
        }
        for segment in normalized.split('/') {
            if segment.is_empty() || segment == "." || segment == ".." {
                return Err(AppError::BadRequest(
                    "Path traversal and empty segments are not allowed".to_string(),
                ));
            }
        }
        Ok(normalized)
    }

    fn validate_file_content(content: &str) -> Result<(), AppError> {
        if content.len() > MAX_FILE_BYTES {
            return Err(AppError::BadRequest(
                "File size exceeds 200 KB limit".to_string(),
            ));
        }
        Ok(())
    }

    fn validate_message(raw: &str) -> Result<String, AppError> {
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            return Err(AppError::BadRequest("Message cannot be empty".to_string()));
        }
        if trimmed.chars().count() > MAX_MESSAGE_CHARS {
            return Err(AppError::BadRequest(format!(
                "Message exceeds maximum length ({MAX_MESSAGE_CHARS} characters)"
            )));
        }
        Ok(trimmed.to_string())
    }

    pub async fn list_problems(db: &Database) -> Result<Vec<ProblemStatementDoc>, AppError> {
        Stage3Repo::list_problems(db).await
    }

    pub async fn require_access(
        db: &Database,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Stage3Repo::find_project(db, project_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
        if !is_staff && !proj.member_ids.iter().any(|m| m == user_id) {
            return Err(AppError::Forbidden(
                "Only project team members or staff can access this project".to_string(),
            ));
        }
        Ok(proj)
    }

    pub async fn list_projects_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<ProjectDoc>, AppError> {
        Stage3Repo::list_projects_for_user(db, user_id).await
    }

    pub async fn list_discover_teams(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<DiscoverTeamDto>, AppError> {
        let projects = Stage3Repo::list_discover_projects(db, user_id).await?;
        let teams = projects
            .into_iter()
            .filter(|p| p.member_ids.len() < MAX_PROJECT_MEMBERS)
            .map(|p| DiscoverTeamDto {
                id: p.id,
                name: p.name,
                team_name: p.team_name,
                description: p.description,
                owner_name: p.owner_name,
                problem_statement_id: p.problem_statement_id,
                member_count: p.member_ids.len(),
                status: p.status,
            })
            .collect();
        Ok(teams)
    }

    pub async fn join_project(
        db: &Database,
        user_id: &str,
        project_id: &str,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Stage3Repo::find_project(db, project_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
        if proj.member_ids.iter().any(|m| m == user_id) {
            return Ok(proj);
        }
        if proj.status != "ACTIVE" {
            return Err(AppError::BadRequest(
                "Cannot join a project that is no longer active".to_string(),
            ));
        }
        if proj.member_ids.len() >= MAX_PROJECT_MEMBERS {
            return Err(AppError::BadRequest(format!(
                "Project team has reached maximum size ({MAX_PROJECT_MEMBERS} members)"
            )));
        }
        Stage3Repo::add_member(db, project_id, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))
    }

    pub async fn list_files(
        db: &Database,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
    ) -> Result<Vec<ProjectFileDoc>, AppError> {
        Self::require_access(db, user_id, is_staff, project_id).await?;
        Stage3Repo::list_files(db, project_id).await
    }

    pub async fn list_versions(
        db: &Database,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
    ) -> Result<Vec<FileVersionDoc>, AppError> {
        Self::require_access(db, user_id, is_staff, project_id).await?;
        Stage3Repo::list_versions(db, project_id).await
    }

    pub async fn list_messages(
        db: &Database,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
    ) -> Result<Vec<TeamMessageDoc>, AppError> {
        Self::require_access(db, user_id, is_staff, project_id).await?;
        Stage3Repo::list_messages(db, project_id).await
    }

    pub async fn create_project(
        db: &Database,
        owner_id: &str,
        req: CreateProjectRequest,
    ) -> Result<ProjectDoc, AppError> {
        let name = req.name.trim();
        if name.len() < 3 || name.chars().count() > MAX_PROJECT_NAME_CHARS {
            return Err(AppError::BadRequest(format!(
                "Project name must be between 3 and {MAX_PROJECT_NAME_CHARS} characters"
            )));
        }
        let desc = req.description.trim();
        if desc.chars().count() > MAX_DESCRIPTION_CHARS {
            return Err(AppError::BadRequest(format!(
                "Description exceeds maximum length ({MAX_DESCRIPTION_CHARS} characters)"
            )));
        }
        let user = UserRepo::find_by_id(db, owner_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let proj = ProjectDoc {
            id: format!("proj-{}", Uuid::new_v4()),
            name: name.to_string(),
            description: desc.to_string(),
            owner_id: user.id.clone(),
            owner_name: user.name.clone(),
            team_name: format!("{name} Team"),
            member_ids: vec![user.id],
            problem_statement_id: req.problem_statement_id.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()),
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

    pub async fn update_project(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
        req: UpdateProjectRequest,
    ) -> Result<ProjectDoc, AppError> {
        Self::require_access(db, user_id, is_staff, project_id).await?;
        let mut set_doc = Document::new();

        if let Some(raw_name) = req.name {
            let name = raw_name.trim();
            if name.len() < 3 || name.chars().count() > MAX_PROJECT_NAME_CHARS {
                return Err(AppError::BadRequest(format!(
                    "Project name must be between 3 and {MAX_PROJECT_NAME_CHARS} characters"
                )));
            }
            set_doc.insert("name", name.to_string());
        }
        if let Some(raw_desc) = req.description {
            let desc = raw_desc.trim();
            if desc.chars().count() > MAX_DESCRIPTION_CHARS {
                return Err(AppError::BadRequest(format!(
                    "Description exceeds maximum length ({MAX_DESCRIPTION_CHARS} characters)"
                )));
            }
            set_doc.insert("description", desc.to_string());
        }
        if let Some(raw_team) = req.team_name {
            let team = raw_team.trim();
            if team.len() < 2 || team.chars().count() > MAX_PROJECT_NAME_CHARS {
                return Err(AppError::BadRequest(format!(
                    "Team name must be between 2 and {MAX_PROJECT_NAME_CHARS} characters"
                )));
            }
            set_doc.insert("team_name", team.to_string());
        }
        if let Some(raw_ps) = req.problem_statement_id {
            let ps = raw_ps.trim();
            if ps.is_empty() {
                set_doc.insert("problem_statement_id", mongodb::bson::Bson::Null);
            } else {
                set_doc.insert("problem_statement_id", ps.to_string());
            }
        }

        if set_doc.is_empty() {
            return Err(AppError::BadRequest("No fields provided to update".to_string()));
        }

        let updated = Stage3Repo::update_project(db, project_id, set_doc)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "PROJECT_UPDATED".to_string(),
                    payload: serde_json::json!({
                        "project_id": updated.id,
                        "name": updated.name,
                        "problem_statement_id": updated.problem_statement_id
                    }),
                },
            )
            .await;

        Ok(updated)
    }

    pub async fn add_member_by_request(
        db: &Database,
        ws_hub: &WsHub,
        actor_id: &str,
        is_staff: bool,
        project_id: &str,
        req: AddMemberRequest,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Self::require_access(db, actor_id, is_staff, project_id).await?;
        if proj.status != "ACTIVE" {
            return Err(AppError::BadRequest(
                "Cannot modify members of an inactive project".to_string(),
            ));
        }

        let target = if let Some(uid) = req.user_id.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            UserRepo::find_by_id(db, uid).await?
        } else if let Some(email) = req.email.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            UserRepo::find_by_email(db, email).await?
        } else if let Some(reg) = req.register_number.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            UserRepo::find_by_register_number(db, reg).await?
        } else {
            return Err(AppError::BadRequest(
                "Provide user_id, email, or register_number".to_string(),
            ));
        }
        .ok_or_else(|| AppError::NotFound("Target user not found".to_string()))?;

        if proj.member_ids.iter().any(|m| m == &target.id) {
            return Ok(proj);
        }
        if proj.member_ids.len() >= MAX_PROJECT_MEMBERS {
            return Err(AppError::BadRequest(format!(
                "Project team has reached maximum size ({MAX_PROJECT_MEMBERS} members)"
            )));
        }

        let updated = Stage3Repo::add_member(db, project_id, &target.id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "PROJECT_MEMBER_JOINED".to_string(),
                    payload: serde_json::json!({
                        "project_id": project_id,
                        "user_id": target.id,
                        "name": target.name
                    }),
                },
            )
            .await;

        Ok(updated)
    }

    pub async fn remove_member(
        db: &Database,
        ws_hub: &WsHub,
        actor_id: &str,
        is_staff: bool,
        project_id: &str,
        target_user_id: &str,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Self::require_access(db, actor_id, is_staff, project_id).await?;
        let target_id = target_user_id.trim();
        if target_id == proj.owner_id {
            return Err(AppError::BadRequest(
                "Project owner cannot be removed from the team".to_string(),
            ));
        }
        let can_remove = is_staff || actor_id == proj.owner_id || actor_id == target_id;
        if !can_remove {
            return Err(AppError::Forbidden(
                "Only the project owner or staff can remove other members".to_string(),
            ));
        }
        if !proj.member_ids.iter().any(|m| m == target_id) {
            return Err(AppError::NotFound("Member not found in this project".to_string()));
        }

        let updated = Stage3Repo::remove_member(db, project_id, target_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "PROJECT_MEMBER_LEFT".to_string(),
                    payload: serde_json::json!({
                        "project_id": project_id,
                        "user_id": target_id
                    }),
                },
            )
            .await;

        Ok(updated)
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
        let safe_path = Self::validate_file_path(&req.path)?;
        Self::validate_file_content(&req.content)?;

        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let file = ProjectFileDoc {
            id: format!("pf-{}", Uuid::new_v4()),
            project_id: project_id.to_string(),
            path: safe_path,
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

    pub async fn delete_file(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        is_staff: bool,
        project_id: &str,
        file_id: &str,
    ) -> Result<DeleteFileResponse, AppError> {
        Self::require_access(db, user_id, is_staff, project_id).await?;
        let existing = Stage3Repo::find_file_by_id(db, project_id, file_id)
            .await?
            .ok_or_else(|| AppError::NotFound("File not found".to_string()))?;
        let deleted = Stage3Repo::delete_file(db, project_id, file_id).await?;
        if !deleted {
            return Err(AppError::NotFound("File not found".to_string()));
        }

        ws_hub
            .send_to_room(
                &format!("project:{project_id}"),
                WsEvent {
                    event_type: "PROJECT_FILE_DELETED".to_string(),
                    payload: serde_json::json!({
                        "project_id": project_id,
                        "file_id": existing.id,
                        "path": existing.path
                    }),
                },
            )
            .await;

        Ok(DeleteFileResponse {
            deleted: true,
            file_id: existing.id,
            path: existing.path,
        })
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
        let message = Self::validate_message(&req.message)?;
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let msg = TeamMessageDoc {
            id: format!("tm-{}", Uuid::new_v4()),
            project_id: project_id.to_string(),
            sender_id: user.id,
            sender_name: user.name,
            message,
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
        is_staff: bool,
        project_id: &str,
        req: VerifyProjectRequest,
    ) -> Result<ProjectDoc, AppError> {
        let proj = Self::require_access(db, user_id, is_staff, project_id).await?;
        if proj.status == "VERIFIED" {
            return Err(AppError::Conflict("Project already verified".to_string()));
        }
        let updated = Stage3Repo::verify_project(db, project_id, req.faculty_advisor.trim())
            .await?
            .ok_or_else(|| AppError::Conflict("Project already verified".to_string()))?;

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
