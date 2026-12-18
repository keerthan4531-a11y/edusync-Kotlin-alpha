use axum::{
    extract::{Query, State},
    routing::get,
    Router,
};
use serde::Deserialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::{auth_extractor::AuthUser, role_guard::AiAdminOnly};
use crate::models::audit_log::{AuditLogDoc, LoginHistoryDoc};
use crate::services::audit_service::AuditService;
use crate::state::AppState;

#[derive(Deserialize)]
struct AuditQuery {
    limit: Option<i64>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/admin/audit-logs", get(list_audit_logs))
        .route("/api/users/login-history", get(login_history))
}

async fn list_audit_logs(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
    Query(q): Query<AuditQuery>,
) -> Result<ApiResponse<Vec<AuditLogDoc>>, AppError> {
    let items = AuditService::list_audits(&state.db, q.limit.unwrap_or(50)).await?;
    Ok(ApiResponse::ok(items))
}

async fn login_history(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<LoginHistoryDoc>>, AppError> {
    let items = AuditService::user_login_history(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}
