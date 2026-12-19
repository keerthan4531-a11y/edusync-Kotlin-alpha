use axum::{
    extract::{Request, State},
    http::{header, Method, StatusCode},
    middleware::Next,
    response::{IntoResponse, Response},
    Json,
};
use serde::Serialize;

use crate::core::{
    feature_flags::{get_cached_app_config, is_blocked_by_maintenance},
    jwt::decode_token,
};
use crate::state::AppState;

#[derive(Serialize)]
struct MaintenanceBody {
    success: bool,
    data: Option<()>,
    error: MaintenanceError,
}

#[derive(Serialize)]
struct MaintenanceError {
    code: &'static str,
    message: String,
}

/// Blocks non-Admin mutating requests when `app_config.maintenance_mode` is enabled.
/// Always allows health checks, auth, admin endpoints, and read-only GETs.
pub async fn maintenance_guard_middleware(
    State(state): State<AppState>,
    req: Request,
    next: Next,
) -> Response {
    let method = req.method().clone();
    let is_write = matches!(
        method,
        Method::POST | Method::PUT | Method::PATCH | Method::DELETE
    );
    if !is_write {
        return next.run(req).await;
    }

    let path = req.uri().path();
    if path == "/api/health"
        || path == "/api/ping"
        || path.starts_with("/api/auth/")
        || path.starts_with("/api/admin/")
        || path == "/api/app-config"
    {
        return next.run(req).await;
    }

    let cfg = match get_cached_app_config(&state).await {
        Ok(c) => c,
        Err(_) => return next.run(req).await,
    };
    if !cfg.maintenance_mode {
        return next.run(req).await;
    }

    let caller_role = req
        .headers()
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|h| {
            h.strip_prefix("Bearer ")
                .or_else(|| h.strip_prefix("bearer "))
        })
        .map(str::trim)
        .and_then(|tok| decode_token(tok, &state.config.jwt_secret).ok())
        .filter(|c| c.token_type == "access")
        .map(|c| c.role);

    if is_blocked_by_maintenance(&cfg, caller_role) {
        let message = if cfg.maintenance_message.trim().is_empty() {
            "EduSync is temporarily in maintenance mode. Please try again shortly.".to_string()
        } else {
            cfg.maintenance_message
        };
        return (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(MaintenanceBody {
                success: false,
                data: None,
                error: MaintenanceError {
                    code: "MAINTENANCE_MODE",
                    message,
                },
            }),
        )
            .into_response();
    }

    next.run(req).await
}
