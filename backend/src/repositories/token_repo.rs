use chrono::{DateTime, Utc};
use mongodb::{
    bson::{doc, DateTime as BsonDateTime},
    Database,
};

use crate::core::error::AppError;

pub struct TokenRepo;

impl TokenRepo {
    fn revoked(db: &Database) -> mongodb::Collection<mongodb::bson::Document> {
        db.collection::<mongodb::bson::Document>("revoked_tokens")
    }

    pub async fn revoke(
        db: &Database,
        jti: &str,
        user_id: &str,
        expires_at: DateTime<Utc>,
    ) -> Result<(), AppError> {
        let doc_item = doc! {
            "_id": jti,
            "jti": jti,
            "user_id": user_id,
            "expires_at": BsonDateTime::from_chrono(expires_at),
            "revoked_at": BsonDateTime::now(),
        };
        match Self::revoked(db).insert_one(doc_item).await {
            Ok(_) => Ok(()),
            Err(err) if err.to_string().contains("E11000") => Ok(()),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn is_revoked(db: &Database, jti: &str) -> Result<bool, AppError> {
        let count = Self::revoked(db)
            .count_documents(doc! { "jti": jti })
            .await?;
        Ok(count > 0)
    }

    fn reset_tokens(db: &Database) -> mongodb::Collection<mongodb::bson::Document> {
        db.collection::<mongodb::bson::Document>("password_reset_tokens")
    }

    pub async fn store_password_reset(
        db: &Database,
        token_hash: &str,
        user_id: &str,
        expires_at: DateTime<Utc>,
    ) -> Result<(), AppError> {
        Self::reset_tokens(db)
            .insert_one(doc! {
                "_id": token_hash,
                "token_hash": token_hash,
                "user_id": user_id,
                "used": false,
                "expires_at": BsonDateTime::from_chrono(expires_at),
                "created_at": BsonDateTime::now(),
            })
            .await?;
        Ok(())
    }

    pub async fn consume_password_reset(
        db: &Database,
        token_hash: &str,
    ) -> Result<Option<String>, AppError> {
        let now = BsonDateTime::now();
        let doc_opt = Self::reset_tokens(db)
            .find_one_and_update(
                doc! {
                    "token_hash": token_hash,
                    "used": false,
                    "expires_at": { "$gt": now }
                },
                doc! { "$set": { "used": true, "used_at": now } },
            )
            .await?;
        Ok(doc_opt.and_then(|d| d.get_str("user_id").ok().map(str::to_string)))
    }
}
