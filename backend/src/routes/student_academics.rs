use axum::{extract::State, routing::get, Router};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::faculty::InternalMarkDoc;
use crate::models::student_academics::StudentAttendanceSummaryDto;
use crate::services::student_academics_service::StudentAcademicsService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/student/attendance", get(my_attendance))
        .route("/api/student/marks", get(my_marks))
}

async fn my_attendance(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<StudentAttendanceSummaryDto>, AppError> {
    let summary = StudentAcademicsService::attendance_summary(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(summary))
}

async fn my_marks(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<InternalMarkDoc>>, AppError> {
    let list = StudentAcademicsService::marks_for_student(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(list))
}
