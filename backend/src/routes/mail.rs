use axum::{
    extract::{Path, State},
    response::Response,
    routing::{delete, get, post},
    Json, Router,
};
use serde::{Deserialize, Serialize};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::mail_notif::{MailDoc, SendMailRequest};
use crate::services::mail_service::MailService;
use crate::state::AppState;

#[derive(Deserialize)]
struct ToggleFlagRequest {
    value: bool,
}

#[derive(Serialize)]
struct OkMessage {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/mail", get(list_mail))
        .route("/api/mail/send", post(send_mail))
        .route("/api/mail/:mail_id/read", post(mark_read))
        .route("/api/mail/:mail_id/star", post(toggle_star))
        .route("/api/mail/:mail_id/trash", post(toggle_trash))
        .route("/api/mail/:mail_id", delete(delete_mail))
}

async fn list_mail(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<MailDoc>>, AppError> {
    let list = MailService::list_for_user(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn send_mail(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<SendMailRequest>,
) -> Result<Response, AppError> {
    let mail = MailService::send_mail(&state.db, &state.ws_hub, &auth_user.user_id, req).await?;
    Ok(created(mail))
}

async fn mark_read(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(mail_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    MailService::mark_read(&state.db, &mail_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Marked as read",
    }))
}

async fn toggle_star(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(mail_id): Path<String>,
    Json(req): Json<ToggleFlagRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    MailService::set_star(&state.db, &mail_id, &auth_user.user_id, req.value).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Updated star",
    }))
}

async fn toggle_trash(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(mail_id): Path<String>,
    Json(req): Json<ToggleFlagRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    MailService::set_trash(&state.db, &mail_id, &auth_user.user_id, req.value).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Updated trash",
    }))
}

async fn delete_mail(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(mail_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    MailService::delete_permanently(&state.db, &mail_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Deleted permanently",
    }))
}
