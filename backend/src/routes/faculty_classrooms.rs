use axum::{
    extract::{Path, State},
    response::Response,
    routing::{delete, get, post},
    Json, Router,
};
use serde::Serialize;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::role_guard::FacultyOnly;
use crate::models::classroom::{
    ClassroomMaterialDoc, ClassroomStudentDto, CreateMaterialRequest, InviteStudentRequest,
};
use crate::services::classroom_service::ClassroomService;
use crate::state::AppState;

#[derive(Serialize)]
struct ActionMessage {
    message: String,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/api/faculty/classrooms/:classroom_id/students",
            get(list_students),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/invite",
            post(invite_student),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/students/:student_id",
            delete(remove_student),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/materials",
            get(list_materials).post(add_material),
        )
}

async fn list_students(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomStudentDto>>, AppError> {
    let students = ClassroomService::list_students(&state.db, &user.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(students))
}

async fn invite_student(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<InviteStudentRequest>,
) -> Result<Response, AppError> {
    let invite = ClassroomService::invite_student(
        &state.db,
        &state.ws_hub,
        &user.user_id,
        &classroom_id,
        req,
    )
    .await?;
    Ok(created(invite))
}

async fn remove_student(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path((classroom_id, student_id)): Path<(String, String)>,
) -> Result<ApiResponse<ActionMessage>, AppError> {
    ClassroomService::remove_student(
        &state.db,
        &state.ws_hub,
        &user.user_id,
        &classroom_id,
        &student_id,
    )
    .await?;
    Ok(ApiResponse::ok(ActionMessage {
        message: "Student removed from classroom".to_string(),
    }))
}

async fn list_materials(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomMaterialDoc>>, AppError> {
    let items = ClassroomService::list_materials(&state.db, &user.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn add_material(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<CreateMaterialRequest>,
) -> Result<Response, AppError> {
    let doc = ClassroomService::add_material(
        &state.db,
        &state.ws_hub,
        &user.user_id,
        &classroom_id,
        req,
    )
    .await?;
    Ok(created(doc))
}
