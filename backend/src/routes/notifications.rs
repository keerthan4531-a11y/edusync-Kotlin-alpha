use axum::{
    extract::{Path, Query, State},
    routing::{delete, get, patch},
    Router,
};
use serde::Serialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::mail_notif::{
    NotificationListQuery, NotificationsPageResponse, ReadAllQuery, UnreadCountResponse,
};
use crate::services::notif_service::NotifService;
use crate::state::AppState;

#[derive(Serialize)]
struct OkMessage {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/api/notifications",
            get(list_notifications).delete(clear_all),
        )
        .route("/api/notifications/unread-count", get(unread_count))
        .route(
            "/api/notifications/read-all",
            patch(read_all).post(read_all),
        )
        .route(
            "/api/notifications/:notif_id/read",
            patch(read_one).post(read_one),
        )
        .route("/api/notifications/:notif_id", delete(delete_one))
}

async fn list_notifications(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Query(query): Query<NotificationListQuery>,
) -> Result<ApiResponse<NotificationsPageResponse>, AppError> {
    let limit = query.limit.unwrap_or(20);
    let page = NotifService::list_page(
        &state.db,
        &auth_user.user_id,
        query.category.as_deref(),
        query.cursor.as_deref(),
        limit,
    )
    .await?;
    Ok(ApiResponse::ok(page))
}

async fn unread_count(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<UnreadCountResponse>, AppError> {
    let count = NotifService::unread_count(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(UnreadCountResponse {
        unread_count: count,
    }))
}

async fn read_one(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(notif_id): Path<String>,
) -> Result<ApiResponse<UnreadCountResponse>, AppError> {
    let count = NotifService::mark_read(&state.db, &notif_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(UnreadCountResponse {
        unread_count: count,
    }))
}

async fn read_all(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Query(query): Query<ReadAllQuery>,
) -> Result<ApiResponse<UnreadCountResponse>, AppError> {
    let count =
        NotifService::mark_all_read(&state.db, &auth_user.user_id, query.category.as_deref())
            .await?;
    Ok(ApiResponse::ok(UnreadCountResponse {
        unread_count: count,
    }))
}

async fn delete_one(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(notif_id): Path<String>,
) -> Result<ApiResponse<UnreadCountResponse>, AppError> {
    let count = NotifService::delete_one(&state.db, &notif_id, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(UnreadCountResponse {
        unread_count: count,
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
