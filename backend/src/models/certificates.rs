use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StageCertificateDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub user_name: String,
    pub department: String,
    pub stage: i32,
    pub title: String,
    pub verification_token: String,
    pub hmac_signature: String,
    pub issued_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct IssueCertificateRequest {
    pub stage: i32,
}

#[derive(Debug, Serialize)]
pub struct CertificateVerifyResponse {
    pub valid: bool,
    pub certificate: Option<StageCertificateDoc>,
}
