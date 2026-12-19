use chrono::{DateTime, Utc};

use crate::config::env::AppConfig;
use crate::core::crypto::{hmac_sha256_bytes, sha256_hex};

pub const MAX_UPLOAD_BYTES: u64 = 25 * 1024 * 1024; // 25 MB cap

pub const ALLOWED_CONTENT_TYPES: &[&str] = &[
    "application/pdf",
    "image/png",
    "image/jpeg",
    "image/webp",
    "text/plain",
    "text/csv",
    "application/zip",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
];

#[derive(Clone, Debug)]
pub struct StorageConfig {
    pub bucket: Option<String>,
    pub endpoint: Option<String>,
    pub region: String,
    pub access_key: Option<String>,
    pub secret_key: Option<String>,
    pub public_base_url: Option<String>,
    pub max_upload_bytes: u64,
}

impl StorageConfig {
    pub fn from_app_config(cfg: &AppConfig) -> Self {
        Self {
            bucket: cfg.storage_bucket.clone(),
            endpoint: cfg.storage_endpoint.clone(),
            region: cfg.storage_region.clone(),
            access_key: cfg.storage_access_key.clone(),
            secret_key: cfg.storage_secret_key.clone(),
            public_base_url: cfg.storage_public_base_url.clone(),
            max_upload_bytes: MAX_UPLOAD_BYTES,
        }
    }

    pub fn is_configured(&self) -> bool {
        self.bucket.is_some()
            && self.endpoint.is_some()
            && self.access_key.is_some()
            && self.secret_key.is_some()
    }

    pub fn is_allowed_mime(content_type: &str) -> bool {
        let normalized = content_type.trim().to_lowercase();
        ALLOWED_CONTENT_TYPES.iter().any(|allowed| *allowed == normalized)
    }

    /// Generates an AWS SigV4 presigned URL compatible with Cloudflare R2, S3, and MinIO.
    pub fn presign_s3_v4(
        &self,
        method: &str,
        object_key: &str,
        expires_in_secs: u64,
        now: DateTime<Utc>,
    ) -> Option<(String, String)> {
        let endpoint = self.endpoint.as_deref()?.trim_end_matches('/');
        let bucket = self.bucket.as_deref()?.trim();
        let access_key = self.access_key.as_deref()?.trim();
        let secret_key = self.secret_key.as_deref()?.trim();

        let host = endpoint
            .strip_prefix("https://")
            .or_else(|| endpoint.strip_prefix("http://"))?
            .split('/')
            .next()?;

        let amz_date = now.format("%Y%m%dT%H%M%SZ").to_string();
        let date_stamp = now.format("%Y%m%d").to_string();
        let region = self.region.trim();
        let service = "s3";
        let credential_scope = format!("{date_stamp}/{region}/{service}/aws4_request");
        let credential = format!("{access_key}/{credential_scope}");

        let clean_key = object_key.trim_start_matches('/');
        let canonical_uri = format!("/{bucket}/{clean_key}");

        let query_pairs = [
            ("X-Amz-Algorithm", "AWS4-HMAC-SHA256".to_string()),
            ("X-Amz-Credential", credential),
            ("X-Amz-Date", amz_date.clone()),
            ("X-Amz-Expires", expires_in_secs.to_string()),
            ("X-Amz-SignedHeaders", "host".to_string()),
        ];
        let canonical_query = query_pairs
            .iter()
            .map(|(k, v)| format!("{}={}", url_encode(k), url_encode(v)))
            .collect::<Vec<_>>()
            .join("&");

        let canonical_headers = format!("host:{host}\n");
        let canonical_request = format!(
            "{}\n{}\n{}\n{}\nhost\nUNSIGNED-PAYLOAD",
            method.to_uppercase(),
            canonical_uri,
            canonical_query,
            canonical_headers
        );
        let hashed_canonical = sha256_hex(canonical_request.as_bytes());
        let string_to_sign = format!(
            "AWS4-HMAC-SHA256\n{amz_date}\n{credential_scope}\n{hashed_canonical}"
        );

        let k_secret = format!("AWS4{secret_key}");
        let k_date = hmac_sha256_bytes(k_secret.as_bytes(), date_stamp.as_bytes());
        let k_region = hmac_sha256_bytes(&k_date, region.as_bytes());
        let k_service = hmac_sha256_bytes(&k_region, service.as_bytes());
        let k_signing = hmac_sha256_bytes(&k_service, b"aws4_request");
        let sig_bytes = hmac_sha256_bytes(&k_signing, string_to_sign.as_bytes());

        let mut signature = String::with_capacity(64);
        for b in sig_bytes {
            signature.push_str(&format!("{:02x}", b));
        }
        let url = format!(
            "{endpoint}{canonical_uri}?{canonical_query}&X-Amz-Signature={signature}"
        );
        Some((url, signature))
    }
}

fn url_encode(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_allowed_mime_types() {
        assert!(StorageConfig::is_allowed_mime("application/pdf"));
        assert!(StorageConfig::is_allowed_mime("IMAGE/PNG"));
        assert!(!StorageConfig::is_allowed_mime("application/x-msdownload"));
        assert!(!StorageConfig::is_allowed_mime("text/html"));
    }

    #[test]
    fn generates_sigv4_presigned_url() {
        let cfg = StorageConfig {
            bucket: Some("edusync".to_string()),
            endpoint: Some("https://acct.r2.cloudflarestorage.com".to_string()),
            region: "auto".to_string(),
            access_key: Some("AKIAEXAMPLE".to_string()),
            secret_key: Some("secret-key-example".to_string()),
            public_base_url: None,
            max_upload_bytes: MAX_UPLOAD_BYTES,
        };
        let dt = DateTime::parse_from_rfc3339("2026-12-19T12:00:00Z")
            .expect("date")
            .with_timezone(&Utc);
        let (url, sig) = cfg
            .presign_s3_v4("PUT", "uploads/u1/test.pdf", 900, dt)
            .expect("presign");
        assert!(url.contains("X-Amz-Algorithm=AWS4-HMAC-SHA256"));
        assert!(url.contains("X-Amz-Signature="));
        assert_eq!(sig.len(), 64);
    }
}
