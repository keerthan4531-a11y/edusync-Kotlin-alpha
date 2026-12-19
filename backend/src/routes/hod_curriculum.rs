use axum::{
    extract::{Path, State},
    response::Response,
    routing::get,
    Json, Router,
};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::HodOnly};
use crate::models::hod::{
    AddSyllabusTopicRequest, CreateCourseRequest, HodCourseDoc, SyllabusTopicDoc,
};
use crate::services::hod_report_service::HodReportService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/hod/courses", get(list_courses).post(create_course))
        .route(
            "/api/hod/courses/:course_code/syllabus",
            get(list_syllabus).post(add_syllabus_topic),
        )
}

async fn list_courses(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<HodCourseDoc>>, AppError> {
    let list = HodReportService::list_courses(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_course(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateCourseRequest>,
) -> Result<Response, AppError> {
    let course = HodReportService::create_course(&state.db, req).await?;
    Ok(created(course))
}

async fn list_syllabus(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Path(course_code): Path<String>,
) -> Result<ApiResponse<Vec<SyllabusTopicDoc>>, AppError> {
    let list = HodReportService::list_syllabus(&state.db, &course_code).await?;
    Ok(ApiResponse::ok(list))
}

async fn add_syllabus_topic(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Path(course_code): Path<String>,
    Json(req): Json<AddSyllabusTopicRequest>,
) -> Result<Response, AppError> {
    let topic = HodReportService::add_syllabus_topic(&state.db, &course_code, req).await?;
    Ok(created(topic))
}
