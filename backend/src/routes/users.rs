use axum::{
    extract::{Query, State},
    routing::{get, post},
    Json, Router,
};
use serde::{Deserialize, Serialize};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::student::{UpdateProfileRequest, UserDirectoryDto};
use crate::models::user::UserSessionDto;
use crate::repositories::user_repo::UserRepo;
use crate::services::{auth_service::AuthService, user_service::UserService};
use crate::state::AppState;

#[derive(Deserialize)]
struct SearchQuery {
    q: Option<String>,
    limit: Option<i64>,
}

#[derive(Deserialize)]
struct PublicKeyRequest {
    public_key: String,
}

#[derive(Deserialize)]
struct PublicKeyLookupQuery {
    email: String,
}

#[derive(Serialize)]
struct PublicKeyDto {
    email: String,
    public_key: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/users/profile", get(get_profile).put(update_profile))
        .route("/api/users/search", get(search_users))
        .route(
            "/api/users/public-key",
            get(get_public_key).post(set_public_key),
        )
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

async fn set_public_key(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PublicKeyRequest>,
) -> Result<ApiResponse<PublicKeyDto>, AppError> {
    let clean = req.public_key.trim();
    if clean.len() < 32 {
        return Err(AppError::BadRequest("Invalid E2EE public key".to_string()));
    }
    UserRepo::set_e2ee_public_key(&state.db, &auth_user.user_id, clean).await?;
    Ok(ApiResponse::ok(PublicKeyDto {
        email: auth_user.email,
        public_key: Some(clean.to_string()),
    }))
}

async fn get_public_key(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Query(query): Query<PublicKeyLookupQuery>,
) -> Result<ApiResponse<PublicKeyDto>, AppError> {
    let user = UserRepo::find_by_email(&state.db, &query.email)
        .await?
        .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
    Ok(ApiResponse::ok(PublicKeyDto {
        email: user.email,
        public_key: user.e2ee_public_key,
    }))
}
