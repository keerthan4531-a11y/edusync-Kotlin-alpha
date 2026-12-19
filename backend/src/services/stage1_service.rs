use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage1::{
    Stage1ChallengeDoc, Stage1SubmissionDoc, SubmitStage1Request, UpdateVocabRequest, VocabSrsDoc,
};
use crate::repositories::stage1_repo::Stage1Repo;
use crate::services::gamification_service::GamificationService;

pub struct Stage1Service;

impl Stage1Service {
    pub async fn list_challenges(
        db: &Database,
        kind: Option<&str>,
    ) -> Result<Vec<Stage1ChallengeDoc>, AppError> {
        Stage1Repo::list_challenges(db, kind).await
    }

    pub async fn submit(
        db: &Database,
        user_id: &str,
        req: SubmitStage1Request,
    ) -> Result<Stage1SubmissionDoc, AppError> {
        let ch = Stage1Repo::find_challenge(db, &req.challenge_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Stage 1 challenge not found".to_string()))?;

        let score = if let Some(correct_idx) = ch.correct_index {
            if req.selected_index == Some(correct_idx) {
                100
            } else {
                0
            }
        } else {
            let word_count = req.answer.split_whitespace().count();
            if word_count >= 10 { 85 } else if word_count >= 4 { 65 } else { 40 }
        };

        let xp_awarded = if score >= 60 {
            let first_solve = Stage1Repo::record_solve_if_first(db, user_id, &ch.id).await?;
            if first_solve {
                let _ = GamificationService::award(
                    db,
                    user_id,
                    ch.xp_reward,
                    ch.coin_reward,
                    &format!("Stage 1 completed: {}", ch.title),
                    Some(ch.id.clone()),
                )
                .await;
                ch.xp_reward
            } else {
                0
            }
        } else {
            0
        };

        let sub = Stage1SubmissionDoc {
            id: format!("s1-{}", Uuid::new_v4()),
            user_id: user_id.to_string(),
            challenge_id: ch.id,
            kind: req.kind.trim().to_string(),
            answer: req.answer.trim().to_string(),
            score,
            xp_awarded,
            created_at: now_utc(),
        };
        Stage1Repo::insert_submission(db, &sub).await?;
        Ok(sub)
    }

    pub async fn list_vocab(db: &Database, user_id: &str) -> Result<Vec<VocabSrsDoc>, AppError> {
        Stage1Repo::list_vocab(db, user_id).await
    }

    pub async fn update_vocab(
        db: &Database,
        user_id: &str,
        req: UpdateVocabRequest,
    ) -> Result<VocabSrsDoc, AppError> {
        let word = req.word.trim().to_lowercase();
        if word.is_empty() {
            return Err(AppError::BadRequest("Word cannot be empty".to_string()));
        }
        let doc_item = VocabSrsDoc {
            id: format!("{user_id}:{word}"),
            user_id: user_id.to_string(),
            word,
            mastery_level: if req.known { 3 } else { 1 },
            updated_at: now_utc(),
        };
        Stage1Repo::upsert_vocab(db, &doc_item).await?;
        Ok(doc_item)
    }
}
