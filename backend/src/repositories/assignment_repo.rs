use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::classroom::{AssignmentDoc, SubmissionDoc};

pub struct AssignmentRepo;

impl AssignmentRepo {
    fn assignments(db: &Database) -> Collection<AssignmentDoc> {
        db.collection::<AssignmentDoc>("assignments")
    }

    fn submissions(db: &Database) -> Collection<SubmissionDoc> {
        db.collection::<SubmissionDoc>("submissions")
    }

    pub async fn insert_assignment(db: &Database, asg: &AssignmentDoc) -> Result<(), AppError> {
        Self::assignments(db).insert_one(asg).await?;
        Ok(())
    }

    pub async fn find_assignment(
        db: &Database,
        assignment_id: &str,
    ) -> Result<Option<AssignmentDoc>, AppError> {
        let asg = Self::assignments(db)
            .find_one(doc! { "_id": assignment_id })
            .await?;
        Ok(asg)
    }

    pub async fn list_for_classrooms(
        db: &Database,
        classroom_ids: &[String],
    ) -> Result<Vec<AssignmentDoc>, AppError> {
        if classroom_ids.is_empty() {
            return Ok(Vec::new());
        }
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::assignments(db)
            .find(doc! { "classroom_id": { "$in": classroom_ids } })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn upsert_submission(db: &Database, sub: &SubmissionDoc) -> Result<(), AppError> {
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        Self::submissions(db)
            .replace_one(
                doc! { "assignment_id": &sub.assignment_id, "student_id": &sub.student_id },
                sub,
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn list_submissions_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        let mut cursor = Self::submissions(db)
            .find(doc! { "student_id": student_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn list_submissions_for_assignment(
        db: &Database,
        assignment_id: &str,
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        let mut cursor = Self::submissions(db)
            .find(doc! { "assignment_id": assignment_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn grade_submission(
        db: &Database,
        submission_id: &str,
        score: i64,
        feedback: &str,
    ) -> Result<Option<SubmissionDoc>, AppError> {
        let updated = Self::submissions(db)
            .find_one_and_update(
                doc! { "_id": submission_id },
                doc! { "$set": { "score": score, "feedback": feedback, "status": "GRADED" } },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn find_submission(
        db: &Database,
        submission_id: &str,
    ) -> Result<Option<SubmissionDoc>, AppError> {
        let sub = Self::submissions(db)
            .find_one(doc! { "_id": submission_id })
            .await?;
        Ok(sub)
    }

    pub async fn list_ungraded_for_classrooms(
        db: &Database,
        classroom_ids: &[String],
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        if classroom_ids.is_empty() {
            return Ok(Vec::new());
        }
        let opts = FindOptions::builder()
            .sort(doc! { "submitted_at": 1 })
            .limit(100)
            .build();
        let mut cursor = Self::submissions(db)
            .find(doc! {
                "classroom_id": { "$in": classroom_ids },
                "status": { "$ne": "GRADED" }
            })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
