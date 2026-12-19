use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::stage4::{
    AlumniDoc, InterviewSessionDoc, JobApplicationDoc, JobOpeningDoc, ResumeDraftDoc,
};

pub struct Stage4Repo;

impl Stage4Repo {
    fn jobs(db: &Database) -> Collection<JobOpeningDoc> {
        db.collection::<JobOpeningDoc>("stage4_jobs")
    }

    fn applications(db: &Database) -> Collection<JobApplicationDoc> {
        db.collection::<JobApplicationDoc>("stage4_applications")
    }

    fn resumes(db: &Database) -> Collection<ResumeDraftDoc> {
        db.collection::<ResumeDraftDoc>("stage4_resumes")
    }

    fn interviews(db: &Database) -> Collection<InterviewSessionDoc> {
        db.collection::<InterviewSessionDoc>("stage4_interviews")
    }

    fn alumni(db: &Database) -> Collection<AlumniDoc> {
        db.collection::<AlumniDoc>("stage4_alumni")
    }

    pub async fn count_jobs(db: &Database) -> Result<u64, AppError> {
        Ok(Self::jobs(db).count_documents(doc! {}).await?)
    }

    pub async fn insert_job(db: &Database, job: &JobOpeningDoc) -> Result<(), AppError> {
        Self::jobs(db).insert_one(job).await?;
        Ok(())
    }

    pub async fn list_jobs(db: &Database) -> Result<Vec<JobOpeningDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::jobs(db)
            .find(doc! { "active": true })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn find_job(
        db: &Database,
        job_id: &str,
    ) -> Result<Option<JobOpeningDoc>, AppError> {
        Ok(Self::jobs(db)
            .find_one(doc! { "_id": job_id, "active": true })
            .await?)
    }

    pub async fn apply_job_if_new(
        db: &Database,
        app_doc: &JobApplicationDoc,
    ) -> Result<bool, AppError> {
        match Self::applications(db).insert_one(app_doc).await {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn list_applications(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<JobApplicationDoc>, AppError> {
        let mut cursor = Self::applications(db)
            .find(doc! { "user_id": user_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn upsert_resume_is_new(
        db: &Database,
        resume: &ResumeDraftDoc,
    ) -> Result<bool, AppError> {
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        let res = Self::resumes(db)
            .replace_one(doc! { "_id": &resume.id }, resume)
            .with_options(opts)
            .await?;
        Ok(res.upserted_id.is_some())
    }

    pub async fn get_resume(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<ResumeDraftDoc>, AppError> {
        Ok(Self::resumes(db).find_one(doc! { "_id": user_id }).await?)
    }

    pub async fn insert_interview(
        db: &Database,
        session: &InterviewSessionDoc,
    ) -> Result<(), AppError> {
        Self::interviews(db).insert_one(session).await?;
        Ok(())
    }

    pub async fn list_interviews(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<InterviewSessionDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(30)
            .build();
        let mut cursor = Self::interviews(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn count_alumni(db: &Database) -> Result<u64, AppError> {
        Ok(Self::alumni(db).count_documents(doc! {}).await?)
    }

    pub async fn insert_alumni(db: &Database, a: &AlumniDoc) -> Result<(), AppError> {
        Self::alumni(db).insert_one(a).await?;
        Ok(())
    }

    pub async fn list_alumni(db: &Database) -> Result<Vec<AlumniDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::alumni(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
