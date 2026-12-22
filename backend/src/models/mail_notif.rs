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
    pub user_id: String,
    pub title: String,
    pub message: String,
    pub kind: String,
    pub is_read: bool,
    pub created_at: DateTime<Utc>,
}
