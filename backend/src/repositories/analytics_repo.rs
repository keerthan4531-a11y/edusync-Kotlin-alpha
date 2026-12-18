use mongodb::{bson::doc, Database};

use crate::core::error::AppError;

pub struct AnalyticsRepo;

impl AnalyticsRepo {
    pub async fn count_collection(db: &Database, name: &str) -> Result<u64, AppError> {
        let count = db
            .collection::<mongodb::bson::Document>(name)
            .count_documents(doc! {})
            .await?;
        Ok(count)
    }

    pub async fn count_users_min_xp(db: &Database, min_xp: i64) -> Result<u64, AppError> {
        let count = db
            .collection::<mongodb::bson::Document>("users")
            .count_documents(doc! { "role": "STUDENT", "xp": { "$gte": min_xp } })
            .await?;
        Ok(count)
    }
}
