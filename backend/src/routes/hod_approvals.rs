use axum::{
    extract::{Path, Query, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::HodOnly};
use crate::models::hod::{ApprovalActionRequest, CreateApprovalRequest, HodApprovalDoc};
use crate::services::hod_approval_service::HodApprovalService;
use crate::state::AppState;

#[derive(Deserialize)]
struct ApprovalQuery {
    status: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/approvals/request", post(create_request))
        .route("/api/hod/approvals", get(list_approvals))
        .route("/api/hod/approvals/:approval_id/action", post(act_approval))
}

async fn create_request(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CreateApprovalRequest>,
) -> Result<Response, AppError> {
    let item = HodApprovalService::create_request(&state.db, &auth_user.user_id, req).await?;
    Ok(created(item))
}

async fn list_approvals(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Query(q): Query<ApprovalQuery>,
) -> Result<ApiResponse<Vec<HodApprovalDoc>>, AppError> {
    let list = HodApprovalService::list(&state.db, q.status.as_deref()).await?;
    Ok(ApiResponse::ok(list))
}

async fn act_approval(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Path(approval_id): Path<String>,
    Json(req): Json<ApprovalActionRequest>,
) -> Result<ApiResponse<HodApprovalDoc>, AppError> {
    let updated =
        HodApprovalService::act(&state.db, &state.ws_hub, &approval_id, req).await?;
    Ok(ApiResponse::ok(updated))
}
