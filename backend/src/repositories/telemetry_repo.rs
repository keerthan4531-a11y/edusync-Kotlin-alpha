use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::ai_admin::AiRouteAttemptDoc;

pub struct TelemetryRepo;

impl TelemetryRepo {
    fn attempts(db: &Database) -> Collection<AiRouteAttemptDoc> {
        db.collection::<AiRouteAttemptDoc>("ai_route_attempts")
    }

    pub async fn record_attempt(
        db: &Database,
        attempt: &AiRouteAttemptDoc,
    ) -> Result<(), AppError> {
        Self::attempts(db).insert_one(attempt).await?;
        Ok(())
    }

    pub async fn count_all(db: &Database) -> Result<u64, AppError> {
        Ok(Self::attempts(db).count_documents(doc! {}).await?)
    }

    pub async fn count_success(db: &Database) -> Result<u64, AppError> {
        Ok(Self::attempts(db)
            .count_documents(doc! { "success": true })
            .await?)
    }

    pub async fn list_recent(
        db: &Database,
        limit: i64,
    ) -> Result<Vec<AiRouteAttemptDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(limit.clamp(1, 100))
            .build();
        let mut cursor = Self::attempts(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn prune_older_than(
        db: &Database,
        cutoff: chrono::DateTime<chrono::Utc>,
    ) -> Result<u64, AppError> {
        let cutoff_str = cutoff.to_rfc3339();
        let cutoff_dt = bson::DateTime::from_chrono(cutoff);
        let res = Self::attempts(db)
            .delete_many(doc! {
                "$or": [
                    { "created_at": { "$type": "date", "$lt": cutoff_dt } },
                    { "created_at": { "$type": "string", "$lt": cutoff_str } }
                ]
            })
            .await?;
        Ok(res.deleted_count)
    }
}
