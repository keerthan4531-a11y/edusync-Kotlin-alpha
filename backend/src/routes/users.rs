use axum::{
    extract::{Query, State},
    routing::{get, put},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::student::{UpdateProfileRequest, UserDirectoryDto};
use crate::models::user::UserSessionDto;
use crate::services::{auth_service::AuthService, user_service::UserService};
use crate::state::AppState;

#[derive(Deserialize)]
struct SearchQuery {
    q: Option<String>,
    limit: Option<i64>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/users/profile", get(get_profile).put(update_profile))
        .route("/api/users/search", get(search_users))
}

async fn get_profile(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let profile = AuthService::me(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(profile))
}

async fn update_profile(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<UpdateProfileRequest>,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let updated = UserService::update_profile(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(updated))
}

async fn search_users(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Query(query): Query<SearchQuery>,
) -> Result<ApiResponse<Vec<UserDirectoryDto>>, AppError> {
    let items = UserService::search_directory(
        &state.db,
        query.q.as_deref().unwrap_or(""),
        query.limit.unwrap_or(20),
    )
    .await?;
    Ok(ApiResponse::ok(items))
}
