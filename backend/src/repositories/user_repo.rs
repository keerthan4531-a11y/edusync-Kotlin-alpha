use mongodb::{
    bson::{doc, Bson},
    options::FindOptions,
    Collection, Database,
};

use crate::core::{error::AppError, time::now_utc};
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

    pub async fn find_by_register_number(
        db: &Database,
        register_number: &str,
    ) -> Result<Option<UserDoc>, AppError> {
        let normalized = register_number.trim().to_uppercase();
        if normalized.is_empty() {
            return Ok(None);
        }
        let user = Self::collection(db)
            .find_one(doc! { "register_number": normalized })
            .await?;
        Ok(user)
    }

    pub async fn list_ids_by_role(
        db: &Database,
        role: &str,
        limit: i64,
    ) -> Result<Vec<String>, AppError> {
        let opts = FindOptions::builder()
            .limit(limit.clamp(1, 1000))
            .build();
        let mut cursor = Self::collection(db)
            .find(doc! { "role": role, "is_active": true })
            .with_options(opts)
            .await?;
        let mut ids = Vec::new();
        while cursor.advance().await? {
            if let Ok(u) = cursor.deserialize_current() {
                ids.push(u.id);
            }
        }
        Ok(ids)
    }

    pub async fn insert(db: &Database, user: &UserDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(user).await?;
        Ok(())
    }

    pub async fn count_all(db: &Database) -> Result<u64, AppError> {
        let count = Self::collection(db).count_documents(doc! {}).await?;
        Ok(count)
    }

    pub async fn count_by_filter(
        db: &Database,
        filter: mongodb::bson::Document,
    ) -> Result<u64, AppError> {
        let count = Self::collection(db).count_documents(filter).await?;
        Ok(count)
    }

    pub async fn list_admin_users(
        db: &Database,
        role_filter: Option<&str>,
        query: &str,
        skip: u64,
        limit: i64,
    ) -> Result<(Vec<UserDoc>, u64), AppError> {
        let mut filter = doc! {};
        if let Some(role) = role_filter {
            filter.insert("role", role);
        }
        let escaped = escape_regex(query.trim());
        if !escaped.is_empty() {
            let regex = Bson::RegularExpression(bson::Regex {
                pattern: escaped,
                options: "i".to_string(),
            });
            filter.insert(
                "$or",
                vec![doc! { "name": regex.clone() }, doc! { "email": regex }],
            );
        }

        let total = Self::collection(db).count_documents(filter.clone()).await?;
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .skip(skip)
            .limit(limit.clamp(1, 100))
            .build();
        let mut cursor = Self::collection(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok((items, total))
    }

    pub async fn set_active(
        db: &Database,
        user_id: &str,
        is_active: bool,
    ) -> Result<Option<UserDoc>, AppError> {
        let update = if is_active {
            doc! {
                "$set": {
                    "is_active": true,
                    "updated_at": bson::DateTime::from_chrono(now_utc())
                }
            }
        } else {
            doc! {
                "$set": {
                    "is_active": false,
                    "updated_at": bson::DateTime::from_chrono(now_utc())
                },
                "$inc": { "token_version": 1_i64 }
            }
        };
        let updated = Self::collection(db)
            .find_one_and_update(doc! { "_id": user_id }, update)
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn update_password_hash(
        db: &Database,
        user_id: &str,
        password_hash: &str,
    ) -> Result<bool, AppError> {
        let res = Self::collection(db)
            .update_one(
                doc! { "_id": user_id },
                doc! {
                    "$set": {
                        "password_hash": password_hash,
                        "updated_at": bson::DateTime::from_chrono(now_utc())
                    },
                    "$inc": { "token_version": 1_i64 }
                },
            )
            .await?;
        Ok(res.matched_count > 0)
    }

    pub async fn set_e2ee_public_key(
        db: &Database,
        user_id: &str,
        public_key: &str,
    ) -> Result<(), AppError> {
        Self::collection(db)
            .update_one(
                doc! { "_id": user_id },
                doc! {
                    "$set": {
                        "e2ee_public_key": public_key,
                        "updated_at": bson::DateTime::from_chrono(now_utc())
                    }
                },
            )
            .await?;
        Ok(())
    }

    /// Atomic XP + coins increment (prevents lost updates under concurrent requests)
    pub async fn atomic_add_xp_and_coins(
        db: &Database,
        user_id: &str,
        xp_delta: i64,
        coins_delta: i64,
    ) -> Result<Option<UserDoc>, AppError> {
        let updated = Self::collection(db)
            .find_one_and_update(
                doc! { "_id": user_id, "is_active": true },
                doc! {
                    "$inc": { "xp": xp_delta, "coins": coins_delta },
                    "$set": { "updated_at": bson::DateTime::from_chrono(now_utc()) }
                },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    /// Atomic coin spend: succeeds ONLY if `coins >= cost` in MongoDB (anti-double-spend)
    pub async fn atomic_spend_coins(
        db: &Database,
        user_id: &str,
        cost: i64,
    ) -> Result<Option<UserDoc>, AppError> {
        let updated = Self::collection(db)
            .find_one_and_update(
                doc! { "_id": user_id, "is_active": true, "coins": { "$gte": cost } },
                doc! {
                    "$inc": { "coins": -cost },
                    "$set": { "updated_at": bson::DateTime::from_chrono(now_utc()) }
                },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn update_streak(
        db: &Database,
        user_id: &str,
        current_streak: i64,
        longest_streak: i64,
    ) -> Result<(), AppError> {
        Self::collection(db)
            .update_one(
                doc! { "_id": user_id },
                doc! {
                    "$set": {
                        "current_streak": current_streak,
                        "longest_streak": longest_streak,
                        "updated_at": bson::DateTime::from_chrono(now_utc())
                    }
                },
            )
            .await?;
        Ok(())
    }

    pub async fn update_profile(
        db: &Database,
        user_id: &str,
        set_fields: mongodb::bson::Document,
        unset_fields: mongodb::bson::Document,
    ) -> Result<Option<UserDoc>, AppError> {
        let mut set_doc = set_fields;
        set_doc.insert("updated_at", bson::DateTime::from_chrono(now_utc()));
        let mut update_doc = doc! { "$set": set_doc };
        if !unset_fields.is_empty() {
            update_doc.insert("$unset", unset_fields);
        }
        let updated = Self::collection(db)
            .find_one_and_update(doc! { "_id": user_id }, update_doc)
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    /// Escapes regex metacharacters to prevent ReDoS / injection
    pub async fn search_directory(
        db: &Database,
        query: &str,
        limit: i64,
    ) -> Result<Vec<UserDoc>, AppError> {
        let escaped = escape_regex(query.trim());
        let filter = if escaped.is_empty() {
            doc! { "is_active": true }
        } else {
            let regex = Bson::RegularExpression(bson::Regex {
                pattern: escaped,
                options: "i".to_string(),
            });
            doc! {
                "is_active": true,
                "$or": [
                    { "name": regex.clone() },
                    { "email": regex }
                ]
            }
        };

        let opts = FindOptions::builder().limit(limit.clamp(1, 50)).build();
        let mut cursor = Self::collection(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn top_students_by_xp(
        db: &Database,
        limit: i64,
    ) -> Result<Vec<UserDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "xp": -1 })
            .limit(limit.clamp(1, 100))
            .build();
        let mut cursor = Self::collection(db)
            .find(doc! { "role": "STUDENT", "is_active": true })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}

fn escape_regex(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.chars() {
        if "\\.^$|?*+()[]{}".contains(ch) {
            out.push('\\');
        }
        out.push(ch);
    }
    out
}
