use mongodb::Database;
use uuid::Uuid;

use crate::config::{env::AppConfig, storage::StorageConfig};
use crate::core::{
    crypto::hmac_sha256_hex,
    error::AppError,
    sanitizer::sanitize_filename,
    time::now_utc,
};
use crate::models::storage::{
    RequestUploadUrlRequest, SignedUploadUrlResponse, UploadedFileDoc,
};
use crate::repositories::storage_repo::StorageRepo;

pub struct StorageService;

impl StorageService {
    pub async fn create_upload_url(
        db: &Database,
        config: &AppConfig,
        owner_id: &str,
        req: RequestUploadUrlRequest,
    ) -> Result<SignedUploadUrlResponse, AppError> {
        let storage_cfg = StorageConfig::from_app_config(config);
        let content_type = req.content_type.trim().to_lowercase();
        if !StorageConfig::is_allowed_mime(&content_type) {
            return Err(AppError::BadRequest(format!(
                "Disallowed file content type: {content_type}"
            )));
        }
        if req.size_bytes == 0 || req.size_bytes > storage_cfg.max_upload_bytes {
            return Err(AppError::BadRequest(format!(
                "File size must be between 1 byte and {} MB",
                storage_cfg.max_upload_bytes / (1024 * 1024)
            )));
        }

        let safe_filename = sanitize_filename(&req.filename);
        let file_id = format!("file-{}", Uuid::new_v4());
        let purpose = req
            .purpose
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("general")
            .to_lowercase();
        let object_key = format!("uploads/{owner_id}/{file_id}_{safe_filename}");

        let expires_in_secs = 900_u64;
        let now = now_utc();
        let (upload_url, signature) = match storage_cfg.presign_s3_v4(
            "PUT",
            &object_key,
            expires_in_secs,
            now,
        ) {
            Some(pair) => pair,
            None => {
                let sign_payload = format!(
                    "{file_id}:{owner_id}:{object_key}:{content_type}:{}",
                    req.size_bytes
                );
                let fallback_sig = hmac_sha256_hex(&config.cert_signing_secret, &sign_payload);
                (format!("/api/files/{file_id}"), fallback_sig)
            }
        };
        let public_url = storage_cfg
            .public_base_url
            .as_deref()
            .map(|base| format!("{}/{}", base.trim_end_matches('/'), object_key));

        let file = UploadedFileDoc {
            id: file_id,
            owner_id: owner_id.to_string(),
            original_name: req.filename.trim().to_string(),
            safe_filename,
            object_key,
            content_type,
            size_bytes: req.size_bytes,
            purpose,
            public_url,
            status: "PENDING_UPLOAD".to_string(),
            created_at: now_utc(),
        };
        StorageRepo::insert(db, &file).await?;

        Ok(SignedUploadUrlResponse {
            file,
            upload_url,
            method: "PUT",
            expires_in_secs,
            signature,
            storage_configured: storage_cfg.is_configured(),
        })
    }

    pub async fn get_file(
        db: &Database,
        user_id: &str,
        is_staff: bool,
        file_id: &str,
    ) -> Result<UploadedFileDoc, AppError> {
        let doc = StorageRepo::find_by_id(db, file_id)
            .await?
            .ok_or_else(|| AppError::NotFound("File not found".to_string()))?;
        if doc.owner_id != user_id && !is_staff {
            return Err(AppError::Forbidden("Access denied to this file".to_string()));
        }
        Ok(doc)
    }

    pub async fn get_download_url(
        db: &Database,
        config: &AppConfig,
        user_id: &str,
        is_staff: bool,
        file_id: &str,
    ) -> Result<SignedUploadUrlResponse, AppError> {
        let file = Self::get_file(db, user_id, is_staff, file_id).await?;
        let storage_cfg = StorageConfig::from_app_config(config);
        let expires_in_secs = 600_u64;
        let (upload_url, signature) = match storage_cfg.presign_s3_v4(
            "GET",
            &file.object_key,
            expires_in_secs,
            now_utc(),
        ) {
            Some(pair) => pair,
            None => {
                let fallback_url = file
                    .public_url
                    .clone()
                    .unwrap_or_else(|| format!("/api/files/{}", file.id));
                let sig = hmac_sha256_hex(&config.cert_signing_secret, &file.object_key);
                (fallback_url, sig)
            }
        };
        Ok(SignedUploadUrlResponse {
            file,
            upload_url,
            method: "GET",
            expires_in_secs,
            signature,
            storage_configured: storage_cfg.is_configured(),
        })
    }

    pub async fn list_my_files(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<UploadedFileDoc>, AppError> {
        StorageRepo::list_for_user(db, user_id).await
    }

    pub async fn delete_file(
        db: &Database,
        user_id: &str,
        file_id: &str,
    ) -> Result<(), AppError> {
        let deleted = StorageRepo::delete_owned(db, file_id, user_id).await?;
        if !deleted {
            return Err(AppError::NotFound("File not found or not owned by you".to_string()));
        }
        Ok(())
    }
}
