use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum TxKind {
    Reward,
    Spend,
    TransferIn,
    TransferOut,
    AdminAdjust,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct XpTransactionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub kind: TxKind,
    pub xp_delta: i64,
    pub coins_delta: i64,
    pub reason: String,
    pub reference_id: Option<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Serialize)]
pub struct CreditsSummaryDto {
    pub user_id: String,
    pub xp: i64,
    pub coins: i64,
    pub level: i64,
    pub next_level_xp: i64,
    pub current_streak: i64,
    pub longest_streak: i64,
    pub unlocked_stages: Vec<i32>,
}

#[derive(Debug, Deserialize)]
pub struct TransferCoinsRequest {
    pub to_email: String,
    pub amount: i64,
    pub note: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct AdminAdjustCreditsRequest {
    pub user_id: String,
    pub xp_delta: i64,
    pub coins_delta: i64,
    pub reason: String,
}
