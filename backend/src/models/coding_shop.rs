use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ShopItemDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub description: String,
    pub category: String,
    pub price_coins: i64,
    pub icon_key: String,
    pub enabled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserInventoryDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub item_id: String,
    pub item_name: String,
    pub category: String,
    pub quantity: i64,
    pub equipped: bool,
    pub purchased_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct PurchaseShopItemRequest {
    pub item_id: String,
}

#[derive(Debug, Serialize)]
pub struct PurchaseShopItemResponse {
    pub remaining_coins: i64,
    pub inventory_item: UserInventoryDoc,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DailyChestClaimDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub last_claimed_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyChestStatusDto {
    pub can_claim: bool,
    pub next_claim_at_ms: i64,
    pub cooldown_seconds: i64,
    pub reward_coins: i64,
    pub reward_xp: i64,
}

#[derive(Debug, Serialize)]
pub struct DailyChestClaimResponse {
    pub coins_awarded: i64,
    pub xp_awarded: i64,
    pub new_balance: i64,
    pub next_claim_at_ms: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct ShopItemStateDto {
    pub item_id: String,
    pub name: String,
    pub description: String,
    pub category: String,
    pub price: i64,
    pub icon_key: String,
    pub is_owned: bool,
    pub is_equipped: bool,
    pub owned_count: i64,
    pub is_stackable: bool,
}

#[derive(Debug, Serialize)]
pub struct ShopStateResponse {
    pub balance: i64,
    pub currency_label: String,
    pub daily_chest: DailyChestStatusDto,
    pub items: Vec<ShopItemStateDto>,
}

#[derive(Debug, Deserialize)]
pub struct EquipShopItemRequest {
    pub item_id: String,
    pub equipped: bool,
}
