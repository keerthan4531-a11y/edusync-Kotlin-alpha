use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::storage::UploadedFileDoc;

pub struct StorageRepo;

impl StorageRepo {
    fn files(db: &Database) -> Collection<UploadedFileDoc> {
        db.collection::<UploadedFileDoc>("uploaded_files")
    }

    pub async fn insert(db: &Database, file: &UploadedFileDoc) -> Result<(), AppError> {
        Self::files(db).insert_one(file).await?;
        Ok(())
    }

    pub async fn find_by_id(
        db: &Database,
        file_id: &str,
    ) -> Result<Option<UploadedFileDoc>, AppError> {
        Ok(Self::files(db).find_one(doc! { "_id": file_id }).await?)
    }

    pub async fn list_for_user(
        db: &Database,
        owner_id: &str,
    ) -> Result<Vec<UploadedFileDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::files(db)
            .find(doc! { "owner_id": owner_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn delete_owned(
        db: &Database,
        file_id: &str,
        owner_id: &str,
    ) -> Result<bool, AppError> {
        let res = Self::files(db)
            .delete_one(doc! { "_id": file_id, "owner_id": owner_id })
            .await?;
        Ok(res.deleted_count > 0)
    }
}
