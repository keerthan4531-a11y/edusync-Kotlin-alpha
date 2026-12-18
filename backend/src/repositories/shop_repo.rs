use mongodb::{
    bson::doc,
    options::{FindOptions, ReplaceOptions},
    Collection, Database,
};

use crate::core::error::AppError;
use crate::models::coding_shop::{ShopItemDoc, UserInventoryDoc};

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
}
