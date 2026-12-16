use mongodb::{bson::doc, Collection, Database};

use crate::core::error::AppError;
use crate::models::student::{DailyCompletionDoc, UserBadgeDoc};

pub struct StudentRepo;

impl StudentRepo {
    fn daily_collection(db: &Database) -> Collection<DailyCompletionDoc> {
        db.collection::<DailyCompletionDoc>("daily_completions")
    }

    fn badge_collection(db: &Database) -> Collection<UserBadgeDoc> {
        db.collection::<UserBadgeDoc>("user_badges")
    }

    pub async fn list_daily_for_date(
        db: &Database,
        user_id: &str,
        date_key: &str,
    ) -> Result<Vec<DailyCompletionDoc>, AppError> {
        let mut cursor = Self::daily_collection(db)
            .find(doc! { "user_id": user_id, "date_key": date_key })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    /// Relies on unique index `(user_id, date_key, challenge_key)` to prevent double-awarding
    pub async fn insert_daily_completion(
        db: &Database,
        doc_item: &DailyCompletionDoc,
    ) -> Result<bool, AppError> {
        match Self::daily_collection(db).insert_one(doc_item).await {
            Ok(_) => Ok(true),
            Err(err) => {
                // MongoDB duplicate key error code is 11000
                if err.to_string().contains("E11000") {
                    Ok(false)
                } else {
                    Err(AppError::Database(err))
                }
            }
        }
    }

    pub async fn list_user_badges(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<UserBadgeDoc>, AppError> {
        let mut cursor = Self::badge_collection(db)
            .find(doc! { "user_id": user_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn grant_badge_if_missing(
        db: &Database,
        badge: &UserBadgeDoc,
    ) -> Result<bool, AppError> {
        match Self::badge_collection(db).insert_one(badge).await {
            Ok(_) => Ok(true),
            Err(err) => {
                if err.to_string().contains("E11000") {
                    Ok(false)
                } else {
                    Err(AppError::Database(err))
                }
            }
        }
    }
}
