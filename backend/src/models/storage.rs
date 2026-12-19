use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UploadedFileDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub owner_id: String,
    pub original_name: String,
    pub safe_filename: String,
    pub object_key: String,
    pub content_type: String,
    pub size_bytes: u64,
    pub purpose: String,
    pub public_url: Option<String>,
    pub status: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct RequestUploadUrlRequest {
    pub filename: String,
    pub content_type: String,
    pub size_bytes: u64,
    pub purpose: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct SignedUploadUrlResponse {
    pub file: UploadedFileDoc,
    pub upload_url: String,
    pub method: &'static str,
    pub expires_in_secs: u64,
    pub signature: String,
    pub storage_configured: bool,
}
