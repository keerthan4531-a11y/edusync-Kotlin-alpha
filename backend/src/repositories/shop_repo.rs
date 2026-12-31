use mongodb::{
    bson::doc,
    options::{FindOptions, ReplaceOptions, UpdateOptions},
    Collection, Database,
};

use crate::core::{error::AppError, time::now_utc};
use crate::models::coding_shop::{DailyChestClaimDoc, ShopItemDoc, UserInventoryDoc};

pub struct ShopRepo;

impl ShopRepo {
    fn items(db: &Database) -> Collection<ShopItemDoc> {
        db.collection::<ShopItemDoc>("shop_items")
    }

    fn inventory(db: &Database) -> Collection<UserInventoryDoc> {
        db.collection::<UserInventoryDoc>("user_inventory")
    }

    pub async fn list_catalog(db: &Database) -> Result<Vec<ShopItemDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "price_coins": 1 }).build();
        let mut cursor = Self::items(db)
            .find(doc! { "enabled": true })
            .with_options(opts)
            .await?;
        let mut out = Vec::new();
        while cursor.advance().await? {
            out.push(cursor.deserialize_current()?);
        }
        Ok(out)
    }

    pub async fn list_all(db: &Database) -> Result<Vec<ShopItemDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "price_coins": 1 }).build();
        let mut cursor = Self::items(db).find(doc! {}).with_options(opts).await?;
        let mut out = Vec::new();
        while cursor.advance().await? {
            out.push(cursor.deserialize_current()?);
        }
        Ok(out)
    }

    pub async fn find_item(db: &Database, item_id: &str) -> Result<Option<ShopItemDoc>, AppError> {
        Ok(Self::items(db)
            .find_one(doc! { "_id": item_id, "enabled": true })
            .await?)
    }

    pub async fn upsert_item(db: &Database, item: &ShopItemDoc) -> Result<(), AppError> {
        let opts = ReplaceOptions::builder().upsert(true).build();
        Self::items(db)
            .replace_one(doc! { "_id": &item.id }, item)
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn list_inventory(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<UserInventoryDoc>, AppError> {
        let mut cursor = Self::inventory(db).find(doc! { "user_id": user_id }).await?;
        let mut out = Vec::new();
        while cursor.advance().await? {
            out.push(cursor.deserialize_current()?);
        }
        Ok(out)
    }

    pub async fn increment_inventory(
        db: &Database,
        entry: &UserInventoryDoc,
    ) -> Result<UserInventoryDoc, AppError> {
        let existing = Self::inventory(db)
            .find_one(doc! { "user_id": &entry.user_id, "item_id": &entry.item_id })
            .await?;
        if let Some(mut cur) = existing {
            cur.quantity += 1;
            Self::inventory(db)
                .update_one(
                    doc! { "_id": &cur.id },
                    doc! { "$inc": { "quantity": 1 } },
                )
                .await?;
            return Ok(cur);
        }
        Self::inventory(db).insert_one(entry).await?;
        Ok(entry.clone())
    }

    pub async fn find_user_item(
        db: &Database,
        user_id: &str,
        item_id: &str,
    ) -> Result<Option<UserInventoryDoc>, AppError> {
        Ok(Self::inventory(db)
            .find_one(doc! { "user_id": user_id, "item_id": item_id })
            .await?)
    }

    pub async fn set_equipped(
        db: &Database,
        user_id: &str,
        item_id: &str,
        category: &str,
        equipped: bool,
    ) -> Result<(), AppError> {
        if equipped {
            Self::inventory(db)
                .update_many(
                    doc! { "user_id": user_id, "category": category },
                    doc! { "$set": { "equipped": false } },
                )
                .await?;
        }
        Self::inventory(db)
            .update_one(
                doc! { "user_id": user_id, "item_id": item_id },
                doc! { "$set": { "equipped": equipped } },
            )
            .await?;
        Ok(())
    }

    fn chest_claims(db: &Database) -> Collection<DailyChestClaimDoc> {
        db.collection::<DailyChestClaimDoc>("daily_chest_claims")
    }

    pub async fn get_chest_claim(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<DailyChestClaimDoc>, AppError> {
        Ok(Self::chest_claims(db)
            .find_one(doc! { "user_id": user_id })
            .await?)
    }

    pub async fn record_chest_claim(db: &Database, user_id: &str) -> Result<chrono::DateTime<chrono::Utc>, AppError> {
        let now = now_utc();
        let opts = UpdateOptions::builder().upsert(true).build();
        Self::chest_claims(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": { "last_claimed_at": now },
                    "$setOnInsert": {
                        "_id": format!("dcc-{user_id}"),
                        "user_id": user_id,
                    }
                },
            )
            .with_options(opts)
            .await?;
        Ok(now)
    }
}
