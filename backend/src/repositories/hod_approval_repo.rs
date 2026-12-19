use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::hod::HodApprovalDoc;

pub struct HodApprovalRepo;

impl HodApprovalRepo {
    fn collection(db: &Database) -> Collection<HodApprovalDoc> {
        db.collection::<HodApprovalDoc>("hod_approvals")
    }

    pub async fn insert(db: &Database, item: &HodApprovalDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(item).await?;
        Ok(())
    }

    pub async fn list(db: &Database, status_filter: Option<&str>) -> Result<Vec<HodApprovalDoc>, AppError> {
        let filter = match status_filter {
            Some(s) => doc! { "status": s },
            None => doc! {},
        };
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::collection(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn update_status(
        db: &Database,
        approval_id: &str,
        status: &str,
        remarks: &str,
    ) -> Result<Option<HodApprovalDoc>, AppError> {
        let updated = Self::collection(db)
            .find_one_and_update(
                doc! { "_id": approval_id, "status": "PENDING" },
                doc! { "$set": { "status": status, "remarks": remarks } },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn count_pending(db: &Database) -> Result<u64, AppError> {
        let count = Self::collection(db)
            .count_documents(doc! { "status": "PENDING" })
            .await?;
        Ok(count)
    }
}
