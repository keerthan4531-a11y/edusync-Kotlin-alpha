use std::collections::HashSet;

use mongodb::Database;
use serde::{Deserialize, Serialize};

use crate::core::error::AppError;
use crate::models::classroom::SubmissionDoc;
use crate::repositories::{assignment_repo::AssignmentRepo, classroom_repo::ClassroomRepo};
use crate::services::gamification_service::GamificationService;
use crate::services::notif_service::{DispatchRequest, NotifService, NotificationActor};

#[derive(Debug, Deserialize)]
pub struct BulkGradeItem {
    pub submission_id: String,
    pub score: i64,
    pub feedback: String,
}

#[derive(Debug, Deserialize)]
pub struct BulkGradeRequest {
    pub items: Vec<BulkGradeItem>,
}

#[derive(Debug, Serialize)]
pub struct BulkGradeResult {
    pub graded_count: usize,
    pub skipped_count: usize,
}

#[derive(Debug, Serialize)]
pub struct AssignmentGradingStats {
    pub assignment_id: String,
    pub title: String,
    pub max_points: i64,
    pub total_submissions: usize,
    pub graded_count: usize,
    pub pending_count: usize,
    pub average_score: f64,
    pub min_score: Option<i64>,
    pub max_score: Option<i64>,
}

#[derive(Debug, Serialize)]
pub struct SimilarityPair {
    pub submission_a_id: String,
    pub student_a_name: String,
    pub submission_b_id: String,
    pub student_b_name: String,
    pub similarity_percent: f64,
}

pub struct GradingService;

impl GradingService {
    pub async fn ungraded_queue(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        let classes = ClassroomRepo::list_for_faculty(db, faculty_id).await?;
        let ids: Vec<String> = classes.into_iter().map(|c| c.id).collect();
        AssignmentRepo::list_ungraded_for_classrooms(db, &ids).await
    }

    pub async fn bulk_grade(
        db: &Database,
        faculty_id: &str,
        req: BulkGradeRequest,
    ) -> Result<BulkGradeResult, AppError> {
        if req.items.is_empty() || req.items.len() > 100 {
            return Err(AppError::BadRequest(
                "Provide between 1 and 100 submissions to grade".to_string(),
            ));
        }

        let mut graded_count = 0usize;
        let mut skipped_count = 0usize;

        for item in req.items {
            if item.score < 0 {
                skipped_count += 1;
                continue;
            }
            let Some(existing) = AssignmentRepo::find_submission(db, &item.submission_id).await?
            else {
                skipped_count += 1;
                continue;
            };
            let Some(cls) = ClassroomRepo::find_by_id(db, &existing.classroom_id).await? else {
                skipped_count += 1;
                continue;
            };
            if cls.faculty_id != faculty_id {
                return Err(AppError::Forbidden(
                    "You do not own the classroom for one or more submissions".to_string(),
                ));
            }
            let was_ungraded = existing.status != "GRADED";
            let asg_opt = AssignmentRepo::find_assignment(db, &existing.assignment_id).await?;
            let max_pts = asg_opt.as_ref().map(|a| a.max_points).unwrap_or(100);
            let clamped_score = item.score.clamp(0, max_pts);
            let updated = AssignmentRepo::grade_submission(
                db,
                &item.submission_id,
                clamped_score,
                item.feedback.trim(),
            )
            .await?;

            if let Some(sub) = updated {
                graded_count += 1;
                let asg_title = asg_opt
                    .as_ref()
                    .map(|a| a.title.clone())
                    .unwrap_or_else(|| "Assignment".to_string());
                if was_ungraded {
                    if let Some(asg) = asg_opt {
                        let _ = GamificationService::award(
                            db,
                            &sub.student_id,
                            asg.xp_reward,
                            asg.coin_reward,
                            &format!("Graded assignment: {}", asg.title),
                            Some(sub.id.clone()),
                        )
                        .await;
                    }
                }
                // ASSIGNMENT_GRADED is explicitly routed as IN-APP ONLY (email_required = false)
                NotifService::dispatch_notification(
                    db,
                    None,
                    DispatchRequest {
                        recipient_ids: vec![sub.student_id.clone()],
                        exclude_user_id: None,
                        event_type: "ASSIGNMENT_GRADED".to_string(),
                        title: format!("Assignment Graded: {asg_title}"),
                        body: format!("You scored {clamped_score}/{max_pts} in {}.", cls.name),
                        target_type: "GRADE".to_string(),
                        target_id: sub.assignment_id.clone(),
                        actor: Some(NotificationActor {
                            id: Some(cls.faculty_id.clone()),
                            name: Some(cls.faculty_name.clone()),
                            avatar_url: None,
                        }),
                        domain_event: "ASSIGNMENT_GRADED".to_string(),
                        ws_payload: serde_json::json!({
                            "classroom_id": cls.id,
                            "assignment_id": sub.assignment_id,
                            "score": clamped_score
                        }),
                        email_context: None,
                    },
                )
                .await;
            } else {
                skipped_count += 1;
            }
        }

        Ok(BulkGradeResult {
            graded_count,
            skipped_count,
        })
    }

    pub async fn assignment_stats(
        db: &Database,
        faculty_id: &str,
        assignment_id: &str,
    ) -> Result<AssignmentGradingStats, AppError> {
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }

        let subs = AssignmentRepo::list_submissions_for_assignment(db, assignment_id).await?;
        let total_submissions = subs.len();
        let scores: Vec<i64> = subs.iter().filter_map(|s| s.score).collect();
        let graded_count = scores.len();
        let pending_count = total_submissions.saturating_sub(graded_count);
        let average_score = if scores.is_empty() {
            0.0
        } else {
            (scores.iter().sum::<i64>() as f64) / (scores.len() as f64)
        };

        Ok(AssignmentGradingStats {
            assignment_id: asg.id,
            title: asg.title,
            max_points: asg.max_points,
            total_submissions,
            graded_count,
            pending_count,
            average_score: (average_score * 100.0).round() / 100.0,
            min_score: scores.iter().copied().min(),
            max_score: scores.iter().copied().max(),
        })
    }

    pub async fn check_similarity(
        db: &Database,
        faculty_id: &str,
        assignment_id: &str,
    ) -> Result<Vec<SimilarityPair>, AppError> {
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }

        let subs = AssignmentRepo::list_submissions_for_assignment(db, assignment_id).await?;
        let tokenized: Vec<(&SubmissionDoc, HashSet<String>)> = subs
            .iter()
            .map(|s| {
                let tokens: HashSet<String> = s
                    .content
                    .split(|c: char| !c.is_alphanumeric())
                    .filter(|w| w.len() >= 3)
                    .map(|w| w.to_lowercase())
                    .collect();
                (s, tokens)
            })
            .collect();

        let mut flagged = Vec::new();
        for i in 0..tokenized.len() {
            for j in (i + 1)..tokenized.len() {
                let (a, ta) = &tokenized[i];
                let (b, tb) = &tokenized[j];
                if ta.is_empty() || tb.is_empty() {
                    continue;
                }
                let inter = ta.intersection(tb).count() as f64;
                let union = ta.union(tb).count() as f64;
                let sim = if union > 0.0 { (inter / union) * 100.0 } else { 0.0 };
                if sim >= 45.0 {
                    flagged.push(SimilarityPair {
                        submission_a_id: a.id.clone(),
                        student_a_name: a.student_name.clone(),
                        submission_b_id: b.id.clone(),
                        student_b_name: b.student_name.clone(),
                        similarity_percent: (sim * 10.0).round() / 10.0,
                    });
                }
            }
        }
        flagged.sort_by(|a, b| {
            b.similarity_percent
                .partial_cmp(&a.similarity_percent)
                .unwrap_or(std::cmp::Ordering::Equal)
        });
        Ok(flagged)
    }
}
