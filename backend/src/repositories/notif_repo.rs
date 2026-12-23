use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::mail_notif::NotificationDoc;

pub struct NotifRepo;

impl NotifRepo {
    fn collection(db: &Database) -> Collection<NotificationDoc> {
        db.collection::<NotificationDoc>("notifications")
    }

    pub async fn insert(db: &Database, notif: &NotificationDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(notif).await?;
        Ok(())
    }

    pub async fn list_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<NotificationDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(60)
            .build();
        let mut cursor = Self::collection(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn mark_read(db: &Database, notif_id: &str, user_id: &str) -> Result<(), AppError> {
        Self::collection(db)
            .update_one(
                doc! { "_id": notif_id, "user_id": user_id },
                doc! { "$set": { "is_read": true } },
            )
            .await?;
        Ok(())
    }

    pub async fn mark_all_read(db: &Database, user_id: &str) -> Result<(), AppError> {
        Self::collection(db)
            .update_many(
                doc! { "user_id": user_id, "is_read": false },
                doc! { "$set": { "is_read": true } },
            )
            .await?;
        Ok(())
    }

    pub async fn delete_one(
        db: &Database,
        notif_id: &str,
        user_id: &str,
    ) -> Result<bool, AppError> {
        let res = Self::collection(db)
            .delete_one(doc! { "_id": notif_id, "user_id": user_id })
            .await?;
        Ok(res.deleted_count > 0)
    }

    pub async fn clear_all(db: &Database, user_id: &str) -> Result<u64, AppError> {
        let res = Self::collection(db)
            .delete_many(doc! { "user_id": user_id })
            .await?;
        Ok(res.deleted_count)
    }
}
