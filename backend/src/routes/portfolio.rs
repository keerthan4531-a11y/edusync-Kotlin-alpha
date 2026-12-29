use axum::{
    extract::{Path, State},
    routing::{get, put},
    Json, Router,
};
use mongodb::{bson::doc, options::FindOptions, Database};
use uuid::Uuid;

use crate::core::{error::AppError, response::ApiResponse, time::now_utc};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::portfolio::{
    ExperienceDoc, OtherCertificateDoc, SaveExperienceRequest, SaveOtherCertificateRequest,
    SaveStudentProjectRequest, StudentProjectDoc,
};
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/api/portfolio/other-certificates",
            get(list_other_certs).post(create_other_cert),
        )
        .route(
            "/api/portfolio/other-certificates/:id",
            put(update_other_cert).delete(delete_other_cert),
        )
        .route(
            "/api/portfolio/experiences",
            get(list_experiences).post(create_experience),
        )
        .route(
            "/api/portfolio/experiences/:id",
            put(update_experience).delete(delete_experience),
        )
        .route(
            "/api/portfolio/projects",
            get(list_projects).post(create_project),
        )
        .route(
            "/api/portfolio/projects/:id",
            put(update_project).delete(delete_project),
        )
}

async fn list_for_user<T: serde::de::DeserializeOwned + Send + Sync + Unpin>(
    db: &Database,
    coll_name: &str,
    user_id: &str,
) -> Result<Vec<T>, AppError> {
    let opts = FindOptions::builder()
        .sort(doc! { "created_at": -1 })
        .limit(100)
        .build();
    let mut cursor = db
        .collection::<T>(coll_name)
        .find(doc! { "user_id": user_id })
        .with_options(opts)
        .await?;
    let mut items = Vec::new();
    while cursor.advance().await? {
        items.push(cursor.deserialize_current()?);
    }
    Ok(items)
}

async fn list_other_certs(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<OtherCertificateDoc>>, AppError> {
    let items = list_for_user(&state.db, "other_certificates", &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn create_other_cert(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<SaveOtherCertificateRequest>,
) -> Result<ApiResponse<OtherCertificateDoc>, AppError> {
    let title = req.title.trim();
    let issuer = req.issuer.trim();
    if title.is_empty() || issuer.is_empty() {
        return Err(AppError::BadRequest(
            "Title and issuer are required".to_string(),
        ));
    }
    let item = OtherCertificateDoc {
        id: format!("oc-{}", Uuid::new_v4().simple()),
        user_id: auth.user_id,
        title: title.to_string(),
        issuer: issuer.to_string(),
        issue_date: req.issue_date.unwrap_or_default().trim().to_string(),
        credential_url: req.credential_url.unwrap_or_default().trim().to_string(),
        created_at: now_utc().to_rfc3339(),
    };
    state
        .db
        .collection::<OtherCertificateDoc>("other_certificates")
        .insert_one(&item)
        .await?;
    Ok(ApiResponse::ok(item))
}

async fn update_other_cert(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
    Json(req): Json<SaveOtherCertificateRequest>,
) -> Result<ApiResponse<OtherCertificateDoc>, AppError> {
    let title = req.title.trim();
    let issuer = req.issuer.trim();
    if title.is_empty() || issuer.is_empty() {
        return Err(AppError::BadRequest(
            "Title and issuer are required".to_string(),
        ));
    }
    let issue_date = req.issue_date.unwrap_or_default();
    let credential_url = req.credential_url.unwrap_or_default();
    let updated = state
        .db
        .collection::<OtherCertificateDoc>("other_certificates")
        .find_one_and_update(
            doc! { "_id": id, "user_id": auth.user_id },
            doc! {
                "$set": {
                    "title": title,
                    "issuer": issuer,
                    "issue_date": issue_date.trim(),
                    "credential_url": credential_url.trim()
                }
            },
        )
        .return_document(mongodb::options::ReturnDocument::After)
        .await?
        .ok_or_else(|| AppError::NotFound("Certificate not found".to_string()))?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_other_cert(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    let result = state
        .db
        .collection::<mongodb::bson::Document>("other_certificates")
        .delete_one(doc! { "_id": id, "user_id": auth.user_id })
        .await?;
    if result.deleted_count == 0 {
        return Err(AppError::NotFound("Certificate not found".to_string()));
    }
    Ok(ApiResponse::ok(serde_json::json!({ "deleted": true })))
}

async fn list_experiences(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<ExperienceDoc>>, AppError> {
    let items = list_for_user(&state.db, "student_experiences", &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn create_experience(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<SaveExperienceRequest>,
) -> Result<ApiResponse<ExperienceDoc>, AppError> {
    let role_title = req.role_title.trim();
    let organization = req.organization.trim();
    if role_title.is_empty() || organization.is_empty() {
        return Err(AppError::BadRequest(
            "Role title and organization are required".to_string(),
        ));
    }
    let item = ExperienceDoc {
        id: format!("exp-{}", Uuid::new_v4().simple()),
        user_id: auth.user_id,
        role_title: role_title.to_string(),
        organization: organization.to_string(),
        duration: req.duration.unwrap_or_default().trim().to_string(),
        description: req.description.unwrap_or_default().trim().to_string(),
        created_at: now_utc().to_rfc3339(),
    };
    state
        .db
        .collection::<ExperienceDoc>("student_experiences")
        .insert_one(&item)
        .await?;
    Ok(ApiResponse::ok(item))
}

async fn update_experience(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
    Json(req): Json<SaveExperienceRequest>,
) -> Result<ApiResponse<ExperienceDoc>, AppError> {
    let role_title = req.role_title.trim();
    let organization = req.organization.trim();
    if role_title.is_empty() || organization.is_empty() {
        return Err(AppError::BadRequest(
            "Role title and organization are required".to_string(),
        ));
    }
    let duration = req.duration.unwrap_or_default();
    let description = req.description.unwrap_or_default();
    let updated = state
        .db
        .collection::<ExperienceDoc>("student_experiences")
        .find_one_and_update(
            doc! { "_id": id, "user_id": auth.user_id },
            doc! {
                "$set": {
                    "role_title": role_title,
                    "organization": organization,
                    "duration": duration.trim(),
                    "description": description.trim()
                }
            },
        )
        .return_document(mongodb::options::ReturnDocument::After)
        .await?
        .ok_or_else(|| AppError::NotFound("Experience not found".to_string()))?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_experience(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    let result = state
        .db
        .collection::<mongodb::bson::Document>("student_experiences")
        .delete_one(doc! { "_id": id, "user_id": auth.user_id })
        .await?;
    if result.deleted_count == 0 {
        return Err(AppError::NotFound("Experience not found".to_string()));
    }
    Ok(ApiResponse::ok(serde_json::json!({ "deleted": true })))
}

async fn list_projects(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<StudentProjectDoc>>, AppError> {
    let items = list_for_user(&state.db, "student_projects", &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn create_project(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<SaveStudentProjectRequest>,
) -> Result<ApiResponse<StudentProjectDoc>, AppError> {
    let title = req.title.trim();
    if title.is_empty() {
        return Err(AppError::BadRequest("Project title is required".to_string()));
    }
    let item = StudentProjectDoc {
        id: format!("prj-{}", Uuid::new_v4().simple()),
        user_id: auth.user_id,
        title: title.to_string(),
        tech_stack: req.tech_stack.unwrap_or_default().trim().to_string(),
        summary: req.summary.unwrap_or_default().trim().to_string(),
        project_url: req.project_url.unwrap_or_default().trim().to_string(),
        created_at: now_utc().to_rfc3339(),
    };
    state
        .db
        .collection::<StudentProjectDoc>("student_projects")
        .insert_one(&item)
        .await?;
    Ok(ApiResponse::ok(item))
}

async fn update_project(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
    Json(req): Json<SaveStudentProjectRequest>,
) -> Result<ApiResponse<StudentProjectDoc>, AppError> {
    let title = req.title.trim();
    if title.is_empty() {
        return Err(AppError::BadRequest("Project title is required".to_string()));
    }
    let tech_stack = req.tech_stack.unwrap_or_default();
    let summary = req.summary.unwrap_or_default();
    let project_url = req.project_url.unwrap_or_default();
    let updated = state
        .db
        .collection::<StudentProjectDoc>("student_projects")
        .find_one_and_update(
            doc! { "_id": id, "user_id": auth.user_id },
            doc! {
                "$set": {
                    "title": title,
                    "tech_stack": tech_stack.trim(),
                    "summary": summary.trim(),
                    "project_url": project_url.trim()
                }
            },
        )
        .return_document(mongodb::options::ReturnDocument::After)
        .await?
        .ok_or_else(|| AppError::NotFound("Project not found".to_string()))?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_project(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    let result = state
        .db
        .collection::<mongodb::bson::Document>("student_projects")
        .delete_one(doc! { "_id": id, "user_id": auth.user_id })
        .await?;
    if result.deleted_count == 0 {
        return Err(AppError::NotFound("Project not found".to_string()));
    }
    Ok(ApiResponse::ok(serde_json::json!({ "deleted": true })))
}
