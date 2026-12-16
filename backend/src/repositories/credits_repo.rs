use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::credits::XpTransactionDoc;

pub struct CreditsRepo;

impl CreditsRepo {
    fn collection(db: &Database) -> Collection<XpTransactionDoc> {
        db.collection::<XpTransactionDoc>("xp_transactions")
    }

    pub async fn insert(db: &Database, tx: &XpTransactionDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(tx).await?;
        Ok(())
    }

    pub async fn list_for_user(
        db: &Database,
        user_id: &str,
        skip: u64,
        limit: i64,
    ) -> Result<(Vec<XpTransactionDoc>, u64), AppError> {
        let filter = doc! { "user_id": user_id };
        let total = Self::collection(db).count_documents(filter.clone()).await?;
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .skip(skip)
            .limit(limit)
            .build();
        let mut cursor = Self::collection(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok((items, total))
    }
}
