use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::{error::AppError, time::now_utc};
use crate::models::session::DeviceSessionDoc;

pub struct SessionRepo;

impl SessionRepo {
    fn col(db: &Database) -> Collection<DeviceSessionDoc> {
        db.collection::<DeviceSessionDoc>("user_sessions")
    }

    pub async fn insert(db: &Database, session: &DeviceSessionDoc) -> Result<(), AppError> {
        Self::col(db).insert_one(session).await?;
        Ok(())
    }

    pub async fn list_active_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<DeviceSessionDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "last_seen_at": -1 })
            .limit(30)
            .build();
        let mut cursor = Self::col(db)
            .find(doc! { "user_id": user_id, "revoked": false })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn touch_by_jti(db: &Database, refresh_jti: &str) -> Result<(), AppError> {
        let now_str = now_utc().to_rfc3339();
        Self::col(db)
            .update_one(
                doc! { "refresh_jti": refresh_jti, "revoked": false },
                doc! { "$set": { "last_seen_at": now_str } },
            )
            .await?;
        Ok(())
    }

    pub async fn revoke_one(
        db: &Database,
        session_id: &str,
        user_id: &str,
    ) -> Result<bool, AppError> {
        let res = Self::col(db)
            .update_one(
                doc! { "_id": session_id, "user_id": user_id },
                doc! { "$set": { "revoked": true } },
            )
            .await?;
        Ok(res.modified_count > 0)
    }

    pub async fn revoke_all_for_user(db: &Database, user_id: &str) -> Result<u64, AppError> {
        let res = Self::col(db)
            .update_many(
                doc! { "user_id": user_id, "revoked": false },
                doc! { "$set": { "revoked": true } },
            )
            .await?;
        Ok(res.modified_count)
    }
}
