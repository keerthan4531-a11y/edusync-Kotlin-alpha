use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, sanitizer::clamp_text, time::now_utc};
use crate::models::feedback::{
    CourseSurveyDoc, CreatePollRequest, PollDoc, PollVoteDoc, SubmitSurveyRequest,
};
use crate::repositories::{classroom_repo::ClassroomRepo, feedback_repo::FeedbackRepo};

pub struct FeedbackService;

impl FeedbackService {
    pub async fn list_polls(db: &Database) -> Result<Vec<PollDoc>, AppError> {
        FeedbackRepo::list_polls(db).await
    }

    pub async fn create_poll(
        db: &Database,
        creator_id: &str,
        req: CreatePollRequest,
    ) -> Result<PollDoc, AppError> {
        let question = clamp_text(&req.question, 240);
        let options: Vec<String> = req
            .options
            .into_iter()
            .map(|o| clamp_text(&o, 120))
            .filter(|o| !o.is_empty())
            .take(10)
            .collect();

        if question.len() < 5 || options.len() < 2 {
            return Err(AppError::BadRequest(
                "Poll requires a question (>=5 chars) and at least 2 options".to_string(),
            ));
        }
        let counts = vec![0_u64; options.len()];
        let poll = PollDoc {
            id: format!("poll-{}", Uuid::new_v4()),
            question,
            options,
            counts,
            created_by: creator_id.to_string(),
            classroom_id: req.classroom_id.filter(|c| !c.trim().is_empty()),
            active: true,
            created_at: now_utc(),
        };
        FeedbackRepo::insert_poll(db, &poll).await?;
        Ok(poll)
    }

    pub async fn vote_poll(
        db: &Database,
        user_id: &str,
        poll_id: &str,
        option_index: usize,
    ) -> Result<PollDoc, AppError> {
        let poll = FeedbackRepo::find_poll(db, poll_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Poll not found".to_string()))?;
        if !poll.active {
            return Err(AppError::BadRequest("Poll is closed".to_string()));
        }
        if option_index >= poll.options.len() {
            return Err(AppError::BadRequest("Invalid option index".to_string()));
        }

        let vote = PollVoteDoc {
            id: format!("pv-{}", Uuid::new_v4()),
            poll_id: poll_id.to_string(),
            user_id: user_id.to_string(),
            option_index,
            created_at: now_utc(),
        };
        let inserted = FeedbackRepo::record_vote_if_new(db, &vote).await?;
        if !inserted {
            return Err(AppError::Conflict("You have already voted in this poll".to_string()));
        }
        FeedbackRepo::increment_poll_option(db, poll_id, option_index)
            .await?
            .ok_or_else(|| AppError::NotFound("Poll not found".to_string()))
    }

    pub async fn submit_survey(
        db: &Database,
        user_id: &str,
        req: SubmitSurveyRequest,
    ) -> Result<CourseSurveyDoc, AppError> {
        let classroom_id = req.classroom_id.trim();
        if classroom_id.is_empty() {
            return Err(AppError::BadRequest("classroom_id is required".to_string()));
        }
        if !(1..=5).contains(&req.rating) {
            return Err(AppError::BadRequest("Rating must be between 1 and 5".to_string()));
        }
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if !cls.student_ids.iter().any(|sid| sid == user_id) && cls.faculty_id != user_id {
            return Err(AppError::Forbidden(
                "You must belong to this classroom to submit feedback".to_string(),
            ));
        }
        let survey = CourseSurveyDoc {
            id: format!("srv-{}", Uuid::new_v4()),
            classroom_id: classroom_id.to_string(),
            user_id: user_id.to_string(),
            rating: req.rating,
            comment: req
                .comment
                .map(|c| clamp_text(&c, 1000))
                .unwrap_or_default(),
            created_at: now_utc(),
        };
        FeedbackRepo::insert_survey(db, &survey).await?;
        Ok(survey)
    }

    pub async fn list_surveys(
        db: &Database,
        classroom_id: Option<&str>,
    ) -> Result<Vec<CourseSurveyDoc>, AppError> {
        FeedbackRepo::list_surveys(db, classroom_id).await
    }
}
