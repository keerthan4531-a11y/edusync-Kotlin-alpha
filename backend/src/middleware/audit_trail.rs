use axum::{
    extract::{Request, State},
    http::{header, Method},
    middleware::Next,
    response::Response,
};

use crate::core::jwt::decode_token;
use crate::services::audit_service::AuditService;
use crate::state::AppState;

/// Asynchronously records mutating HTTP actions performed by authenticated staff
/// (`FACULTY`, `HOD`, `AI_ADMIN`) into `audit_logs` without adding response latency.
pub async fn audit_trail_middleware(
    State(state): State<AppState>,
    req: Request,
    next: Next,
) -> Response {
    let method = req.method().clone();
    let is_mutation = matches!(
        method,
        Method::POST | Method::PUT | Method::PATCH | Method::DELETE
    );
    let path = req.uri().path().to_string();

    let actor = if is_mutation && !path.starts_with("/api/auth/") {
        req.headers()
            .get(header::AUTHORIZATION)
            .and_then(|v| v.to_str().ok())
            .and_then(|h| {
                h.strip_prefix("Bearer ")
                    .or_else(|| h.strip_prefix("bearer "))
            })
            .map(str::trim)
            .and_then(|tok| decode_token(tok, &state.config.jwt_secret).ok())
            .filter(|c| c.token_type == "access" && c.role.is_staff())
    } else {
        None
    };

    let res = next.run(req).await;

    if let Some(claims) = actor {
        let status = res.status().as_u16();
        if status < 400 {
            let db = state.db.clone();
            let action = format!("HTTP_{} {}", method.as_str(), path);
            let detail = format!("status={status}");
            let role = claims.role.as_str().to_string();
            let user_id = claims.sub;
            tokio::spawn(async move {
                AuditService::record_action(&db, &user_id, &role, &action, None, &detail).await;
            });
        }
    }

    res
}
