use axum::{
    extract::{Path, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};

use crate::core::{
    error::AppError,
    feature_flags::require_stage_enabled,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::stage4::{
    AlumniDoc, InterviewSessionDoc, JobApplicationDoc, JobOpeningDoc, ResumeDraftDoc,
    SaveResumeRequest, SubmitInterviewRequest,
};
use crate::services::stage4_service::Stage4Service;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/jobs", get(list_jobs))
        .route("/api/jobs/:job_id/apply", post(apply_job))
        .route("/api/jobs/applications", get(my_applications))
        .route("/api/resume", get(get_resume).put(save_resume))
        .route(
            "/api/interviews",
            get(list_interviews).post(submit_interview),
        )
        .route("/api/alumni", get(list_alumni))
}

async fn list_jobs(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<JobOpeningDoc>>, AppError> {
    let list = Stage4Service::list_jobs(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn apply_job(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(job_id): Path<String>,
) -> Result<Response, AppError> {
    require_stage_enabled(&state, 4, auth_user.role).await?;
    let app_doc = Stage4Service::apply_job(&state.db, &auth_user.user_id, &job_id).await?;
    Ok(created(app_doc))
}

async fn my_applications(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<JobApplicationDoc>>, AppError> {
    let list = Stage4Service::list_applications(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn get_resume(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Option<ResumeDraftDoc>>, AppError> {
    let draft = Stage4Service::get_resume(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(draft))
}

async fn save_resume(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<SaveResumeRequest>,
) -> Result<ApiResponse<ResumeDraftDoc>, AppError> {
    let draft = Stage4Service::save_resume(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(draft))
}

async fn list_interviews(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<InterviewSessionDoc>>, AppError> {
    let list = Stage4Service::list_interviews(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn submit_interview(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<SubmitInterviewRequest>,
) -> Result<Response, AppError> {
    let session = Stage4Service::submit_interview(&state.db, &auth_user.user_id, req).await?;
    Ok(created(session))
}

async fn list_alumni(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<AlumniDoc>>, AppError> {
    let list = Stage4Service::list_alumni(&state.db).await?;
    Ok(ApiResponse::ok(list))
}
