use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::stage2::{CodeRunHistoryDoc, CodeSolveDoc, CodingChallengeDoc};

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
}
