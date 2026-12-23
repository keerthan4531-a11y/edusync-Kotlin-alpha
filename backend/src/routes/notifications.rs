use axum::{
    extract::{Path, State},
    routing::{delete, get, post},
    Router,
};
use serde::Serialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::mail_notif::NotificationDoc;
use crate::services::notif_service::NotifService;
use crate::state::AppState;

#[derive(Serialize)]
struct OkMessage {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/notifications", get(list_notifications).delete(clear_all))
        .route("/api/notifications/read-all", post(read_all))
        .route("/api/notifications/:notif_id/read", post(read_one))
        .route("/api/notifications/:notif_id", delete(delete_one))
}

async fn list_notifications(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<NotificationDoc>>, AppError> {
    let list = NotifService::list_for_user(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn read_one(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(notif_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    NotifService::mark_read(&state.db, &notif_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Notification read",
    }))
}

async fn read_all(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<OkMessage>, AppError> {
    NotifService::mark_all_read(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "All notifications read",
    }))
}

async fn delete_one(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(notif_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    NotifService::delete_one(&state.db, &notif_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Notification deleted",
    }))
}

async fn clear_all(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<OkMessage>, AppError> {
    NotifService::clear_all(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Notifications cleared",
    }))
}
