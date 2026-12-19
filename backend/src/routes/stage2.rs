use axum::{
    extract::State,
    routing::{get, post},
    Json, Router,
};

use crate::core::{error::AppError, feature_flags::require_stage_enabled, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::stage2::{
    CodeRunHistoryDoc, CodeRunRequest, CodeRunResponse, CodingChallengeDoc,
};
use crate::services::stage2_service::Stage2Service;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/stage2/challenges", get(list_challenges))
        .route("/api/compiler/execute", post(execute_code))
        .route("/api/compiler/history", get(run_history))
}

async fn list_challenges(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<CodingChallengeDoc>>, AppError> {
    let list = Stage2Service::list_challenges(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn execute_code(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeRunRequest>,
) -> Result<ApiResponse<CodeRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::execute_code(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn run_history(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<CodeRunHistoryDoc>>, AppError> {
    let list = Stage2Service::list_history(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}
