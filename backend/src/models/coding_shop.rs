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
