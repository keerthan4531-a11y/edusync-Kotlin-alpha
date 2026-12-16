use mongodb::Database;
use uuid::Uuid;

use crate::config::constants::{
    level_for_xp, STAGE_1_UNLOCK_XP, STAGE_2_UNLOCK_XP, STAGE_3_UNLOCK_XP, STAGE_4_UNLOCK_XP,
};
use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    time::{ist_today, now_utc},
};
use crate::models::credits::{
    AdminAdjustCreditsRequest, CreditsSummaryDto, TransferCoinsRequest, TxKind, XpTransactionDoc,
};
use crate::models::student::{
    BadgeDto, CompleteDailyChallengeRequest, DailyChallengeItemDto, DailyChallengeStatusDto,
    DailyCompletionDoc, UserBadgeDoc,
};
use crate::models::user::UserSessionDto;
use crate::repositories::{credits_repo::CreditsRepo, student_repo::StudentRepo, user_repo::UserRepo};

pub struct GamificationService;

impl GamificationService {
    pub fn unlocked_stages(xp: i64) -> Vec<i32> {
        let mut stages = Vec::new();
        if xp >= STAGE_1_UNLOCK_XP {
            stages.push(1);
        }
        if xp >= STAGE_2_UNLOCK_XP {
            stages.push(2);
        }
        if xp >= STAGE_3_UNLOCK_XP {
            stages.push(3);
        }
        if xp >= STAGE_4_UNLOCK_XP {
            stages.push(4);
        }
        stages
    }

    pub async fn summary(db: &Database, user_id: &str) -> Result<CreditsSummaryDto, AppError> {
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        let level = level_for_xp(user.xp);
        Ok(CreditsSummaryDto {
            user_id: user.id,
            xp: user.xp,
            coins: user.coins,
            level,
            next_level_xp: level * 500,
            current_streak: user.current_streak,
            longest_streak: user.longest_streak,
            unlocked_stages: Self::unlocked_stages(user.xp),
        })
    }

    pub async fn transactions(
        db: &Database,
        user_id: &str,
        page: PageQuery,
    ) -> Result<Paginated<XpTransactionDoc>, AppError> {
        let (p, limit, skip) = page.normalized();
        let (items, total) = CreditsRepo::list_for_user(db, user_id, skip, limit as i64).await?;
        Ok(Paginated {
            items,
            page: p,
            limit,
            total,
        })
    }

    pub async fn award(
        db: &Database,
        user_id: &str,
        xp_delta: i64,
        coins_delta: i64,
        reason: &str,
        reference_id: Option<String>,
    ) -> Result<UserSessionDto, AppError> {
        if xp_delta < 0 || coins_delta < 0 {
            return Err(AppError::BadRequest("Reward deltas cannot be negative".to_string()));
        }
        let updated = UserRepo::atomic_add_xp_and_coins(db, user_id, xp_delta, coins_delta)
            .await?
            .ok_or_else(|| AppError::NotFound("Active user not found".to_string()))?;

        let tx = XpTransactionDoc {
            id: format!("tx-{}", Uuid::new_v4()),
            user_id: user_id.to_string(),
            kind: TxKind::Reward,
            xp_delta,
            coins_delta,
            reason: reason.to_string(),
            reference_id,
            created_at: now_utc(),
        };
        CreditsRepo::insert(db, &tx).await?;

        // Check milestone badge grants
        if updated.xp >= STAGE_3_UNLOCK_XP {
            let _ = StudentRepo::grant_badge_if_missing(
                db,
                &UserBadgeDoc {
                    id: format!("ub-{}", Uuid::new_v4()),
                    user_id: user_id.to_string(),
                    badge_id: "b4".to_string(),
                    earned_at: now_utc(),
                },
            )
            .await;
        }

        Ok(UserSessionDto::from(updated))
    }

    pub async fn transfer_coins(
        db: &Database,
        from_user_id: &str,
        req: TransferCoinsRequest,
    ) -> Result<UserSessionDto, AppError> {
        if req.amount <= 0 || req.amount > 500 {
            return Err(AppError::BadRequest(
                "Transfer amount must be between 1 and 500 coins".to_string(),
            ));
        }

        let target = UserRepo::find_by_email(db, &req.to_email)
            .await?
            .ok_or_else(|| AppError::NotFound("Recipient user not found".to_string()))?;

        if target.id == from_user_id {
            return Err(AppError::BadRequest("Cannot transfer coins to yourself".to_string()));
        }
        if !target.is_active {
            return Err(AppError::BadRequest("Recipient account is inactive".to_string()));
        }

        // Atomic check + deduct prevents race-condition double spend
        let sender_after = UserRepo::atomic_spend_coins(db, from_user_id, req.amount)
            .await?
            .ok_or_else(|| AppError::BadRequest("Insufficient coins for transfer".to_string()))?;

        // Credit recipient; if crediting fails, refund sender atomically
        if let Err(err) = UserRepo::atomic_add_xp_and_coins(db, &target.id, 0, req.amount).await {
            let _ = UserRepo::atomic_add_xp_and_coins(db, from_user_id, 0, req.amount).await;
            return Err(err);
        }

        let note = req
            .note
            .map(|n| n.trim().to_string())
            .filter(|n| !n.is_empty())
            .unwrap_or_else(|| "Peer coin transfer".to_string());
        let tx_ref = Uuid::new_v4().to_string();
        let now = now_utc();

        CreditsRepo::insert(
            db,
            &XpTransactionDoc {
                id: format!("tx-{}", Uuid::new_v4()),
                user_id: from_user_id.to_string(),
                kind: TxKind::TransferOut,
                xp_delta: 0,
                coins_delta: -req.amount,
                reason: format!("Sent to {}: {}", target.email, note),
                reference_id: Some(tx_ref.clone()),
                created_at: now,
            },
        )
        .await?;

        CreditsRepo::insert(
            db,
            &XpTransactionDoc {
                id: format!("tx-{}", Uuid::new_v4()),
                user_id: target.id,
                kind: TxKind::TransferIn,
                xp_delta: 0,
                coins_delta: req.amount,
                reason: format!("Received from {}: {}", sender_after.email, note),
                reference_id: Some(tx_ref),
                created_at: now,
            },
        )
        .await?;

        Ok(UserSessionDto::from(sender_after))
    }

    pub async fn admin_adjust(
        db: &Database,
        req: AdminAdjustCreditsRequest,
    ) -> Result<UserSessionDto, AppError> {
        let clean_reason = req.reason.trim();
        if clean_reason.is_empty() {
            return Err(AppError::BadRequest("Reason is required".to_string()));
        }
        let updated = UserRepo::atomic_add_xp_and_coins(db, &req.user_id, req.xp_delta, req.coins_delta)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        CreditsRepo::insert(
            db,
            &XpTransactionDoc {
                id: format!("tx-{}", Uuid::new_v4()),
                user_id: req.user_id,
                kind: TxKind::AdminAdjust,
                xp_delta: req.xp_delta,
                coins_delta: req.coins_delta,
                reason: clean_reason.to_string(),
                reference_id: None,
                created_at: now_utc(),
            },
        )
        .await?;

        Ok(UserSessionDto::from(updated))
    }

    pub async fn daily_status(
        db: &Database,
        user_id: &str,
    ) -> Result<DailyChallengeStatusDto, AppError> {
        let date_key = ist_today().to_string();
        let records = StudentRepo::list_daily_for_date(db, user_id, &date_key).await?;

        let find = |k: &str| records.iter().find(|r| r.challenge_key == k);
        let easy_r = find("easy");
        let med_r = find("medium");
        let hard_r = find("hard");

        let all_complete = easy_r.is_some() && med_r.is_some() && hard_r.is_some();

        Ok(DailyChallengeStatusDto {
            date_key,
            easy: DailyChallengeItemDto {
                key: "easy".to_string(),
                title: "Easy Challenge".to_string(),
                coin_reward: 10,
                is_done: easy_r.is_some(),
                score: easy_r.map_or(0, |r| r.score),
            },
            medium: DailyChallengeItemDto {
                key: "medium".to_string(),
                title: "Medium Challenge".to_string(),
                coin_reward: 30,
                is_done: med_r.is_some(),
                score: med_r.map_or(0, |r| r.score),
            },
            hard: DailyChallengeItemDto {
                key: "hard".to_string(),
                title: "Hard Challenge".to_string(),
                coin_reward: 50,
                is_done: hard_r.is_some(),
                score: hard_r.map_or(0, |r| r.score),
            },
            bonus_xp_awarded: if all_complete { 75 } else { 0 },
            all_complete,
        })
    }

    pub async fn complete_daily_challenge(
        db: &Database,
        user_id: &str,
        req: CompleteDailyChallengeRequest,
    ) -> Result<DailyChallengeStatusDto, AppError> {
        let key = req.key.trim().to_lowercase();
        let (coin_reward, default_score) = match key.as_str() {
            "easy" => (10_i64, 100_i64),
            "medium" => (30_i64, 90_i64),
            "hard" => (50_i64, 85_i64),
            _ => return Err(AppError::BadRequest("Invalid challenge key (use easy, medium, hard)".to_string())),
        };

        let score = req.score.unwrap_or(default_score).clamp(0, 100);
        let date_key = ist_today().to_string();
        let existing = StudentRepo::list_daily_for_date(db, user_id, &date_key).await?;
        let will_complete_all = existing.len() == 2 && !existing.iter().any(|r| r.challenge_key == key);
        let xp_reward = if will_complete_all { 75 } else { 25 };

        let inserted = StudentRepo::insert_daily_completion(
            db,
            &DailyCompletionDoc {
                id: format!("dc-{}", Uuid::new_v4()),
                user_id: user_id.to_string(),
                date_key: date_key.clone(),
                challenge_key: key.clone(),
                score,
                xp_awarded: xp_reward,
                coins_awarded: coin_reward,
                completed_at: now_utc(),
            },
        )
        .await?;

        if !inserted {
            return Err(AppError::Conflict(format!(
                "Daily challenge '{key}' already completed today"
            )));
        }

        Self::award(
            db,
            user_id,
            xp_reward,
            coin_reward,
            &format!("Daily challenge ({key}) completed"),
            Some(format!("{date_key}:{key}")),
        )
        .await?;

        if existing.is_empty() {
            if let Ok(Some(u)) = UserRepo::find_by_id(db, user_id).await {
                let new_streak = u.current_streak + 1;
                let longest = u.longest_streak.max(new_streak);
                let _ = UserRepo::update_streak(db, user_id, new_streak, longest).await;
            }
        }

        Self::daily_status(db, user_id).await
    }

    pub async fn badges(db: &Database, user_id: &str) -> Result<Vec<BadgeDto>, AppError> {
        let earned = StudentRepo::list_user_badges(db, user_id).await?;
        let catalog = [
            ("b1", "First Steps", "Completed Stage 1 intro challenge"),
            ("b2", "7-Day Streak", "Maintained a 7-day learning streak"),
            ("b3", "Speed Demon", "Solved 3 challenges under 5 mins"),
            ("b4", "Code Architect", "Unlocked Stage 3 Real-World Projects"),
            ("b5", "Interview Ready", "Scored 85%+ in Mock Interview"),
        ];

        Ok(catalog
            .iter()
            .map(|(id, title, desc)| {
                let found = earned.iter().find(|b| b.badge_id == *id);
                BadgeDto {
                    id: (*id).to_string(),
                    title: (*title).to_string(),
                    description: (*desc).to_string(),
                    unlocked: found.is_some(),
                    earned_date: found.map(|b| b.earned_at.format("%Y-%m-%d").to_string()),
                }
            })
            .collect())
    }
}
