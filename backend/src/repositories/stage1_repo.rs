use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::stage1::{Stage1ChallengeDoc, Stage1SubmissionDoc, VocabSrsDoc};

pub struct Stage1Repo;

impl Stage1Repo {
    fn challenges(db: &Database) -> Collection<Stage1ChallengeDoc> {
        db.collection::<Stage1ChallengeDoc>("stage1_challenges")
    }

    fn submissions(db: &Database) -> Collection<Stage1SubmissionDoc> {
        db.collection::<Stage1SubmissionDoc>("stage1_submissions")
    }

    fn vocab(db: &Database) -> Collection<VocabSrsDoc> {
        db.collection::<VocabSrsDoc>("stage1_vocab")
    }

    pub async fn count_challenges(db: &Database) -> Result<u64, AppError> {
        Ok(Self::challenges(db).count_documents(doc! {}).await?)
    }

    pub async fn insert_challenge(
        db: &Database,
        item: &Stage1ChallengeDoc,
    ) -> Result<(), AppError> {
        Self::challenges(db).insert_one(item).await?;
        Ok(())
    }

    pub async fn find_challenge(
        db: &Database,
        id: &str,
    ) -> Result<Option<Stage1ChallengeDoc>, AppError> {
        Ok(Self::challenges(db).find_one(doc! { "_id": id }).await?)
    }

    pub async fn list_challenges(
        db: &Database,
        kind: Option<&str>,
    ) -> Result<Vec<Stage1ChallengeDoc>, AppError> {
        let filter = match kind {
            Some(k) => doc! { "kind": k },
            None => doc! {},
        };
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::challenges(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_submission(
        db: &Database,
        sub: &Stage1SubmissionDoc,
    ) -> Result<(), AppError> {
        Self::submissions(db).insert_one(sub).await?;
        Ok(())
    }

    pub async fn record_solve_if_first(
        db: &Database,
        user_id: &str,
        challenge_id: &str,
    ) -> Result<bool, AppError> {
        let col = db.collection::<mongodb::bson::Document>("stage1_solves");
        match col
            .insert_one(doc! {
                "_id": format!("{user_id}:{challenge_id}"),
                "user_id": user_id,
                "challenge_id": challenge_id,
                "solved_at": mongodb::bson::DateTime::now(),
            })
            .await
        {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn upsert_vocab(db: &Database, doc_item: &VocabSrsDoc) -> Result<(), AppError> {
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        Self::vocab(db)
            .replace_one(
                doc! { "user_id": &doc_item.user_id, "word": &doc_item.word },
                doc_item,
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn list_vocab(db: &Database, user_id: &str) -> Result<Vec<VocabSrsDoc>, AppError> {
        let mut cursor = Self::vocab(db).find(doc! { "user_id": user_id }).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
