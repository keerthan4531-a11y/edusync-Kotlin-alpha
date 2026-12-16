use axum::{
    extract::State,
    response::Response,
    routing::{get, post},
    Json, Router,
};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::user::{
    AuthResponse, LoginRequest, RefreshRequest, RegisterRequest, UserSessionDto,
};
use crate::services::auth_service::AuthService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/auth/register", post(register))
        .route("/api/auth/login", post(login))
        .route("/api/auth/refresh", post(refresh))
        .route("/api/auth/me", get(me))
}

async fn register(
    State(state): State<AppState>,
    Json(req): Json<RegisterRequest>,
) -> Result<Response, AppError> {
    let auth = AuthService::register(&state.db, &state.config, req).await?;
    Ok(created(auth))
}

async fn login(
    State(state): State<AppState>,
    Json(req): Json<LoginRequest>,
) -> Result<ApiResponse<AuthResponse>, AppError> {
    let auth = AuthService::login(&state.db, &state.config, req).await?;
    Ok(ApiResponse::ok(auth))
}

async fn refresh(
    State(state): State<AppState>,
    Json(req): Json<RefreshRequest>,
) -> Result<ApiResponse<AuthResponse>, AppError> {
    let auth = AuthService::refresh(&state.db, &state.config, req).await?;
    Ok(ApiResponse::ok(auth))
}

async fn me(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let profile = AuthService::me(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(profile))
}
