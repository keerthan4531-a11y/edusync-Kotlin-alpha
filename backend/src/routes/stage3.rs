use axum::{
    extract::{Path, State},
    response::Response,
    routing::{delete, get, patch, post},
    Json, Router,
};

use crate::core::{
    error::AppError,
    feature_flags::require_stage_enabled,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::stage3::{
    AddMemberRequest, CreateProjectRequest, DeleteFileResponse, DiscoverTeamDto, FileVersionDoc,
    ProblemStatementDoc, ProjectDoc, ProjectFileDoc, SendTeamMessageRequest, TeamMessageDoc,
    UpdateProjectRequest, UpsertFileRequest, VerifyProjectRequest,
};
use crate::services::stage3_service::Stage3Service;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/problem-statements", get(list_problems))
        .route("/api/projects", get(my_projects).post(create_project))
        .route("/api/projects/discover", get(discover_teams))
        .route("/api/projects/:project_id", patch(update_project))
        .route("/api/projects/:project_id/join", post(join_project))
        .route("/api/projects/:project_id/members", post(add_member))
        .route(
            "/api/projects/:project_id/members/:user_id",
            delete(remove_member),
        )
        .route(
            "/api/projects/:project_id/files",
            get(list_files).post(upsert_file),
        )
        .route(
            "/api/projects/:project_id/files/:file_id",
            delete(delete_file),
        )
        .route("/api/projects/:project_id/versions", get(list_versions))
        .route(
            "/api/projects/:project_id/messages",
            get(list_messages).post(send_message),
        )
        .route("/api/projects/:project_id/verify", post(verify_project))
}

async fn list_problems(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<ProblemStatementDoc>>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let list = Stage3Service::list_problems(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn my_projects(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<ProjectDoc>>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let list = Stage3Service::list_projects_for_user(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn discover_teams(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<DiscoverTeamDto>>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let list = Stage3Service::list_discover_teams(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_project(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CreateProjectRequest>,
) -> Result<Response, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let proj = Stage3Service::create_project(&state.db, &auth_user.user_id, req).await?;
    Ok(created(proj))
}

async fn update_project(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
    Json(req): Json<UpdateProjectRequest>,
) -> Result<ApiResponse<ProjectDoc>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let proj = Stage3Service::update_project(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(proj))
}

async fn join_project(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
) -> Result<ApiResponse<ProjectDoc>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let proj = Stage3Service::join_project(&state.db, &auth_user.user_id, &project_id).await?;
    Ok(ApiResponse::ok(proj))
}

async fn add_member(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
    Json(req): Json<AddMemberRequest>,
) -> Result<ApiResponse<ProjectDoc>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let proj = Stage3Service::add_member_by_request(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(proj))
}

async fn remove_member(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path((project_id, user_id)): Path<(String, String)>,
) -> Result<ApiResponse<ProjectDoc>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let proj = Stage3Service::remove_member(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
        &user_id,
    )
    .await?;
    Ok(ApiResponse::ok(proj))
}

async fn list_files(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
) -> Result<ApiResponse<Vec<ProjectFileDoc>>, AppError> {
    let list = Stage3Service::list_files(
        &state.db,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn upsert_file(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
    Json(req): Json<UpsertFileRequest>,
) -> Result<ApiResponse<ProjectFileDoc>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let file =
        Stage3Service::upsert_file(&state.db, &state.ws_hub, &auth_user.user_id, &project_id, req)
            .await?;
    Ok(ApiResponse::ok(file))
}

async fn delete_file(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path((project_id, file_id)): Path<(String, String)>,
) -> Result<ApiResponse<DeleteFileResponse>, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let res = Stage3Service::delete_file(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
        &file_id,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn list_versions(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
) -> Result<ApiResponse<Vec<FileVersionDoc>>, AppError> {
    let list = Stage3Service::list_versions(
        &state.db,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn list_messages(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
) -> Result<ApiResponse<Vec<TeamMessageDoc>>, AppError> {
    let list = Stage3Service::list_messages(
        &state.db,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn send_message(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
    Json(req): Json<SendTeamMessageRequest>,
) -> Result<Response, AppError> {
    require_stage_enabled(&state, 3, auth_user.role).await?;
    let msg =
        Stage3Service::send_message(&state.db, &state.ws_hub, &auth_user.user_id, &project_id, req)
            .await?;
    Ok(created(msg))
}

async fn verify_project(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(project_id): Path<String>,
    Json(req): Json<VerifyProjectRequest>,
) -> Result<ApiResponse<ProjectDoc>, AppError> {
    let proj = Stage3Service::verify_project(
        &state.db,
        &auth_user.user_id,
        auth_user.role.is_staff(),
        &project_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(proj))
}
