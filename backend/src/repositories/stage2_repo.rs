use mongodb::{
    bson::doc,
    options::{FindOptions, UpdateOptions},
    Collection, Database,
};

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage2::{
    BossBattleProgressDoc, BossEntryProgress, BugHunterProgressDoc, CodeBattleMatchDoc,
    CodeBattleStatsDto, CodeQuestProgressDoc, CodeRunHistoryDoc, CodeSolveDoc, CodingChallengeDoc,
};

pub struct Stage2Repo;

impl Stage2Repo {
    fn challenges(db: &Database) -> Collection<CodingChallengeDoc> {
        db.collection::<CodingChallengeDoc>("stage2_challenges")
    }

    fn solves(db: &Database) -> Collection<CodeSolveDoc> {
        db.collection::<CodeSolveDoc>("stage2_solves")
    }

    fn history(db: &Database) -> Collection<CodeRunHistoryDoc> {
        db.collection::<CodeRunHistoryDoc>("stage2_run_history")
    }

    pub async fn count_challenges(db: &Database) -> Result<u64, AppError> {
        Ok(Self::challenges(db).count_documents(doc! {}).await?)
    }

    pub async fn insert_challenge(
        db: &Database,
        c: &CodingChallengeDoc,
    ) -> Result<(), AppError> {
        Self::challenges(db).insert_one(c).await?;
        Ok(())
    }

    pub async fn list_challenges(db: &Database) -> Result<Vec<CodingChallengeDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::challenges(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn find_challenge(
        db: &Database,
        id: &str,
    ) -> Result<Option<CodingChallengeDoc>, AppError> {
        Ok(Self::challenges(db).find_one(doc! { "_id": id }).await?)
    }

    pub async fn record_solve_if_first(
        db: &Database,
        solve: &CodeSolveDoc,
    ) -> Result<bool, AppError> {
        match Self::solves(db).insert_one(solve).await {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn list_solved_ids(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<String>, AppError> {
        let mut cursor = Self::solves(db)
            .find(doc! { "user_id": user_id })
            .await?;
        let mut ids = Vec::new();
        while cursor.advance().await? {
            if let Ok(doc) = cursor.deserialize_current() {
                ids.push(doc.challenge_id);
            }
        }
        Ok(ids)
    }

    pub async fn insert_history(db: &Database, h: &CodeRunHistoryDoc) -> Result<(), AppError> {
        Self::history(db).insert_one(h).await?;
        Ok(())
    }

    pub async fn list_history(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<CodeRunHistoryDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(30)
            .build();
        let mut cursor = Self::history(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    fn quest_progress(db: &Database) -> Collection<CodeQuestProgressDoc> {
        db.collection::<CodeQuestProgressDoc>("code_quest_progress")
    }

    pub async fn get_quest_progress(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<CodeQuestProgressDoc>, AppError> {
        let raw = db
            .collection::<mongodb::bson::Document>("code_quest_progress")
            .find_one(doc! { "user_id": user_id })
            .await?;
        let Some(doc_val) = raw else { return Ok(None) };
        match mongodb::bson::from_document::<CodeQuestProgressDoc>(doc_val) {
            Ok(parsed) => Ok(Some(parsed)),
            Err(err) => {
                tracing::warn!(user_id = %user_id, error = %err, "Failed to deserialize code_quest_progress; treating as fresh progress");
                Ok(None)
            }
        }
    }

    pub async fn upsert_quest_draft(
        db: &Database,
        user_id: &str,
        mission_id: &str,
        source_code: &str,
    ) -> Result<(), AppError> {
        let now = mongodb::bson::DateTime::from_chrono(now_utc());
        let draft_key = format!("last_draft.{mission_id}");
        let opts = UpdateOptions::builder().upsert(true).build();
        Self::quest_progress(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": {
                        draft_key: source_code,
                        "updated_at": now,
                    },
                    "$setOnInsert": {
                        "_id": format!("cqp-{user_id}"),
                        "user_id": user_id,
                        "unlocked_level": 1_i32,
                        "completed_missions": Vec::<String>::new(),
                        "xp_awarded_mission_ids": Vec::<String>::new(),
                        "best_code": doc! {},
                    }
                },
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    /// Atomically records mission completion and returns true ONLY on the first pass (idempotent XP).
    pub async fn record_quest_pass(
        db: &Database,
        user_id: &str,
        mission_id: &str,
        best_code: &str,
        next_unlocked_level: i32,
    ) -> Result<bool, AppError> {
        let existing = Self::get_quest_progress(db, user_id).await?;
        let already_awarded = existing
            .as_ref()
            .map(|p| p.xp_awarded_mission_ids.iter().any(|id| id == mission_id))
            .unwrap_or(false);

        let now = mongodb::bson::DateTime::from_chrono(now_utc());
        let best_key = format!("best_code.{mission_id}");
        let draft_key = format!("last_draft.{mission_id}");
        let opts = UpdateOptions::builder().upsert(true).build();
        Self::quest_progress(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": {
                        best_key: best_code,
                        draft_key: best_code,
                        "updated_at": now,
                    },
                    "$addToSet": {
                        "completed_missions": mission_id,
                        "xp_awarded_mission_ids": mission_id,
                    },
                    "$max": {
                        "unlocked_level": next_unlocked_level,
                    },
                    "$setOnInsert": {
                        "_id": format!("cqp-{user_id}"),
                        "user_id": user_id,
                    }
                },
            )
            .with_options(opts)
            .await?;

        Ok(!already_awarded)
    }

    fn battle_matches(db: &Database) -> Collection<CodeBattleMatchDoc> {
        db.collection::<CodeBattleMatchDoc>("code_battle_matches")
    }

    pub async fn insert_battle_match(
        db: &Database,
        m: &CodeBattleMatchDoc,
    ) -> Result<(), AppError> {
        Self::battle_matches(db).insert_one(m).await?;
        Ok(())
    }

    pub async fn find_battle_match(
        db: &Database,
        match_id: &str,
        user_id: &str,
    ) -> Result<Option<CodeBattleMatchDoc>, AppError> {
        Ok(Self::battle_matches(db)
            .find_one(doc! { "_id": match_id, "user_id": user_id })
            .await?)
    }

    /// Atomically settles an ACTIVE battle match once (prevents duplicate XP on retry).
    pub async fn settle_battle_match_if_active(
        db: &Database,
        match_id: &str,
        user_id: &str,
        outcome: &str,
        user_tests_passed: i32,
        user_solve_time_secs: Option<i64>,
        xp_awarded: i64,
    ) -> Result<bool, AppError> {
        let now = now_utc();
        let res = Self::battle_matches(db)
            .update_one(
                doc! { "_id": match_id, "user_id": user_id, "status": "ACTIVE" },
                doc! {
                    "$set": {
                        "status": "SETTLED",
                        "outcome": outcome,
                        "user_tests_passed": user_tests_passed,
                        "user_solve_time_secs": user_solve_time_secs,
                        "xp_awarded": xp_awarded,
                        "settled_at": now,
                    }
                },
            )
            .await?;
        Ok(res.modified_count == 1)
    }

    pub async fn get_battle_stats(
        db: &Database,
        user_id: &str,
    ) -> Result<CodeBattleStatsDto, AppError> {
        let mut cursor = Self::battle_matches(db)
            .find(doc! { "user_id": user_id, "status": "SETTLED" })
            .await?;
        let mut wins = 0_i64;
        let mut losses = 0_i64;
        let mut draws = 0_i64;
        while cursor.advance().await? {
            let m = cursor.deserialize_current()?;
            match m.outcome.as_deref() {
                Some("VICTORY") => wins += 1,
                Some("DRAW") => draws += 1,
                Some("DEFEAT") | Some("FORFEIT") | Some("TIME_UP") => losses += 1,
                _ => {}
            }
        }
        Ok(CodeBattleStatsDto {
            wins,
            losses,
            draws,
            played: wins + losses + draws,
        })
    }

    fn bug_progress(db: &Database) -> Collection<BugHunterProgressDoc> {
        db.collection::<BugHunterProgressDoc>("bug_hunter_progress")
    }

    pub async fn get_bug_progress(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<BugHunterProgressDoc>, AppError> {
        let raw = db
            .collection::<mongodb::bson::Document>("bug_hunter_progress")
            .find_one(doc! { "user_id": user_id })
            .await?;
        let Some(doc_val) = raw else { return Ok(None) };
        match mongodb::bson::from_document::<BugHunterProgressDoc>(doc_val) {
            Ok(parsed) => Ok(Some(parsed)),
            Err(err) => {
                tracing::warn!(user_id = %user_id, error = %err, "Failed to deserialize bug_hunter_progress; treating as fresh progress");
                Ok(None)
            }
        }
    }

    /// Atomically records solved bug ticket and returns true ONLY on first solve (idempotent XP).
    pub async fn record_bug_solve(
        db: &Database,
        user_id: &str,
        bug_id: &str,
    ) -> Result<bool, AppError> {
        let existing = Self::get_bug_progress(db, user_id).await?;
        let already = existing
            .as_ref()
            .map(|p| p.xp_awarded_bugs.iter().any(|id| id == bug_id))
            .unwrap_or(false);
        let now = now_utc();
        let opts = UpdateOptions::builder().upsert(true).build();
        Self::bug_progress(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": { "updated_at": now },
                    "$addToSet": {
                        "solved_bugs": bug_id,
                        "xp_awarded_bugs": bug_id,
                    },
                    "$setOnInsert": {
                        "_id": format!("bhp-{user_id}"),
                        "user_id": user_id,
                    }
                },
            )
            .with_options(opts)
            .await?;
        Ok(!already)
    }

    fn boss_progress(db: &Database) -> Collection<BossBattleProgressDoc> {
        db.collection::<BossBattleProgressDoc>("boss_battle_progress")
    }

    pub async fn get_boss_progress(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<BossBattleProgressDoc>, AppError> {
        let raw = db
            .collection::<mongodb::bson::Document>("boss_battle_progress")
            .find_one(doc! { "user_id": user_id })
            .await?;
        let Some(doc_val) = raw else { return Ok(None) };
        match mongodb::bson::from_document::<BossBattleProgressDoc>(doc_val) {
            Ok(parsed) => Ok(Some(parsed)),
            Err(err) => {
                tracing::warn!(user_id = %user_id, error = %err, "Failed to deserialize boss_battle_progress; treating as fresh progress");
                Ok(None)
            }
        }
    }

    pub async fn upsert_boss_draft(
        db: &Database,
        user_id: &str,
        boss_id: &str,
        source_code: &str,
    ) -> Result<(), AppError> {
        let now = now_utc();
        let draft_key = format!("bosses.{boss_id}.last_draft");
        let opts = UpdateOptions::builder().upsert(true).build();
        Self::boss_progress(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": {
                        draft_key: source_code,
                        "updated_at": now,
                    },
                    "$setOnInsert": {
                        "_id": format!("bbp-{user_id}"),
                        "user_id": user_id,
                    }
                },
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    /// Updates persisted boss HP & returns (previous_hp, new_hp, first_defeat_xp_flag).
    pub async fn record_boss_attack(
        db: &Database,
        user_id: &str,
        boss_id: &str,
        max_hp: i32,
        damage_per_test: i32,
        passed_count: usize,
        total_count: usize,
        source_code: &str,
    ) -> Result<(i32, i32, bool, bool), AppError> {
        let existing = Self::get_boss_progress(db, user_id).await?;
        let prev_entry: Option<&BossEntryProgress> = existing
            .as_ref()
            .and_then(|p| p.bosses.get(boss_id));
        let prev_hp = prev_entry.map(|e| e.current_hp).unwrap_or(max_hp);
        let prev_best = prev_entry.map(|e| e.best_passed_count).unwrap_or(0);
        let already_defeated = prev_entry.map(|e| e.is_defeated).unwrap_or(false);
        let already_awarded = prev_entry.map(|e| e.xp_awarded).unwrap_or(false);

        let new_best = prev_best.max(passed_count);
        let defeated_now = passed_count == total_count || already_defeated;
        let new_hp = if defeated_now {
            0
        } else {
            (max_hp - (new_best as i32) * damage_per_test).max(0)
        };
        let award_xp_now = defeated_now && !already_awarded;

        let now = now_utc();
        let entry_key = format!("bosses.{boss_id}");
        let mut entry = doc! {
            "passed_count": passed_count as i32,
            "best_passed_count": new_best as i32,
            "current_hp": new_hp,
            "is_defeated": defeated_now,
            "xp_awarded": already_awarded || award_xp_now,
            "last_draft": source_code,
        };
        if passed_count == total_count {
            entry.insert("best_code", source_code);
        } else if let Some(prev_best_code) = prev_entry.and_then(|e| e.best_code.as_ref()) {
            entry.insert("best_code", prev_best_code.clone());
        }

        let opts = UpdateOptions::builder().upsert(true).build();
        Self::boss_progress(db)
            .update_one(
                doc! { "user_id": user_id },
                doc! {
                    "$set": {
                        entry_key: entry,
                        "updated_at": now,
                    },
                    "$setOnInsert": {
                        "_id": format!("bbp-{user_id}"),
                        "user_id": user_id,
                    }
                },
            )
            .with_options(opts)
            .await?;

        Ok((prev_hp, new_hp, defeated_now, award_xp_now))
    }
}
