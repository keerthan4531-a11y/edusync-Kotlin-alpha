use axum::{routing::get, Json, Router};
use serde::Serialize;

use crate::state::AppState;

#[derive(Serialize)]
struct HealthStatus {
    status: &'static str,
    service: &'static str,
    version: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/health", get(health))
        .route("/api/ping", get(ping))
}

/// Zero-DB-overhead health endpoint for UptimeRobot / Render keep-alive
async fn health() -> Json<HealthStatus> {
    Json(HealthStatus {
        status: "ok",
        service: "edusync-backend",
        version: env!("CARGO_PKG_VERSION"),
    })
}

async fn ping() -> &'static str {
    "pong"
}
