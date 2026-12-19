use axum::{
    body::Bytes,
    extract::State,
    response::Response,
    routing::{get, post},
    Json, Router,
};
use serde::Serialize;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::user::{
    AuthResponse, ChangePasswordRequest, ForgotPasswordRequest, LoginRequest, LogoutRequest,
    RefreshRequest, RegisterRequest, ResetPasswordWithTokenRequest, UserSessionDto,
};
use crate::services::auth_service::AuthService;
use crate::state::AppState;

#[derive(Serialize)]
struct OkMessage {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/auth/register", post(register))
        .route("/api/auth/login", post(login))
        .route("/api/auth/refresh", post(refresh))
        .route("/api/auth/logout", post(logout))
        .route("/api/auth/change-password", post(change_password))
        .route("/api/auth/forgot-password", post(forgot_password))
        .route("/api/auth/reset-password", post(reset_password))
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

async fn logout(
    State(state): State<AppState>,
    auth_user: AuthUser,
    body: Bytes,
) -> Result<ApiResponse<OkMessage>, AppError> {
    let req: LogoutRequest = if body.is_empty() {
        LogoutRequest {
            refresh_token: None,
        }
    } else {
        serde_json::from_slice(&body)
            .unwrap_or(LogoutRequest {
                refresh_token: None,
            })
    };
    AuthService::logout(
        &state.db,
        &state.config,
        &auth_user.user_id,
        auth_user.jti.as_deref(),
        auth_user.exp,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Logged out successfully",
    }))
}

async fn change_password(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<ChangePasswordRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    AuthService::change_password(
        &state.db,
        &auth_user.user_id,
        auth_user.jti.as_deref(),
        auth_user.exp,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Password changed successfully. Please sign in again.",
    }))
}

async fn forgot_password(
    State(state): State<AppState>,
    Json(req): Json<ForgotPasswordRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    AuthService::forgot_password(&state.db, &state.http_client, &state.config, req).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "If an active account matches that email, a password reset link has been issued.",
    }))
}

async fn reset_password(
    State(state): State<AppState>,
    Json(req): Json<ResetPasswordWithTokenRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    AuthService::reset_password_with_token(&state.db, req).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Password reset successfully. Please sign in with your new password.",
    }))
}

async fn me(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let profile = AuthService::me(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(profile))
}
