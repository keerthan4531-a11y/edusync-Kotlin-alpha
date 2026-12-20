use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceSessionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub refresh_jti: String,
    pub device_label: String,
    pub user_agent: String,
    pub created_at: DateTime<Utc>,
    pub last_seen_at: DateTime<Utc>,
    pub revoked: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct DeviceSessionDto {
    pub id: String,
    pub device_label: String,
    pub user_agent: String,
    pub created_at: DateTime<Utc>,
    pub last_seen_at: DateTime<Utc>,
    pub revoked: bool,
}

impl From<DeviceSessionDoc> for DeviceSessionDto {
    fn from(s: DeviceSessionDoc) -> Self {
        Self {
            id: s.id,
            device_label: s.device_label,
            user_agent: s.user_agent,
            created_at: s.created_at,
            last_seen_at: s.last_seen_at,
            revoked: s.revoked,
        }
    }
}
