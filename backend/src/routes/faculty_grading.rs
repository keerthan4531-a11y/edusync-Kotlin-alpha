use axum::{
    extract::{Path, State},
    routing::{get, post},
    Json, Router,
};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::role_guard::FacultyOnly;
use crate::models::classroom::SubmissionDoc;
use crate::services::grading_service::{
    AssignmentGradingStats, BulkGradeRequest, BulkGradeResult, GradingService, SimilarityPair,
};
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/faculty/grading/queue", get(ungraded_queue))
        .route("/api/faculty/grading/bulk", post(bulk_grade))
        .route(
            "/api/faculty/assignments/:assignment_id/stats",
            get(assignment_stats),
        )
        .route(
            "/api/faculty/assignments/:assignment_id/similarity",
            get(check_similarity),
        )
}

async fn ungraded_queue(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
) -> Result<ApiResponse<Vec<SubmissionDoc>>, AppError> {
    let items = GradingService::ungraded_queue(&state.db, &user.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn bulk_grade(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Json(req): Json<BulkGradeRequest>,
) -> Result<ApiResponse<BulkGradeResult>, AppError> {
    let result = GradingService::bulk_grade(&state.db, &user.user_id, req).await?;
    Ok(ApiResponse::ok(result))
}

async fn assignment_stats(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(assignment_id): Path<String>,
) -> Result<ApiResponse<AssignmentGradingStats>, AppError> {
    let stats = GradingService::assignment_stats(&state.db, &user.user_id, &assignment_id).await?;
    Ok(ApiResponse::ok(stats))
}

async fn check_similarity(
    State(state): State<AppState>,
    FacultyOnly(user): FacultyOnly,
    Path(assignment_id): Path<String>,
) -> Result<ApiResponse<Vec<SimilarityPair>>, AppError> {
    let pairs = GradingService::check_similarity(&state.db, &user.user_id, &assignment_id).await?;
    Ok(ApiResponse::ok(pairs))
}
