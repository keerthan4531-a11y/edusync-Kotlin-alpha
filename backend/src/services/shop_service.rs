use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::coding_shop::{
    PurchaseShopItemResponse, ShopItemDoc, UserInventoryDoc,
};
use crate::models::credits::{TxKind, XpTransactionDoc};
use crate::repositories::{credits_repo::CreditsRepo, shop_repo::ShopRepo, user_repo::UserRepo};

pub struct ShopService;

impl ShopService {
    pub async fn catalog(db: &Database) -> Result<Vec<ShopItemDoc>, AppError> {
        let items = ShopRepo::list_catalog(db).await?;
        if !items.is_empty() {
            return Ok(items);
        }
        let defaults = vec![
            ShopItemDoc {
                id: "streak_freeze".to_string(),
                name: "Streak Freeze".to_string(),
                description: "Protects your daily learning streak for 1 missed day.".to_string(),
                category: "POWERUP".to_string(),
                price_coins: 100,
                icon_key: "ic_freeze".to_string(),
                enabled: true,
            },
            ShopItemDoc {
                id: "xp_booster_2x".to_string(),
                name: "2x XP Booster".to_string(),
                description: "Bonus badge & boost for your next coding challenge.".to_string(),
                category: "POWERUP".to_string(),
                price_coins: 180,
                icon_key: "ic_bolt".to_string(),
                enabled: true,
            },
            ShopItemDoc {
                id: "theme_neon_badge".to_string(),
                name: "Cyber Neon Frame".to_string(),
                description: "Unlock exclusive Cyber Neon profile frame on leaderboard.".to_string(),
                category: "COSMETIC".to_string(),
                price_coins: 250,
                icon_key: "ic_frame".to_string(),
                enabled: true,
            },
        ];
        for item in &defaults {
            let _ = ShopRepo::upsert_item(db, item).await;
        }
        Ok(defaults)
    }

    pub async fn purchase(
        db: &Database,
        user_id: &str,
        item_id: &str,
    ) -> Result<PurchaseShopItemResponse, AppError> {
        let _ = Self::catalog(db).await?;
        let item = ShopRepo::find_item(db, item_id.trim())
            .await?
            .ok_or_else(|| AppError::NotFound("Shop item not found".to_string()))?;
        if !item.enabled {
            return Err(AppError::BadRequest(
                "This shop item is currently unavailable".to_string(),
            ));
        }
        if item.price_coins <= 0 {
            return Err(AppError::BadRequest("Invalid item price".to_string()));
        }

        let updated_user = UserRepo::atomic_spend_coins(db, user_id, item.price_coins)
            .await?
            .ok_or_else(|| AppError::BadRequest("Insufficient coins".to_string()))?;

        let tx = XpTransactionDoc {
            id: Uuid::new_v4().to_string(),
            user_id: user_id.to_string(),
            kind: TxKind::Spend,
            xp_delta: 0,
            coins_delta: -item.price_coins,
            reason: format!("Purchased shop item: {}", item.name),
            reference_id: Some(item.id.clone()),
            created_at: now_utc(),
        };
        CreditsRepo::insert(db, &tx).await?;

        let inv_entry = UserInventoryDoc {
            id: Uuid::new_v4().to_string(),
            user_id: user_id.to_string(),
            item_id: item.id,
            item_name: item.name,
            category: item.category,
            quantity: 1,
            equipped: false,
            purchased_at: now_utc(),
        };
        let saved = ShopRepo::increment_inventory(db, &inv_entry).await?;

        Ok(PurchaseShopItemResponse {
            remaining_coins: updated_user.coins,
            inventory_item: saved,
        })
    }

    pub async fn list_inventory(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<UserInventoryDoc>, AppError> {
        ShopRepo::list_inventory(db, user_id).await
    }

    pub async fn admin_list_all(db: &Database) -> Result<Vec<ShopItemDoc>, AppError> {
        let _ = Self::catalog(db).await?;
        ShopRepo::list_all(db).await
    }

    pub async fn admin_upsert_item(
        db: &Database,
        item: &ShopItemDoc,
    ) -> Result<(), AppError> {
        ShopRepo::upsert_item(db, item).await
    }
}
