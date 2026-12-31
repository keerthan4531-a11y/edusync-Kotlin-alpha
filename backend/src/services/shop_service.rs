use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::coding_shop::{
    DailyChestClaimResponse, DailyChestStatusDto, PurchaseShopItemResponse, ShopItemDoc,
    ShopItemStateDto, ShopStateResponse, UserInventoryDoc,
};
use crate::models::credits::{TxKind, XpTransactionDoc};
use crate::repositories::{credits_repo::CreditsRepo, shop_repo::ShopRepo, user_repo::UserRepo};
use crate::services::gamification_service::GamificationService;

const CHEST_COOLDOWN_SECS: i64 = 86_400; // 24 hours
const CHEST_REWARD_COINS: i64 = 25;
const CHEST_REWARD_XP: i64 = 50;

pub struct ShopService;

impl ShopService {
    fn is_stackable_category(cat: &str) -> bool {
        matches!(cat.trim().to_uppercase().as_str(), "POWERUP" | "CONSUMABLE")
    }

    pub async fn catalog(db: &Database) -> Result<Vec<ShopItemDoc>, AppError> {
        let items = ShopRepo::list_catalog(db).await?;
        if !items.is_empty() {
            return Ok(items);
        }
        let defaults = vec![
            ShopItemDoc {
                id: "item_shield".to_string(),
                name: "Streak Shield Guard".to_string(),
                description: "Protects your coding streak if you skip a day.".to_string(),
                category: "POWERUP".to_string(),
                price_coins: 100,
                icon_key: "shield".to_string(),
                enabled: true,
            },
            ShopItemDoc {
                id: "item_duck".to_string(),
                name: "AI Debugging Duck".to_string(),
                description: "Dynamic hints for tricky coding errors inside the editor.".to_string(),
                category: "COMPANION".to_string(),
                price_coins: 150,
                icon_key: "bug".to_string(),
                enabled: true,
            },
            ShopItemDoc {
                id: "theme_dracula".to_string(),
                name: "Dracula Midnight Theme".to_string(),
                description: "Deep midnight violet border accents across your workspace.".to_string(),
                category: "THEME".to_string(),
                price_coins: 300,
                icon_key: "style".to_string(),
                enabled: true,
            },
            ShopItemDoc {
                id: "theme_cyberpunk".to_string(),
                name: "Cyberpunk Synth Theme".to_string(),
                description: "Vibrant cyan-violet glow border accents for your editor.".to_string(),
                category: "THEME".to_string(),
                price_coins: 400,
                icon_key: "palette".to_string(),
                enabled: true,
            },
        ];
        for item in &defaults {
            let _ = ShopRepo::upsert_item(db, item).await;
        }
        Ok(defaults)
    }

    pub async fn get_shop_state(
        db: &Database,
        user_id: &str,
    ) -> Result<ShopStateResponse, AppError> {
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        let catalog = Self::catalog(db).await?;
        let inv = ShopRepo::list_inventory(db, user_id).await?;
        let claim = ShopRepo::get_chest_claim(db, user_id).await?;

        let now = now_utc();
        let (can_claim, next_claim_at_ms) = match claim {
            Some(c) => {
                let next_at = c.last_claimed_at + chrono::Duration::seconds(CHEST_COOLDOWN_SECS);
                if now >= next_at {
                    (true, 0_i64)
                } else {
                    (false, next_at.timestamp_millis())
                }
            }
            None => (true, 0_i64),
        };

        let items = catalog
            .into_iter()
            .map(|it| {
                let entry = inv.iter().find(|i| i.item_id == it.id);
                let count = entry.map(|e| e.quantity).unwrap_or(0);
                ShopItemStateDto {
                    item_id: it.id,
                    name: it.name,
                    description: it.description,
                    is_stackable: Self::is_stackable_category(&it.category),
                    category: it.category,
                    price: it.price_coins,
                    icon_key: it.icon_key,
                    is_owned: count > 0,
                    is_equipped: entry.map(|e| e.equipped).unwrap_or(false),
                    owned_count: count,
                }
            })
            .collect();

        Ok(ShopStateResponse {
            balance: user.coins,
            currency_label: "Coins".to_string(),
            daily_chest: DailyChestStatusDto {
                can_claim,
                next_claim_at_ms,
                cooldown_seconds: CHEST_COOLDOWN_SECS,
                reward_coins: CHEST_REWARD_COINS,
                reward_xp: CHEST_REWARD_XP,
            },
            items,
        })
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

        // Idempotent guard: never charge twice for non-stackable permanent unlocks
        if !Self::is_stackable_category(&item.category) {
            if let Some(existing) = ShopRepo::find_user_item(db, user_id, &item.id).await? {
                let user = UserRepo::find_by_id(db, user_id)
                    .await?
                    .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
                return Ok(PurchaseShopItemResponse {
                    remaining_coins: user.coins,
                    inventory_item: existing,
                });
            }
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

    pub async fn equip_item(
        db: &Database,
        user_id: &str,
        item_id: &str,
        equipped: bool,
    ) -> Result<(), AppError> {
        let entry = ShopRepo::find_user_item(db, user_id, item_id.trim())
            .await?
            .ok_or_else(|| AppError::BadRequest("Item not owned".to_string()))?;
        ShopRepo::set_equipped(db, user_id, &entry.item_id, &entry.category, equipped).await
    }

    pub async fn claim_daily_chest(
        db: &Database,
        user_id: &str,
    ) -> Result<DailyChestClaimResponse, AppError> {
        let now = now_utc();
        if let Some(prev) = ShopRepo::get_chest_claim(db, user_id).await? {
            let next_at = prev.last_claimed_at + chrono::Duration::seconds(CHEST_COOLDOWN_SECS);
            if now < next_at {
                return Err(AppError::BadRequest(
                    "Daily chest already claimed. Come back after cooldown.".to_string(),
                ));
            }
        }
        let claimed_at = ShopRepo::record_chest_claim(db, user_id).await?;
        let next_claim_at = claimed_at + chrono::Duration::seconds(CHEST_COOLDOWN_SECS);

        let updated = GamificationService::award(
            db,
            user_id,
            CHEST_REWARD_XP,
            CHEST_REWARD_COINS,
            "Daily Coding Chest Reward",
            Some(format!("chest-{}", claimed_at.format("%Y-%m-%d"))),
        )
        .await?;

        Ok(DailyChestClaimResponse {
            coins_awarded: CHEST_REWARD_COINS,
            xp_awarded: CHEST_REWARD_XP,
            new_balance: updated.coins,
            next_claim_at_ms: next_claim_at.timestamp_millis(),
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
