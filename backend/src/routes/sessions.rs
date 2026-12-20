use axum::{
    extract::{Path, State},
    http::{header, HeaderMap},
    response::{IntoResponse, Response},
    routing::{delete, get, post},
    Router,
};
use serde::Serialize;

use crate::core::{cookie::clear_refresh_cookie, error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::session::DeviceSessionDto;
use crate::repositories::session_repo::SessionRepo;
use crate::state::AppState;

#[derive(Serialize)]
struct RevokeResult {
    revoked: bool,
}

#[derive(Serialize)]
struct RevokeAllResult {
    revoked_count: u64,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/auth/sessions", get(list_sessions))
        .route("/api/auth/sessions/:session_id", delete(revoke_session))
        .route("/api/auth/sessions/revoke-all", post(revoke_all_sessions))
}

async fn list_sessions(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<DeviceSessionDto>>, AppError> {
    let items = SessionRepo::list_active_for_user(&state.db, &auth.user_id)
        .await?
        .into_iter()
        .map(DeviceSessionDto::from)
        .collect();
    Ok(ApiResponse::ok(items))
}

async fn revoke_session(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(session_id): Path<String>,
) -> Result<ApiResponse<RevokeResult>, AppError> {
    let revoked = SessionRepo::revoke_one(&state.db, &session_id, &auth.user_id).await?;
    Ok(ApiResponse::ok(RevokeResult { revoked }))
}

async fn revoke_all_sessions(
    State(state): State<AppState>,
    auth: AuthUser,
    _headers: HeaderMap,
) -> Result<Response, AppError> {
    let revoked_count = SessionRepo::revoke_all_for_user(&state.db, &auth.user_id).await?;
    let mut resp = ApiResponse::ok(RevokeAllResult { revoked_count }).into_response();
    resp.headers_mut()
        .insert(header::SET_COOKIE, clear_refresh_cookie());
    Ok(resp)
}
