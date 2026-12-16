use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::classroom::{
    AnnouncementDoc, AssignmentDoc, ClassroomDoc, ClassroomDto, ClassroomInviteDoc,
    CreateAnnouncementRequest, CreateAssignmentRequest, CreateClassroomRequest,
    GradeSubmissionRequest, SubmissionDoc, SubmitAssignmentRequest,
};
use crate::repositories::{
    assignment_repo::AssignmentRepo, classroom_repo::ClassroomRepo, user_repo::UserRepo,
};
use crate::services::gamification_service::GamificationService;
use crate::ws::hub::{WsEvent, WsHub};

pub struct ClassroomService;

impl ClassroomService {
    pub async fn create_classroom(
        db: &Database,
        faculty_id: &str,
        req: CreateClassroomRequest,
    ) -> Result<ClassroomDto, AppError> {
        let name = req.name.trim();
        let subject = req.subject.trim();
        if name.len() < 3 || subject.len() < 2 {
            return Err(AppError::BadRequest(
                "Classroom name and subject are required".to_string(),
            ));
        }

        let faculty = UserRepo::find_by_id(db, faculty_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Faculty not found".to_string()))?;

        let raw_code = Uuid::new_v4().to_string().replace('-', "");
        let code = raw_code[..6].to_uppercase();

        let cls = ClassroomDoc {
            id: format!("cls-{}", Uuid::new_v4()),
            name: name.to_string(),
            code,
            subject: subject.to_string(),
            description: req.description.unwrap_or_default().trim().to_string(),
            faculty_id: faculty.id,
            faculty_name: faculty.name,
            faculty_email: faculty.email,
            student_ids: Vec::new(),
            created_at: now_utc(),
        };

        ClassroomRepo::insert_classroom(db, &cls).await?;
        Ok(ClassroomDto::from(cls))
    }

    pub async fn list_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<ClassroomDto>, AppError> {
        let list = ClassroomRepo::list_for_student(db, student_id).await?;
        Ok(list.into_iter().map(ClassroomDto::from).collect())
    }

    pub async fn list_for_faculty(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<ClassroomDto>, AppError> {
        let list = ClassroomRepo::list_for_faculty(db, faculty_id).await?;
        Ok(list.into_iter().map(ClassroomDto::from).collect())
    }

    pub async fn join_by_code(
        db: &Database,
        student_id: &str,
        code: &str,
    ) -> Result<ClassroomDto, AppError> {
        let clean = code.trim().to_uppercase();
        if clean.len() < 4 {
            return Err(AppError::BadRequest("Invalid classroom code".to_string()));
        }
        let cls = ClassroomRepo::find_by_code(db, &clean)
            .await?
            .ok_or_else(|| AppError::NotFound(format!("Classroom '{clean}' not found")))?;

        ClassroomRepo::enroll_student(db, &cls.id, student_id).await?;
        let updated = ClassroomRepo::find_by_id(db, &cls.id)
            .await?
            .unwrap_or(cls);
        Ok(ClassroomDto::from(updated))
    }

    pub async fn list_invites(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<ClassroomInviteDoc>, AppError> {
        ClassroomRepo::list_invites_for_student(db, student_id).await
    }

    pub async fn respond_invite(
        db: &Database,
        student_id: &str,
        invite_id: &str,
        accept: bool,
    ) -> Result<(), AppError> {
        let inv = ClassroomRepo::take_invite(db, invite_id, student_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Invite not found".to_string()))?;
        if accept {
            ClassroomRepo::enroll_student(db, &inv.classroom_id, student_id).await?;
        }
        Ok(())
    }

    pub async fn post_announcement(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        classroom_id: &str,
        req: CreateAnnouncementRequest,
    ) -> Result<AnnouncementDoc, AppError> {
        let msg = req.message.trim();
        if msg.is_empty() {
            return Err(AppError::BadRequest("Announcement cannot be empty".to_string()));
        }
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can post announcements".to_string(),
            ));
        }

        let ann = AnnouncementDoc {
            id: format!("ann-{}", Uuid::new_v4()),
            classroom_id: classroom_id.to_string(),
            author_id: faculty_id.to_string(),
            author_name: cls.faculty_name,
            message: msg.to_string(),
            created_at: now_utc(),
        };
        ClassroomRepo::insert_announcement(db, &ann).await?;

        for stu_id in &cls.student_ids {
            ws_hub
                .send_to_user(
                    stu_id,
                    WsEvent {
                        event_type: "ANNOUNCEMENT_NEW".to_string(),
                        payload: serde_json::json!({
                            "classroom_id": classroom_id,
                            "message": ann.message
                        }),
                    },
                )
                .await;
        }
        Ok(ann)
    }

    pub async fn list_announcements_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<AnnouncementDoc>, AppError> {
        let classes = ClassroomRepo::list_for_student(db, student_id).await?;
        let ids: Vec<String> = classes.into_iter().map(|c| c.id).collect();
        ClassroomRepo::list_announcements(db, &ids).await
    }

    pub async fn create_assignment(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
        req: CreateAssignmentRequest,
    ) -> Result<AssignmentDoc, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can create assignments".to_string(),
            ));
        }

        let asg = AssignmentDoc {
            id: format!("asg-{}", Uuid::new_v4()),
            classroom_id: classroom_id.to_string(),
            title: req.title.trim().to_string(),
            description: req.description.trim().to_string(),
            due_date: req.due_date.trim().to_string(),
            xp_reward: req.xp_reward.unwrap_or(75).clamp(10, 500),
            coin_reward: req.coin_reward.unwrap_or(40).clamp(5, 300),
            max_points: req.max_points.unwrap_or(100).clamp(10, 500),
            created_by: faculty_id.to_string(),
            created_at: now_utc(),
        };
        AssignmentRepo::insert_assignment(db, &asg).await?;
        Ok(asg)
    }

    pub async fn list_assignments_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<AssignmentDoc>, AppError> {
        let classes = ClassroomRepo::list_for_student(db, student_id).await?;
        let ids: Vec<String> = classes.into_iter().map(|c| c.id).collect();
        AssignmentRepo::list_for_classrooms(db, &ids).await
    }

    pub async fn submit_assignment(
        db: &Database,
        student_id: &str,
        assignment_id: &str,
        req: SubmitAssignmentRequest,
    ) -> Result<SubmissionDoc, AppError> {
        let content = req.content.trim();
        if content.is_empty() {
            return Err(AppError::BadRequest("Submission content cannot be empty".to_string()));
        }
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let student = UserRepo::find_by_id(db, student_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Student not found".to_string()))?;

        let sub = SubmissionDoc {
            id: format!("sub-{}", Uuid::new_v4()),
            assignment_id: asg.id,
            classroom_id: asg.classroom_id,
            student_id: student.id,
            student_name: student.name,
            content: content.to_string(),
            status: "SUBMITTED".to_string(),
            score: None,
            feedback: String::new(),
            submitted_at: now_utc(),
        };
        AssignmentRepo::upsert_submission(db, &sub).await?;
        Ok(sub)
    }

    pub async fn grade_submission(
        db: &Database,
        ws_hub: &WsHub,
        submission_id: &str,
        req: GradeSubmissionRequest,
    ) -> Result<SubmissionDoc, AppError> {
        let graded = AssignmentRepo::grade_submission(
            db,
            submission_id,
            req.score.clamp(0, 500),
            req.feedback.trim(),
        )
        .await?
        .ok_or_else(|| AppError::NotFound("Submission not found".to_string()))?;

        if let Ok(Some(asg)) = AssignmentRepo::find_assignment(db, &graded.assignment_id).await {
            let _ = GamificationService::award(
                db,
                &graded.student_id,
                asg.xp_reward,
                asg.coin_reward,
                &format!("Assignment graded: {}", asg.title),
                Some(graded.id.clone()),
            )
            .await;
        }

        ws_hub
            .send_to_user(
                &graded.student_id,
                WsEvent {
                    event_type: "ASSIGNMENT_GRADED".to_string(),
                    payload: serde_json::json!({
                        "assignment_id": graded.assignment_id,
                        "score": graded.score
                    }),
                },
            )
            .await;

        Ok(graded)
    }
}
