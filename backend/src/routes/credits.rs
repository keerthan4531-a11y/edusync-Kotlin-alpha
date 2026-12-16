use axum::{
    extract::{Query, State},
    routing::{get, post},
    Json, Router,
};

use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    response::ApiResponse,
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::AiAdminOnly};
use crate::models::credits::{
    AdminAdjustCreditsRequest, CreditsSummaryDto, TransferCoinsRequest, XpTransactionDoc,
};
use crate::models::user::UserSessionDto;
use crate::services::gamification_service::GamificationService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/credits/summary", get(summary))
        .route("/api/credits/transactions", get(transactions))
        .route("/api/credits/transfer", post(transfer))
        .route("/api/admin/credits/adjust", post(admin_adjust))
}

async fn summary(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<CreditsSummaryDto>, AppError> {
    let res = GamificationService::summary(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(res))
}

async fn transactions(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Query(page): Query<PageQuery>,
) -> Result<ApiResponse<Paginated<XpTransactionDoc>>, AppError> {
    let res = GamificationService::transactions(&state.db, &auth_user.user_id, page).await?;
    Ok(ApiResponse::ok(res))
}

async fn transfer(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<TransferCoinsRequest>,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let res = GamificationService::transfer_coins(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn admin_adjust(
    State(state): State<AppState>,
    AiAdminOnly(_admin): AiAdminOnly,
    Json(req): Json<AdminAdjustCreditsRequest>,
) -> Result<ApiResponse<UserSessionDto>, AppError> {
    let res = GamificationService::admin_adjust(&state.db, req).await?;
    Ok(ApiResponse::ok(res))
}
