use axum::{
    extract::{ConnectInfo, Request, State},
    http::{header, HeaderValue, StatusCode},
    middleware::Next,
    response::{IntoResponse, Response},
    Json,
};
use serde::Serialize;
use std::{
    collections::HashMap,
    net::SocketAddr,
    sync::Arc,
    time::{Duration, Instant},
};
use tokio::sync::Mutex;

#[derive(Clone)]
pub struct RateLimiter {
    buckets: Arc<Mutex<HashMap<String, Vec<Instant>>>>,
    max_requests: usize,
    window: Duration,
}

impl RateLimiter {
    pub fn new(max_requests: usize, window_secs: u64) -> Self {
        Self {
            buckets: Arc::new(Mutex::new(HashMap::new())),
            max_requests,
            window: Duration::from_secs(window_secs),
        }
    }

    pub async fn check(&self, key: &str) -> bool {
        self.check_with_limit(key, self.max_requests).await
    }

    pub async fn check_with_limit(&self, key: &str, max_req: usize) -> bool {
        let now = Instant::now();
        let mut map = self.buckets.lock().await;
        // Opportunistic cleanup to keep RAM bounded on 512MB tier
        if map.len() > 5000 {
            map.retain(|_, times| times.last().is_some_and(|t| now.duration_since(*t) < self.window));
        }
        let entries = map.entry(key.to_string()).or_default();
        entries.retain(|t| now.duration_since(*t) < self.window);
        if entries.len() >= max_req {
            return false;
        }
        entries.push(now);
        true
    }
}

#[derive(Serialize)]
struct RateLimitBody {
    success: bool,
    data: Option<()>,
    error: RateLimitError,
}

#[derive(Serialize)]
struct RateLimitError {
    code: &'static str,
    message: &'static str,
}

pub async fn rate_limit_middleware(
    State(limiter): State<RateLimiter>,
    req: Request,
    next: Next,
) -> Response {
    let client_ip = req
        .headers()
        .get("x-forwarded-for")
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.split(',').next())
        .map(str::trim)
        .map(str::to_string)
        .or_else(|| {
            req.extensions()
                .get::<ConnectInfo<SocketAddr>>()
                .map(|c| c.0.ip().to_string())
        })
        .unwrap_or_else(|| "unknown".to_string());

    let path = req.uri().path();
    let (bucket_key, limit_override) = if path.starts_with("/api/auth/") {
        (format!("auth:{client_ip}"), 45_usize)
    } else if path == "/api/health" || path == "/api/ping" {
        return next.run(req).await;
    } else {
        // High limit per IP so hundreds of students on the same College Wi-Fi NAT are never blocked
        (format!("api:{client_ip}"), 2500_usize)
    };

    if !limiter.check_with_limit(&bucket_key, limit_override).await {
        return (
            StatusCode::TOO_MANY_REQUESTS,
            Json(RateLimitBody {
                success: false,
                data: None,
                error: RateLimitError {
                    code: "RATE_LIMITED",
                    message: "Too many requests. Please slow down.",
                },
            }),
        )
            .into_response();
    }

    next.run(req).await
}

pub async fn security_headers_middleware(req: Request, next: Next) -> Response {
    let mut res = next.run(req).await;
    let headers = res.headers_mut();
    headers.insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    headers.insert(header::X_FRAME_OPTIONS, HeaderValue::from_static("DENY"));
    headers.insert(
        header::REFERRER_POLICY,
        HeaderValue::from_static("no-referrer"),
    );
    res
}
