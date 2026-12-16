use mongodb::{bson::doc, Collection, Database};

use crate::core::error::AppError;
use crate::models::user::UserDoc;

pub struct UserRepo;

impl UserRepo {
    fn collection(db: &Database) -> Collection<UserDoc> {
        db.collection::<UserDoc>("users")
    }

    pub async fn find_by_email(db: &Database, email: &str) -> Result<Option<UserDoc>, AppError> {
        let normalized = email.trim().to_lowercase();
        let user = Self::collection(db)
            .find_one(doc! { "email": normalized })
            .await?;
        Ok(user)
    }

    pub async fn find_by_id(db: &Database, id: &str) -> Result<Option<UserDoc>, AppError> {
        let user = Self::collection(db).find_one(doc! { "_id": id }).await?;
        Ok(user)
    }

    pub async fn insert(db: &Database, user: &UserDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(user).await?;
        Ok(())
    }

    pub async fn count_all(db: &Database) -> Result<u64, AppError> {
        let count = Self::collection(db).count_documents(doc! {}).await?;
        Ok(count)
    }
}
