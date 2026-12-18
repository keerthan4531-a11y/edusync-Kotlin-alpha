use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::certificates::StageCertificateDoc;

pub struct CertificateRepo;

impl CertificateRepo {
    fn col(db: &Database) -> Collection<StageCertificateDoc> {
        db.collection::<StageCertificateDoc>("certificates")
    }

    pub async fn find_for_user_stage(
        db: &Database,
        user_id: &str,
        stage: i32,
    ) -> Result<Option<StageCertificateDoc>, AppError> {
        Ok(Self::col(db)
            .find_one(doc! { "user_id": user_id, "stage": stage })
            .await?)
    }

    pub async fn find_by_token(
        db: &Database,
        token: &str,
    ) -> Result<Option<StageCertificateDoc>, AppError> {
        Ok(Self::col(db)
            .find_one(doc! { "verification_token": token })
            .await?)
    }

    pub async fn list_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<StageCertificateDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "stage": 1 }).build();
        let mut cursor = Self::col(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert(db: &Database, cert: &StageCertificateDoc) -> Result<(), AppError> {
        Self::col(db).insert_one(cert).await?;
        Ok(())
    }

    pub async fn list_all(db: &Database, limit: i64) -> Result<Vec<StageCertificateDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "issued_at": -1 })
            .limit(limit.clamp(1, 200))
            .build();
        let mut cursor = Self::col(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
