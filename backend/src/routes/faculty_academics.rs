use axum::{
    extract::{Path, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};

use crate::core::{
    error::AppError,
    rbac::UserRole,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::FacultyOnly};
use crate::models::faculty::{
    AttendanceSessionDoc, CreateCommunityRequest, CreateLeaveRequest, CreateScheduleRequest,
    FacultyCommunityDoc, InternalMarkDoc, LeaveRequestDoc, MarkAttendanceRequest,
    RecordMarkRequest, ReviewLeaveRequest, ScheduleSlotDoc,
};
use crate::services::attendance_service::AttendanceService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/faculty/attendance", post(mark_attendance))
        .route(
            "/api/faculty/classrooms/:classroom_id/attendance",
            get(list_attendance),
        )
        .route(
            "/api/faculty/schedule",
            get(list_schedule).post(add_schedule),
        )
        .route("/api/faculty/marks", post(record_mark))
        .route(
            "/api/faculty/classrooms/:classroom_id/marks",
            get(list_marks),
        )
        .route("/api/leaves", get(my_leaves).post(submit_leave))
        .route("/api/faculty/leaves", get(all_leaves))
        .route("/api/faculty/leaves/:leave_id/review", post(review_leave))
        .route(
            "/api/faculty/communities",
            get(list_communities).post(create_community),
        )
}

async fn mark_attendance(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Json(req): Json<MarkAttendanceRequest>,
) -> Result<Response, AppError> {
    let session = AttendanceService::mark_attendance(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        req,
    )
    .await?;
    Ok(created(session))
}

async fn list_attendance(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<AttendanceSessionDoc>>, AppError> {
    let list =
        AttendanceService::list_attendance(&state.db, &faculty.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn list_schedule(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
) -> Result<ApiResponse<Vec<ScheduleSlotDoc>>, AppError> {
    let list = AttendanceService::list_schedule(&state.db, &faculty.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn add_schedule(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Json(req): Json<CreateScheduleRequest>,
) -> Result<Response, AppError> {
    let slot = AttendanceService::add_schedule_slot(&state.db, &faculty.user_id, req).await?;
    Ok(created(slot))
}

async fn record_mark(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Json(req): Json<RecordMarkRequest>,
) -> Result<ApiResponse<InternalMarkDoc>, AppError> {
    let mark = AttendanceService::record_mark(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(mark))
}

async fn list_marks(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<InternalMarkDoc>>, AppError> {
    let is_hod_or_admin = matches!(auth_user.role, UserRole::Hod | UserRole::AiAdmin);
    let list = AttendanceService::list_marks_for_viewer(
        &state.db,
        &auth_user.user_id,
        is_hod_or_admin,
        &classroom_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn my_leaves(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<LeaveRequestDoc>>, AppError> {
    let list = AttendanceService::list_leaves(&state.db, Some(&auth_user.user_id)).await?;
    Ok(ApiResponse::ok(list))
}

async fn submit_leave(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CreateLeaveRequest>,
) -> Result<Response, AppError> {
    let leave = AttendanceService::submit_leave(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(created(leave))
}

async fn all_leaves(
    State(state): State<AppState>,
    FacultyOnly(_faculty): FacultyOnly,
) -> Result<ApiResponse<Vec<LeaveRequestDoc>>, AppError> {
    let list = AttendanceService::list_leaves(&state.db, None).await?;
    Ok(ApiResponse::ok(list))
}

async fn review_leave(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(leave_id): Path<String>,
    Json(req): Json<ReviewLeaveRequest>,
) -> Result<ApiResponse<LeaveRequestDoc>, AppError> {
    let is_hod_or_admin = matches!(faculty.role, UserRole::Hod | UserRole::AiAdmin);
    let updated = AttendanceService::review_leave(
        &state.db,
        &state.ws_hub,
        is_hod_or_admin,
        &leave_id,
        req.approved,
        req.remarks.as_deref().unwrap_or(""),
    )
    .await?;
    Ok(ApiResponse::ok(updated))
}

async fn list_communities(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<FacultyCommunityDoc>>, AppError> {
    let list = AttendanceService::list_communities(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_community(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Json(req): Json<CreateCommunityRequest>,
) -> Result<Response, AppError> {
    let comm = AttendanceService::create_community(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        req,
    )
    .await?;
    Ok(created(comm))
}
