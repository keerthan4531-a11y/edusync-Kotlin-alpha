mod config;
mod core;
mod jobs;
mod middleware;
mod models;
mod repositories;
mod routes;
mod services;
mod state;
mod ws;

use std::net::SocketAddr;
use tokio::net::TcpListener;
use tower_http::{limit::RequestBodyLimitLayer, trace::TraceLayer};
use tracing_subscriber::{layer::SubscriberExt, util::SubscriberInitExt, EnvFilter};

use crate::config::{cors::build_cors_layer, env::AppConfig, mongo::connect_mongo};
use crate::jobs::seed_data::ensure_seed_users;
use crate::middleware::{
    audit_trail::audit_trail_middleware,
    maintenance_guard::maintenance_guard_middleware,
    rate_limiter::{rate_limit_middleware, security_headers_middleware, RateLimiter},
    request_logger::request_logger_middleware,
};
use crate::routes::build_router;
use crate::state::AppState;

#[tokio::main]
async fn main() {
    tracing_subscriber::registry()
        .with(EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")))
        .with(tracing_subscriber::fmt::layer())
        .init();

    let config = match AppConfig::from_env() {
        Ok(cfg) => cfg,
        Err(err) => {
            tracing::error!(error = %err, "Configuration error");
            std::process::exit(1);
        }
    };

    let db = match connect_mongo(&config.mongodb_uri, &config.mongodb_db).await {
        Ok(db) => {
            tracing::info!(db = %config.mongodb_db, "Connected to MongoDB");
            db
        }
        Err(err) => {
            tracing::error!(error = %err, "Failed to connect to MongoDB");
            std::process::exit(1);
        }
    };

    let redis_client = config::redis::RedisClient::from_env_values(
        config.redis_url.as_deref(),
        config.redis_token.as_deref(),
    );
    if redis_client.is_enabled() {
        tracing::info!("Upstash Redis REST client enabled for distributed rate limiting");
    } else {
        tracing::info!("Upstash Redis not fully configured; using in-memory TTL caches and rate limiter");
    }

    if config.enable_seed_data {
        tracing::info!("ENABLE_SEED_DATA=true — running idempotent test seed");
        ensure_seed_users(&db).await;
    } else {
        tracing::info!("ENABLE_SEED_DATA=false — skipping demo account seeding");
    }
    jobs::daily_reset::spawn_daily_reset_job(db.clone());
    jobs::cleanup::spawn_cleanup_job(db.clone());
    jobs::leaderboard_snapshot::spawn_leaderboard_snapshot_job(db.clone());

    let cors = build_cors_layer(&config.cors_origins);
    let addr = SocketAddr::from(([0, 0, 0, 0], config.port));
    let auth_limit = config.rate_limit_auth_per_min;
    let api_limit = config.rate_limit_api_per_min;
    let http_client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(15))
        .build()
        .unwrap_or_else(|_| reqwest::Client::new());

    services::email_provider::init_email_runtime(&config, http_client.clone());

    let state = AppState {
        config,
        db,
        ws_hub: ws::hub::WsHub::new(),
        http_client,
        app_config_cache: core::cache::TtlCache::new(15),
        leaderboard_cache: core::cache::TtlCache::new(20),
    };
    let mw_state = state.clone();
    let limiter = RateLimiter::new(auth_limit, api_limit, 60).with_redis(redis_client);

    let app = build_router()
        .merge(ws::notifications_ws::router())
        .merge(ws::project_chat::router())
        .merge(ws::challenges::router())
        .merge(ws::presence::router())
        .with_state(state)
        .layer(axum::middleware::from_fn_with_state(
            mw_state.clone(),
            audit_trail_middleware,
        ))
        .layer(axum::middleware::from_fn_with_state(
            mw_state,
            maintenance_guard_middleware,
        ))
        .layer(axum::middleware::from_fn_with_state(
            limiter,
            rate_limit_middleware,
        ))
        .layer(axum::middleware::from_fn(security_headers_middleware))
        .layer(RequestBodyLimitLayer::new(5 * 1024 * 1024))
        .layer(axum::middleware::from_fn(request_logger_middleware))
        .layer(TraceLayer::new_for_http())
        .layer(cors);

    tracing::info!(%addr, "EduSync Rust backend listening");
    let listener = match TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(err) => {
            tracing::error!(%addr, error = %err, "Failed to bind TCP listener");
            std::process::exit(1);
        }
    };

    if let Err(err) = axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(shutdown_signal())
    .await
    {
        tracing::error!(error = %err, "Server error");
        std::process::exit(1);
    }
}

async fn shutdown_signal() {
    let ctrl_c = async {
        let _ = tokio::signal::ctrl_c().await;
    };

    #[cfg(unix)]
    let terminate = async {
        if let Ok(mut sig) =
            tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate())
        {
            sig.recv().await;
        }
    };

    #[cfg(not(unix))]
    let terminate = std::future::pending::<()>();

    tokio::select! {
        _ = ctrl_c => {},
        _ = terminate => {},
    }
    tracing::info!("Shutdown signal received, draining connections");
}
