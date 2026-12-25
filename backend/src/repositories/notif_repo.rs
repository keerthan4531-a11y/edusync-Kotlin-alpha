use chrono::{DateTime, Utc};
use mongodb::{
    bson::{doc, Document},
    options::FindOptions,
    Collection, Database,
};

use crate::core::error::AppError;
use crate::models::mail_notif::NotificationDoc;

pub struct NotifRepo;

impl NotifRepo {
    fn collection(db: &Database) -> Collection<NotificationDoc> {
        db.collection::<NotificationDoc>("notifications")
    }

    fn owner_filter(user_id: &str) -> Document {
        doc! {
            "$or": [
                { "recipient_id": user_id },
                { "user_id": user_id }
            ]
        }
    }

    pub async fn insert(db: &Database, notif: &NotificationDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(notif).await?;
        Ok(())
    }

    pub async fn exists_recent_duplicate(
        db: &Database,
        recipient_id: &str,
        event_type: &str,
        target_id: &str,
        since: DateTime<Utc>,
    ) -> Result<bool, AppError> {
        if target_id.trim().is_empty() {
            return Ok(false);
        }
        let since_iso = since.to_rfc3339();
        let filter = doc! {
            "recipient_id": recipient_id,
            "type": event_type,
            "target_id": target_id,
            "created_at": { "$gte": since_iso }
        };
        let found = Self::collection(db).find_one(filter).await?;
        Ok(found.is_some())
    }

    pub async fn list_page(
        db: &Database,
        user_id: &str,
        category: Option<&str>,
        cursor_before: Option<DateTime<Utc>>,
        limit: i64,
    ) -> Result<(Vec<NotificationDoc>, Option<String>), AppError> {
        let clamped_limit = limit.clamp(1, 60);
        let mut clauses: Vec<Document> = vec![Self::owner_filter(user_id)];

        if let Some(cat) = category.map(|c| c.trim().to_uppercase()) {
            if !cat.is_empty() && cat != "ALL" {
                clauses.push(doc! {
                    "$or": [
                        { "category": &cat },
                        { "kind": &cat }
                    ]
                });
            }
        }
        if let Some(before) = cursor_before {
            clauses.push(doc! { "created_at": { "$lt": before.to_rfc3339() } });
        }

        let filter = if clauses.len() == 1 {
            clauses.pop().unwrap_or_default()
        } else {
            doc! { "$and": clauses }
        };

        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(clamped_limit + 1)
            .build();

        let mut cursor = Self::collection(db)
            .find(filter)
            .with_options(opts)
            .await?;

        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }

        let has_more = items.len() as i64 > clamped_limit;
        if has_more {
            items.truncate(clamped_limit as usize);
        }
        let next_cursor = if has_more {
            items.last().map(|d| d.created_at.to_rfc3339())
        } else {
            None
        };

        Ok((items, next_cursor))
    }

    pub async fn count_unread(db: &Database, user_id: &str) -> Result<u64, AppError> {
        let filter = doc! {
            "$and": [
                Self::owner_filter(user_id),
                { "is_read": false }
            ]
        };
        let count = Self::collection(db).count_documents(filter).await?;
        Ok(count)
    }

    pub async fn mark_read(
        db: &Database,
        notif_id: &str,
        user_id: &str,
        read_at: DateTime<Utc>,
    ) -> Result<(), AppError> {
        let filter = doc! {
            "$and": [
                { "_id": notif_id },
                Self::owner_filter(user_id)
            ]
        };
        Self::collection(db)
            .update_one(
                filter,
                doc! { "$set": { "is_read": true, "read_at": read_at.to_rfc3339() } },
            )
            .await?;
        Ok(())
    }

    pub async fn mark_all_read(
        db: &Database,
        user_id: &str,
        category: Option<&str>,
        read_at: DateTime<Utc>,
    ) -> Result<(), AppError> {
        let mut clauses: Vec<Document> = vec![
            Self::owner_filter(user_id),
            doc! { "is_read": false },
        ];
        if let Some(cat) = category.map(|c| c.trim().to_uppercase()) {
            if !cat.is_empty() && cat != "ALL" {
                clauses.push(doc! {
                    "$or": [
                        { "category": &cat },
                        { "kind": &cat }
                    ]
                });
            }
        }
        Self::collection(db)
            .update_many(
                doc! { "$and": clauses },
                doc! { "$set": { "is_read": true, "read_at": read_at.to_rfc3339() } },
            )
            .await?;
        Ok(())
    }

    pub async fn update_email_status(
        db: &Database,
        notif_id: &str,
        status: &str,
        sent_at: Option<DateTime<Utc>>,
        error: Option<&str>,
    ) -> Result<(), AppError> {
        let mut set_doc = doc! { "email_status": status };
        if let Some(ts) = sent_at {
            set_doc.insert("email_sent_at", ts.to_rfc3339());
        }
        if let Some(err) = error {
            let trimmed: String = err.chars().take(400).collect();
            set_doc.insert("email_error", trimmed);
        }
        Self::collection(db)
            .update_one(doc! { "_id": notif_id }, doc! { "$set": set_doc })
            .await?;
        Ok(())
    }

    pub async fn delete_one(
        db: &Database,
        notif_id: &str,
        user_id: &str,
    ) -> Result<bool, AppError> {
        let filter = doc! {
            "$and": [
                { "_id": notif_id },
                Self::owner_filter(user_id)
            ]
        };
        let res = Self::collection(db).delete_one(filter).await?;
        Ok(res.deleted_count > 0)
    }

    pub async fn clear_all(db: &Database, user_id: &str) -> Result<u64, AppError> {
        let res = Self::collection(db)
            .delete_many(Self::owner_filter(user_id))
            .await?;
        Ok(res.deleted_count)
    }
}
