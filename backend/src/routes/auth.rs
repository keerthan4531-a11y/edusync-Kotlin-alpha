use axum::{
    body::Bytes,
    extract::State,
    http::{header, HeaderMap},
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use serde::Serialize;
use uuid::Uuid;

use crate::core::{
    cookie::{
        build_refresh_cookie, clear_refresh_cookie, device_label_from_headers,
        extract_refresh_cookie,
    },
    error::AppError,
    response::{created, ApiResponse},
    time::now_utc,
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::session::DeviceSessionDoc;
use crate::models::user::{
    ChangePasswordRequest, ForgotPasswordRequest, LoginRequest, LogoutRequest, RefreshRequest,
    RegisterRequest, ResetPasswordWithTokenRequest, UserSessionDto,
};
use crate::repositories::session_repo::SessionRepo;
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
    headers: HeaderMap,
    Json(req): Json<RegisterRequest>,
) -> Result<Response, AppError> {
    let auth = AuthService::register(&state.db, &state.config, req).await?;
    let (label, ua) = device_label_from_headers(&headers);
    let now = now_utc();
    let _ = SessionRepo::insert(
        &state.db,
        &DeviceSessionDoc {
            id: format!("sess-{}", Uuid::new_v4()),
            user_id: auth.user.id.clone(),
            refresh_jti: Uuid::new_v4().to_string(),
            device_label: label,
            user_agent: ua,
            created_at: now,
            last_seen_at: now,
            revoked: false,
        },
    )
    .await;
    let cookie = build_refresh_cookie(&auth.refresh_token, state.config.refresh_token_days * 86_400);
    let mut resp = created(auth);
    resp.headers_mut().insert(header::SET_COOKIE, cookie);
    Ok(resp)
}

async fn login(
    State(state): State<AppState>,
    headers: HeaderMap,
    Json(req): Json<LoginRequest>,
) -> Result<Response, AppError> {
    let auth = AuthService::login(&state.db, &state.config, req).await?;
    let (label, ua) = device_label_from_headers(&headers);
    let now = now_utc();
    let _ = SessionRepo::insert(
        &state.db,
        &DeviceSessionDoc {
            id: format!("sess-{}", Uuid::new_v4()),
            user_id: auth.user.id.clone(),
            refresh_jti: Uuid::new_v4().to_string(),
            device_label: label,
            user_agent: ua,
            created_at: now,
            last_seen_at: now,
            revoked: false,
        },
    )
    .await;
    let cookie = build_refresh_cookie(&auth.refresh_token, state.config.refresh_token_days * 86_400);
    let mut resp = ApiResponse::ok(auth).into_response();
    resp.headers_mut().insert(header::SET_COOKIE, cookie);
    Ok(resp)
}

async fn refresh(
    State(state): State<AppState>,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Response, AppError> {
    let body_token = if body.is_empty() {
        None
    } else {
        serde_json::from_slice::<RefreshRequest>(&body)
            .ok()
            .map(|r| r.refresh_token)
            .filter(|t| !t.trim().is_empty())
    };
    let refresh_token = body_token
        .or_else(|| extract_refresh_cookie(&headers))
        .ok_or_else(|| AppError::Unauthorized("Missing refresh token or session cookie".to_string()))?;

    let auth = AuthService::refresh(
        &state.db,
        &state.config,
        RefreshRequest { refresh_token },
    )
    .await?;
    let cookie = build_refresh_cookie(&auth.refresh_token, state.config.refresh_token_days * 86_400);
    let mut resp = ApiResponse::ok(auth).into_response();
    resp.headers_mut().insert(header::SET_COOKIE, cookie);
    Ok(resp)
}

async fn logout(
    State(state): State<AppState>,
    auth_user: AuthUser,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Response, AppError> {
    let mut req: LogoutRequest = if body.is_empty() {
        LogoutRequest {
            refresh_token: None,
        }
    } else {
        serde_json::from_slice(&body)
            .unwrap_or(LogoutRequest {
                refresh_token: None,
            })
    };
    if req.refresh_token.is_none() {
        req.refresh_token = extract_refresh_cookie(&headers);
    }
    AuthService::logout(
        &state.db,
        &state.config,
        &auth_user.user_id,
        auth_user.jti.as_deref(),
        auth_user.exp,
        req,
    )
    .await?;
    let mut resp = ApiResponse::ok(OkMessage {
        message: "Logged out successfully",
    })
    .into_response();
    resp.headers_mut()
        .insert(header::SET_COOKIE, clear_refresh_cookie());
    Ok(resp)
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
