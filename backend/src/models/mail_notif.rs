use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

/// Supports E2EE (`encrypted = true`, `ciphertext`, `iv`, `sender_pub_key`)
/// while remaining compatible with system-generated notifications.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MailDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub sender_id: String,
    pub sender_name: String,
    pub sender_email: String,
    pub recipient_id: String,
    pub recipient_name: String,
    pub recipient_email: String,
    pub subject: String,
    pub body: String,
    pub encrypted: bool,
    pub iv: Option<String>,
    pub sender_pub_key: Option<String>,
    pub read_by_recipient: bool,
    pub starred_by: Vec<String>,
    pub trashed_by: Vec<String>,
    #[serde(default)]
    pub deleted_by: Vec<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct SendMailRequest {
    pub recipient_email: String,
    pub subject: String,
    pub body: String,
    pub encrypted: Option<bool>,
    pub iv: Option<String>,
    pub sender_pub_key: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NotificationDoc {
    #[serde(rename = "_id")]
    pub id: String,
    /// Strictly one recipient per document (mirrors legacy `user_id` for backwards compatibility).
    #[serde(default)]
    pub recipient_id: String,
    #[serde(default)]
    pub user_id: String,
    #[serde(default)]
    pub actor_id: Option<String>,
    #[serde(default)]
    pub actor_name: Option<String>,
    #[serde(default)]
    pub actor_avatar_url: Option<String>,
    #[serde(rename = "type", default)]
    pub event_type: String,
    #[serde(default)]
    pub category: String,
    #[serde(default = "default_routine")]
    pub priority: String,
    pub title: String,
    #[serde(default)]
    pub body: String,
    /// Legacy alias mirrored with `body`.
    #[serde(default)]
    pub message: String,
    /// Legacy alias mirrored with `category` / `type`.
    #[serde(default)]
    pub kind: String,
    #[serde(default)]
    pub target_type: String,
    #[serde(default)]
    pub target_id: String,
    #[serde(default)]
    pub group_key: Option<String>,
    pub is_read: bool,
    #[serde(default)]
    pub read_at: Option<DateTime<Utc>>,
    #[serde(default)]
    pub email_required: bool,
    #[serde(default = "default_skipped")]
    pub email_status: String,
    #[serde(default)]
    pub email_sent_at: Option<DateTime<Utc>>,
    #[serde(default)]
    pub email_error: Option<String>,
    pub created_at: DateTime<Utc>,
}

fn default_routine() -> String {
    "ROUTINE".to_string()
}

fn default_skipped() -> String {
    "SKIPPED".to_string()
}

#[derive(Debug, Deserialize)]
pub struct NotificationListQuery {
    pub category: Option<String>,
    pub cursor: Option<String>,
    pub limit: Option<i64>,
}

#[derive(Debug, Deserialize)]
pub struct ReadAllQuery {
    pub category: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct NotificationsPageResponse {
    pub items: Vec<NotificationDoc>,
    pub unread_count: u64,
    pub next_cursor: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct UnreadCountResponse {
    pub unread_count: u64,
}
