use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::mail_notif::MailDoc;

pub struct MailRepo;

impl MailRepo {
    fn collection(db: &Database) -> Collection<MailDoc> {
        db.collection::<MailDoc>("mails")
    }

    pub async fn insert(db: &Database, mail: &MailDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(mail).await?;
        Ok(())
    }

    pub async fn list_for_user(db: &Database, user_id: &str) -> Result<Vec<MailDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::collection(db)
            .find(doc! { "$or": [{ "recipient_id": user_id }, { "sender_id": user_id }] })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn mark_read(db: &Database, mail_id: &str, user_id: &str) -> Result<(), AppError> {
        Self::collection(db)
            .update_one(
                doc! { "_id": mail_id, "recipient_id": user_id },
                doc! { "$set": { "read_by_recipient": true } },
            )
            .await?;
        Ok(())
    }

    pub async fn toggle_array_flag(
        db: &Database,
        mail_id: &str,
        field: &str,
        user_id: &str,
        add: bool,
    ) -> Result<(), AppError> {
        let op = if add { "$addToSet" } else { "$pull" };
        Self::collection(db)
            .update_one(
                doc! { "_id": mail_id, "$or": [{ "recipient_id": user_id }, { "sender_id": user_id }] },
                doc! { op: { field: user_id } },
            )
            .await?;
        Ok(())
    }
}
