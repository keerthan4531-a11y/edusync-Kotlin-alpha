use axum::{
    extract::{Query, State},
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::student::{
    BadgeDto, CompleteDailyChallengeRequest, DailyChallengeStatusDto, LeaderboardEntryDto,
};
use crate::services::{
    gamification_service::GamificationService, leaderboard_service::LeaderboardService,
};
use crate::state::AppState;

#[derive(Deserialize)]
struct LeaderboardQuery {
    limit: Option<i64>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/daily-challenge/status", get(daily_status))
        .route("/api/daily-challenge/complete", post(complete_daily))
        .route("/api/badges", get(badges))
        .route("/api/leaderboard", get(leaderboard))
}

async fn daily_status(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<DailyChallengeStatusDto>, AppError> {
    let status = GamificationService::daily_status(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(status))
}

async fn complete_daily(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CompleteDailyChallengeRequest>,
) -> Result<ApiResponse<DailyChallengeStatusDto>, AppError> {
    let status =
        GamificationService::complete_daily_challenge(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(status))
}

async fn badges(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<BadgeDto>>, AppError> {
    let list = GamificationService::badges(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn leaderboard(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Query(query): Query<LeaderboardQuery>,
) -> Result<ApiResponse<Vec<LeaderboardEntryDto>>, AppError> {
    let limit = query.limit.unwrap_or(20).clamp(1, 100);
    let cache_key = format!("lb:{limit}");
    if let Some(cached) = state.leaderboard_cache.get(&cache_key).await {
        return Ok(ApiResponse::ok(cached));
    }
    let items = LeaderboardService::top_students(&state.db, limit).await?;
    state.leaderboard_cache.set(cache_key, items.clone()).await;
    Ok(ApiResponse::ok(items))
}
