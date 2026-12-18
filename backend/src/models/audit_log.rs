use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AuditLogDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub actor_id: String,
    pub actor_role: String,
    pub action: String,
    pub target_id: Option<String>,
    pub detail: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LoginHistoryDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub email: String,
    pub success: bool,
    pub client_hint: String,
    pub created_at: DateTime<Utc>,
}
