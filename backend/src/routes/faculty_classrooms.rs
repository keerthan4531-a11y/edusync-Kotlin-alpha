use axum::{
    extract::{Path, State},
    response::Response,
    routing::{delete, get, post},
    Json, Router,
};
use serde::Serialize;
use uuid::Uuid;

use crate::config::constants::level_for_xp;
use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
    time::now_utc,
};
use crate::middleware::role_guard::FacultyOnly;
use crate::models::classroom::{
    ClassroomInviteDoc, ClassroomMaterialDoc, ClassroomStudentDto, CreateMaterialRequest,
    InviteStudentRequest,
};
use crate::repositories::{classroom_repo::ClassroomRepo, user_repo::UserRepo};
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
    let cls = ClassroomRepo::find_by_id(&state.db, &classroom_id)
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
    if cls.faculty_id != user.user_id {
        return Err(AppError::Forbidden("Not your classroom".to_string()));
    }

    let mut students = Vec::new();
    for sid in &cls.student_ids {
        if let Some(u) = UserRepo::find_by_id(&state.db, sid).await? {
            students.push(ClassroomStudentDto {
                id: u.id,
                name: u.name,
                email: u.email,
                department: u.department_name,
                xp: u.xp,
                level: level_for_xp(u.xp),
            });
        }
    }
    Ok(ApiResponse::ok(students))
}

async fn invite_student(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<InviteStudentRequest>,
) -> Result<Response, AppError> {
    let cls = ClassroomRepo::find_by_id(&state.db, &classroom_id)
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
    if cls.faculty_id != user.user_id {
        return Err(AppError::Forbidden("Not your classroom".to_string()));
    }
    let student = UserRepo::find_by_email(&state.db, &req.student_email)
        .await?
        .ok_or_else(|| AppError::NotFound("Student email not found".to_string()))?;
    if cls.student_ids.contains(&student.id) {
        return Err(AppError::Conflict("Student is already enrolled".to_string()));
    }

    let invite = ClassroomInviteDoc {
        id: Uuid::new_v4().to_string(),
        classroom_id: cls.id,
        classroom_name: cls.name,
        classroom_code: cls.code,
        faculty_name: cls.faculty_name,
        faculty_email: cls.faculty_email,
        student_id: student.id,
        created_at: now_utc(),
    };
    ClassroomRepo::insert_invite(&state.db, &invite).await?;
    Ok(created(invite))
}

async fn remove_student(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path((classroom_id, student_id)): Path<(String, String)>,
) -> Result<ApiResponse<ActionMessage>, AppError> {
    let cls = ClassroomRepo::find_by_id(&state.db, &classroom_id)
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
    if cls.faculty_id != user.user_id {
        return Err(AppError::Forbidden("Not your classroom".to_string()));
    }
    ClassroomRepo::remove_student(&state.db, &classroom_id, &student_id).await?;
    Ok(ApiResponse::ok(ActionMessage {
        message: "Student removed from classroom".to_string(),
    }))
}

async fn list_materials(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomMaterialDoc>>, AppError> {
    let cls = ClassroomRepo::find_by_id(&state.db, &classroom_id)
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
    if cls.faculty_id != user.user_id {
        return Err(AppError::Forbidden("Not your classroom".to_string()));
    }
    let items = ClassroomRepo::list_materials(&state.db, &classroom_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn add_material(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<CreateMaterialRequest>,
) -> Result<Response, AppError> {
    let cls = ClassroomRepo::find_by_id(&state.db, &classroom_id)
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
    if cls.faculty_id != user.user_id {
        return Err(AppError::Forbidden("Not your classroom".to_string()));
    }
    if req.title.trim().is_empty() || req.url_or_content.trim().is_empty() {
        return Err(AppError::BadRequest(
            "Title and URL/content are required".to_string(),
        ));
    }

    let doc = ClassroomMaterialDoc {
        id: Uuid::new_v4().to_string(),
        classroom_id,
        title: req.title.trim().to_string(),
        kind: req.kind.trim().to_string(),
        url_or_content: req.url_or_content.trim().to_string(),
        uploaded_by: user.user_id,
        created_at: now_utc(),
    };
    ClassroomRepo::insert_material(&state.db, &doc).await?;
    Ok(created(doc))
}
