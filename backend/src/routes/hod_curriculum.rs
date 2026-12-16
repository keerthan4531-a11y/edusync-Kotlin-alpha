use axum::{
    extract::{Path, State},
    response::Response,
    routing::get,
    Json, Router,
};
use uuid::Uuid;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::HodOnly};
use crate::models::hod::{
    AddSyllabusTopicRequest, CreateCourseRequest, HodCourseDoc, SyllabusTopicDoc,
};
use crate::repositories::hod_curriculum_repo::HodCurriculumRepo;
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
    let list = HodCurriculumRepo::list_courses(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_course(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateCourseRequest>,
) -> Result<Response, AppError> {
    let course = HodCourseDoc {
        id: format!("crs-{}", Uuid::new_v4()),
        code: req.code.trim().to_uppercase(),
        title: req.title.trim().to_string(),
        credits: req.credits.clamp(1, 10),
        semester: req.semester.clamp(1, 8),
        course_type: req.course_type.trim().to_string(),
        faculty_name: req
            .faculty_name
            .unwrap_or_else(|| "Unassigned".to_string())
            .trim()
            .to_string(),
        status: "Active".to_string(),
    };
    HodCurriculumRepo::insert_course(&state.db, &course).await?;
    Ok(created(course))
}

async fn list_syllabus(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Path(course_code): Path<String>,
) -> Result<ApiResponse<Vec<SyllabusTopicDoc>>, AppError> {
    let list = HodCurriculumRepo::list_syllabus(&state.db, &course_code.to_uppercase()).await?;
    Ok(ApiResponse::ok(list))
}

async fn add_syllabus_topic(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Path(course_code): Path<String>,
    Json(req): Json<AddSyllabusTopicRequest>,
) -> Result<Response, AppError> {
    let topic = SyllabusTopicDoc {
        id: format!("syl-{}", Uuid::new_v4()),
        course_code: course_code.trim().to_uppercase(),
        unit_number: req.unit_number.max(1),
        topic: req.topic.trim().to_string(),
        status: req.status.unwrap_or_else(|| "Upcoming".to_string()),
    };
    HodCurriculumRepo::insert_syllabus_topic(&state.db, &topic).await?;
    Ok(created(topic))
}
