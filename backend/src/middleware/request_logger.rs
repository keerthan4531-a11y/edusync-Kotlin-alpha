use std::time::Instant;

use axum::{
    extract::Request,
    http::{HeaderName, HeaderValue},
    middleware::Next,
    response::Response,
};
use uuid::Uuid;

static REQUEST_ID_HEADER: HeaderName = HeaderName::from_static("x-request-id");

/// Assigns a correlation `x-request-id` and emits structured latency/status logs.
pub async fn request_logger_middleware(req: Request, next: Next) -> Response {
    let request_id = req
        .headers()
        .get(&REQUEST_ID_HEADER)
        .and_then(|v| v.to_str().ok())
        .filter(|s| !s.is_empty() && s.len() <= 64)
        .map(str::to_string)
        .unwrap_or_else(|| Uuid::new_v4().to_string());

    let method = req.method().clone();
    let path = req.uri().path().to_string();
    let start = Instant::now();

    let mut res = next.run(req).await;
    let latency_ms = start.elapsed().as_millis() as u64;
    let status = res.status().as_u16();

    if let Ok(val) = HeaderValue::from_str(&request_id) {
        res.headers_mut().insert(REQUEST_ID_HEADER.clone(), val);
    }

    if status >= 500 {
        tracing::error!(%request_id, %method, %path, status, latency_ms, "HTTP request failed");
    } else if status >= 400 {
        tracing::warn!(%request_id, %method, %path, status, latency_ms, "HTTP client error");
    } else if path != "/api/health" && path != "/api/ping" {
        tracing::info!(%request_id, %method, %path, status, latency_ms, "HTTP request");
    }

    res
}
