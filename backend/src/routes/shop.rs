use axum::{
    extract::State,
    routing::{get, post},
    Json, Router,
};

use serde::Deserialize;
use uuid::Uuid;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::{auth_extractor::AuthUser, role_guard::AiAdminOnly};
use crate::models::coding_shop::{
    DailyChestClaimResponse, EquipShopItemRequest, PurchaseShopItemRequest,
    PurchaseShopItemResponse, ShopItemDoc, ShopStateResponse, UserInventoryDoc,
};
use crate::services::{audit_service::AuditService, shop_service::ShopService};
use crate::state::AppState;

#[derive(Deserialize)]
struct AdminUpsertShopItemRequest {
    id: Option<String>,
    name: String,
    description: String,
    category: String,
    price_coins: i64,
    icon_key: Option<String>,
    enabled: bool,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/shop/state", get(shop_state))
        .route("/api/shop/items", get(list_items))
        .route("/api/shop/inventory", get(my_inventory))
        .route("/api/shop/purchase", post(purchase_item))
        .route("/api/shop/equip", post(equip_item))
        .route("/api/shop/daily-chest/claim", post(claim_daily_chest))
        .route(
            "/api/admin/shop/items",
            get(admin_list_items).post(admin_upsert_item),
        )
}

async fn shop_state(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<ShopStateResponse>, AppError> {
    let res = ShopService::get_shop_state(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(res))
}

async fn equip_item(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<EquipShopItemRequest>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    ShopService::equip_item(&state.db, &auth.user_id, &req.item_id, req.equipped).await?;
    Ok(ApiResponse::ok(serde_json::json!({ "equipped": req.equipped })))
}

async fn claim_daily_chest(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<DailyChestClaimResponse>, AppError> {
    let res = ShopService::claim_daily_chest(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(res))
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
    let items = ShopService::list_inventory(&state.db, &auth.user_id).await?;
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

async fn admin_list_items(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<Vec<ShopItemDoc>>, AppError> {
    let items = ShopService::admin_list_all(&state.db).await?;
    Ok(ApiResponse::ok(items))
}

async fn admin_upsert_item(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Json(req): Json<AdminUpsertShopItemRequest>,
) -> Result<ApiResponse<ShopItemDoc>, AppError> {
    if req.name.trim().is_empty() || req.price_coins <= 0 {
        return Err(AppError::BadRequest(
            "Valid name and positive price_coins required".to_string(),
        ));
    }
    let item = ShopItemDoc {
        id: req
            .id
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| Uuid::new_v4().to_string()),
        name: req.name.trim().to_string(),
        description: req.description.trim().to_string(),
        category: req.category.trim().to_uppercase(),
        price_coins: req.price_coins,
        icon_key: req.icon_key.unwrap_or_else(|| "ic_bolt".to_string()),
        enabled: req.enabled,
    };
    ShopService::admin_upsert_item(&state.db, &item).await?;
    AuditService::record_action(
        &state.db,
        &admin.user_id,
        "AI_ADMIN",
        "UPSERT_SHOP_ITEM",
        Some(item.id.clone()),
        &format!("{} ({} coins)", item.name, item.price_coins),
    )
    .await;
    Ok(ApiResponse::ok(item))
}
