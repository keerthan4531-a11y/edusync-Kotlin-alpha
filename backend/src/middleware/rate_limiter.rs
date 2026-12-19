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
    redis: Option<crate::config::redis::RedisClient>,
    auth_max_requests: usize,
    api_max_requests: usize,
    window: Duration,
}

impl RateLimiter {
    pub fn new(auth_max_requests: usize, api_max_requests: usize, window_secs: u64) -> Self {
        Self {
            buckets: Arc::new(Mutex::new(HashMap::new())),
            redis: None,
            auth_max_requests,
            api_max_requests,
            window: Duration::from_secs(window_secs),
        }
    }

    pub fn with_redis(mut self, redis: crate::config::redis::RedisClient) -> Self {
        if redis.is_enabled() {
            self.redis = Some(redis);
        }
        self
    }

    pub async fn check_with_limit(&self, key: &str, max_req: usize) -> bool {
        // Prefer distributed Upstash Redis counter when configured; fall back seamlessly
        if let Some(ref redis) = self.redis {
            if let Some(count) = redis
                .incr_window(&format!("rl:{key}"), self.window.as_secs())
                .await
            {
                return count <= (max_req as u64);
            }
        }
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
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .or_else(|| {
            req.extensions()
                .get::<ConnectInfo<SocketAddr>>()
                .map(|c| c.0.ip().to_string())
        })
        .unwrap_or_else(|| "unknown".to_string());

    let path = req.uri().path();
    let (bucket_key, limit_override) = if path.starts_with("/api/auth/") {
        (format!("auth:{client_ip}"), limiter.auth_max_requests)
    } else if path == "/api/health" || path == "/api/ping" {
        return next.run(req).await;
    } else {
        // High limit per IP so hundreds of students on the same College Wi-Fi NAT are never blocked
        (format!("api:{client_ip}"), limiter.api_max_requests)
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

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn enforces_per_bucket_request_limit() {
        let limiter = RateLimiter::new(2, 10, 60);
        assert!(limiter.check_with_limit("auth:1.2.3.4", 2).await);
        assert!(limiter.check_with_limit("auth:1.2.3.4", 2).await);
        assert!(!limiter.check_with_limit("auth:1.2.3.4", 2).await);
        assert!(limiter.check_with_limit("auth:5.6.7.8", 2).await);
    }
}
