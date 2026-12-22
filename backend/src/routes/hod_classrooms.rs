use axum::{
    extract::{Path, State},
    routing::{get, patch},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::role_guard::HodOnly;
use crate::models::classroom::{ClassroomDto, HodClassroomDto, ReassignClassroomRequest};
use crate::services::classroom_mgmt_service::ClassroomMgmtService;
use crate::state::AppState;

#[derive(Deserialize)]
struct ArchiveRequest {
    archived: bool,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/hod/classrooms", get(list_classrooms))
        .route(
            "/api/hod/classrooms/:classroom_id/reassign",
            patch(reassign_faculty),
        )
        .route(
            "/api/hod/classrooms/:classroom_id/archive",
            patch(set_archived),
        )
}

async fn list_classrooms(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<ApiResponse<Vec<HodClassroomDto>>, AppError> {
    let list = ClassroomMgmtService::hod_list_classrooms(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn reassign_faculty(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<ReassignClassroomRequest>,
) -> Result<ApiResponse<ClassroomDto>, AppError> {
    let updated =
        ClassroomMgmtService::hod_reassign_faculty(&state.db, &classroom_id, req).await?;
    Ok(ApiResponse::ok(updated))
}

async fn set_archived(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<ArchiveRequest>,
) -> Result<ApiResponse<ClassroomDto>, AppError> {
    let updated =
        ClassroomMgmtService::hod_set_archived(&state.db, &classroom_id, req.archived).await?;
    Ok(ApiResponse::ok(updated))
}
