use axum::{
    extract::State,
    routing::{get, post},
    Json, Router,
};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::coding_shop::{
    PurchaseShopItemRequest, PurchaseShopItemResponse, ShopItemDoc, UserInventoryDoc,
};
use crate::repositories::shop_repo::ShopRepo;
use crate::services::shop_service::ShopService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/shop/items", get(list_items))
        .route("/api/shop/inventory", get(my_inventory))
        .route("/api/shop/purchase", post(purchase_item))
}

async fn list_items(
    State(state): State<AppState>,
    _auth: AuthUser,
) -> Result<ApiResponse<Vec<ShopItemDoc>>, AppError> {
    let items = ShopService::catalog(&state.db).await?;
    Ok(ApiResponse::ok(items))
}

async fn my_inventory(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<UserInventoryDoc>>, AppError> {
    let items = ShopRepo::list_inventory(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn purchase_item(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<PurchaseShopItemRequest>,
) -> Result<ApiResponse<PurchaseShopItemResponse>, AppError> {
    let res = ShopService::purchase(&state.db, &auth.user_id, &req.item_id).await?;
    Ok(ApiResponse::ok(res))
}
