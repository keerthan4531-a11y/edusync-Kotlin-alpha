use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage4::{
    AlumniDoc, InterviewSessionDoc, JobApplicationDoc, JobOpeningDoc, ResumeDraftDoc,
    SaveResumeRequest, SubmitInterviewRequest,
};
use crate::repositories::stage4_repo::Stage4Repo;
use crate::services::gamification_service::GamificationService;

pub struct Stage4Service;

impl Stage4Service {
    pub async fn list_jobs(db: &Database) -> Result<Vec<JobOpeningDoc>, AppError> {
        Stage4Repo::list_jobs(db).await
    }

    pub async fn apply_job(
        db: &Database,
        user_id: &str,
        job_id: &str,
    ) -> Result<JobApplicationDoc, AppError> {
        let _job = Stage4Repo::find_job(db, job_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Active job opening not found".to_string()))?;

        let app_doc = JobApplicationDoc {
            id: format!("ja-{}", Uuid::new_v4()),
            job_id: job_id.to_string(),
            user_id: user_id.to_string(),
            status: "APPLIED".to_string(),
            applied_at: now_utc(),
        };
        let inserted = Stage4Repo::apply_job_if_new(db, &app_doc).await?;
        if !inserted {
            return Err(AppError::Conflict("Already applied to this job".to_string()));
        }

        let _ = GamificationService::award(
            db,
            user_id,
            40,
            20,
            &format!("Applied to job {job_id}"),
            Some(job_id.to_string()),
        )
        .await;

        Ok(app_doc)
    }

    pub async fn list_applications(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<JobApplicationDoc>, AppError> {
        Stage4Repo::list_applications(db, user_id).await
    }

    pub async fn get_resume(
        db: &Database,
        user_id: &str,
    ) -> Result<Option<ResumeDraftDoc>, AppError> {
        Stage4Repo::get_resume(db, user_id).await
    }

    pub async fn save_resume(
        db: &Database,
        user_id: &str,
        req: SaveResumeRequest,
    ) -> Result<ResumeDraftDoc, AppError> {
        let mut score = 40_i64;
        if req.headline.trim().len() >= 10 {
            score += 15;
        }
        if req.skills.len() >= 3 {
            score += 20;
        }
        if req.projects_summary.trim().len() >= 30 {
            score += 15;
        }
        if req.education.trim().len() >= 5 {
            score += 10;
        }

        let draft = ResumeDraftDoc {
            id: user_id.to_string(),
            full_name: req.full_name.trim().to_string(),
            headline: req.headline.trim().to_string(),
            skills: req.skills,
            projects_summary: req.projects_summary.trim().to_string(),
            education: req.education.trim().to_string(),
            ats_score: score.min(100),
            updated_at: now_utc(),
        };
        // Only award resume XP/coins once on initial draft creation (prevents infinite XP farming)
        let is_first_resume = Stage4Repo::upsert_resume_is_new(db, &draft).await?;

        if is_first_resume {
            let _ = GamificationService::award(
                db,
                user_id,
                30,
                15,
                "Created Stage 4 resume draft",
                Some(format!("resume:{user_id}")),
            )
            .await;
        }

        Ok(draft)
    }

    pub async fn list_interviews(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<InterviewSessionDoc>, AppError> {
        Stage4Repo::list_interviews(db, user_id).await
    }

    pub async fn submit_interview(
        db: &Database,
        user_id: &str,
        req: SubmitInterviewRequest,
    ) -> Result<InterviewSessionDoc, AppError> {
        let words = req.answer.split_whitespace().count();
        let score = if words >= 35 { 90 } else if words >= 15 { 75 } else { 55 };

        let session = InterviewSessionDoc {
            id: format!("iv-{}", Uuid::new_v4()),
            user_id: user_id.to_string(),
            role_target: req.role_target.trim().to_string(),
            question: req.question.trim().to_string(),
            answer: req.answer.trim().to_string(),
            score,
            created_at: now_utc(),
        };
        Stage4Repo::insert_interview(db, &session).await?;
        Ok(session)
    }

    pub async fn list_alumni(db: &Database) -> Result<Vec<AlumniDoc>, AppError> {
        Stage4Repo::list_alumni(db).await
    }
}
