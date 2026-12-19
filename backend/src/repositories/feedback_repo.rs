use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::feedback::{CourseSurveyDoc, PollDoc, PollVoteDoc};

pub struct FeedbackRepo;

impl FeedbackRepo {
    fn polls(db: &Database) -> Collection<PollDoc> {
        db.collection::<PollDoc>("feedback_polls")
    }

    fn votes(db: &Database) -> Collection<PollVoteDoc> {
        db.collection::<PollVoteDoc>("feedback_votes")
    }

    fn surveys(db: &Database) -> Collection<CourseSurveyDoc> {
        db.collection::<CourseSurveyDoc>("course_surveys")
    }

    pub async fn insert_poll(db: &Database, poll: &PollDoc) -> Result<(), AppError> {
        Self::polls(db).insert_one(poll).await?;
        Ok(())
    }

    pub async fn find_poll(db: &Database, poll_id: &str) -> Result<Option<PollDoc>, AppError> {
        Ok(Self::polls(db).find_one(doc! { "_id": poll_id }).await?)
    }

    pub async fn list_polls(db: &Database) -> Result<Vec<PollDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(50)
            .build();
        let mut cursor = Self::polls(db)
            .find(doc! { "active": true })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn record_vote_if_new(db: &Database, vote: &PollVoteDoc) -> Result<bool, AppError> {
        match Self::votes(db).insert_one(vote).await {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn increment_poll_option(
        db: &Database,
        poll_id: &str,
        option_index: usize,
    ) -> Result<Option<PollDoc>, AppError> {
        let mut inc_doc = mongodb::bson::Document::new();
        inc_doc.insert(format!("counts.{option_index}"), 1_i64);
        let updated = Self::polls(db)
            .find_one_and_update(doc! { "_id": poll_id }, doc! { "$inc": inc_doc })
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn insert_survey(db: &Database, survey: &CourseSurveyDoc) -> Result<(), AppError> {
        Self::surveys(db).insert_one(survey).await?;
        Ok(())
    }

    pub async fn list_surveys(
        db: &Database,
        classroom_id: Option<&str>,
    ) -> Result<Vec<CourseSurveyDoc>, AppError> {
        let filter = match classroom_id {
            Some(cid) if !cid.trim().is_empty() => doc! { "classroom_id": cid.trim() },
            _ => doc! {},
        };
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::surveys(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
