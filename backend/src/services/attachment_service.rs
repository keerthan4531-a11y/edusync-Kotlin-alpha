use bson::{doc, spec::BinarySubtype, Binary, DateTime as BsonDateTime};
use mongodb::{Collection, Database};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::config::storage::StorageConfig;
use crate::core::{error::AppError, sanitizer::sanitize_filename, time::now_utc};

/// Maximum binary size stored inline in MongoDB `file_blobs` (well under 16 MB BSON limit).
pub const MAX_INLINE_UPLOAD_BYTES: usize = 4 * 1024 * 1024;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FileBlobDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub owner_id: String,
    pub original_name: String,
    pub safe_filename: String,
    pub content_type: String,
    pub size_bytes: u64,
    pub data: Binary,
    pub created_at: BsonDateTime,
}

#[derive(Debug, Clone, Serialize)]
pub struct UploadedAttachmentDto {
    pub file_id: String,
    pub filename: String,
    pub content_type: String,
    pub size_bytes: u64,
    pub download_path: String,
}

pub struct AttachmentService;

impl AttachmentService {
    fn collection(db: &Database) -> Collection<FileBlobDoc> {
        db.collection::<FileBlobDoc>("file_blobs")
    }

    pub async fn store_blob(
        db: &Database,
        owner_id: &str,
        raw_filename: &str,
        raw_content_type: &str,
        bytes: Vec<u8>,
    ) -> Result<UploadedAttachmentDto, AppError> {
        if bytes.is_empty() {
            return Err(AppError::BadRequest("Uploaded file is empty".to_string()));
        }
        if bytes.len() > MAX_INLINE_UPLOAD_BYTES {
            return Err(AppError::BadRequest(
                "Attachment must be 4 MB or smaller".to_string(),
            ));
        }

        let clean_name = raw_filename.trim();
        let display_name = if clean_name.is_empty() {
            "attachment.bin"
        } else {
            clean_name
        };
        let safe_filename = sanitize_filename(display_name);

        let normalized_ct = raw_content_type
            .split(';')
            .next()
            .unwrap_or("application/octet-stream")
            .trim()
            .to_lowercase();
        let content_type = if StorageConfig::is_allowed_mime(&normalized_ct) {
            normalized_ct
        } else if normalized_ct.is_empty() || normalized_ct == "application/octet-stream" {
            guess_mime_from_name(&safe_filename).to_string()
        } else {
            return Err(AppError::BadRequest(format!(
                "Unsupported file type: {normalized_ct}"
            )));
        };

        let file_id = format!("att-{}", Uuid::new_v4());
        let size_bytes = bytes.len() as u64;
        let doc = FileBlobDoc {
            id: file_id.clone(),
            owner_id: owner_id.to_string(),
            original_name: display_name.to_string(),
            safe_filename: safe_filename.clone(),
            content_type: content_type.clone(),
            size_bytes,
            data: Binary {
                subtype: BinarySubtype::Generic,
                bytes,
            },
            created_at: BsonDateTime::from_chrono(now_utc()),
        };
        Self::collection(db).insert_one(&doc).await?;

        Ok(UploadedAttachmentDto {
            file_id: file_id.clone(),
            filename: safe_filename,
            content_type,
            size_bytes,
            download_path: format!("/api/files/{file_id}/content"),
        })
    }

    pub async fn fetch_blob(
        db: &Database,
        requester_id: &str,
        is_staff: bool,
        file_id: &str,
    ) -> Result<FileBlobDoc, AppError> {
        let doc = Self::collection(db)
            .find_one(doc! { "_id": file_id })
            .await?
            .ok_or_else(|| AppError::NotFound("Attachment not found".to_string()))?;
        if doc.owner_id != requester_id && !is_staff {
            return Err(AppError::Forbidden(
                "You do not have access to this attachment".to_string(),
            ));
        }
        Ok(doc)
    }
}

fn guess_mime_from_name(name: &str) -> &'static str {
    let lower = name.to_lowercase();
    if lower.ends_with(".pdf") {
        "application/pdf"
    } else if lower.ends_with(".png") {
        "image/png"
    } else if lower.ends_with(".jpg") || lower.ends_with(".jpeg") {
        "image/jpeg"
    } else if lower.ends_with(".webp") {
        "image/webp"
    } else if lower.ends_with(".txt") || lower.ends_with(".kt") || lower.ends_with(".java") || lower.ends_with(".py") || lower.ends_with(".c") || lower.ends_with(".cpp") || lower.ends_with(".js") || lower.ends_with(".md") {
        "text/plain"
    } else if lower.ends_with(".csv") {
        "text/csv"
    } else if lower.ends_with(".zip") {
        "application/zip"
    } else if lower.ends_with(".docx") {
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    } else if lower.ends_with(".pptx") {
        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    } else {
        "application/octet-stream"
    }
}
