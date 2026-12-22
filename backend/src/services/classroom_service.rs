use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::classroom::{
    AnnouncementDoc, AssignmentDoc, ClassroomDoc, ClassroomDto, ClassroomInviteDoc,
    ClassroomMaterialDoc, ClassroomMessageDoc, ClassroomStudentDto, CreateAnnouncementRequest,
    CreateAssignmentRequest, CreateClassroomRequest, CreateMaterialRequest, GradeSubmissionRequest,
    InviteStudentRequest, SendClassroomMessageRequest, SubmissionDoc, SubmitAssignmentRequest,
};
use crate::repositories::{
    assignment_repo::AssignmentRepo, classroom_repo::ClassroomRepo, user_repo::UserRepo,
};
use crate::services::classroom_mgmt_service::ClassroomMgmtService;
use crate::services::classroom_social_service::{ClassroomEventNotice, ClassroomSocialService};
use crate::services::gamification_service::GamificationService;
use crate::services::notif_service::NotifService;
use crate::ws::hub::WsHub;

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

        let mut created_cls = None;
        for _ in 0..5 {
            let raw_code = Uuid::new_v4().to_string().replace('-', "");
            let code = raw_code[..6].to_uppercase();

            let cls = ClassroomDoc {
                id: format!("cls-{}", Uuid::new_v4()),
                name: name.to_string(),
                code,
                subject: subject.to_string(),
                department: req
                    .department
                    .clone()
                    .filter(|d| !d.trim().is_empty())
                    .unwrap_or_else(|| subject.to_string())
                    .trim()
                    .to_string(),
                semester: req
                    .semester
                    .clone()
                    .unwrap_or_default()
                    .trim()
                    .to_string(),
                archived: false,
                description: req.description.clone().unwrap_or_default().trim().to_string(),
                faculty_id: faculty.id.clone(),
                faculty_name: faculty.name.clone(),
                faculty_email: faculty.email.clone(),
                student_ids: Vec::new(),
                created_at: now_utc(),
            };

            match ClassroomRepo::insert_classroom(db, &cls).await {
                Ok(()) => {
                    created_cls = Some(cls);
                    break;
                }
                Err(AppError::Database(err)) if err.to_string().contains("E11000") => continue,
                Err(err) => return Err(err),
            }
        }
        let cls = created_cls.ok_or_else(|| {
            AppError::Internal("Could not generate a unique classroom code".to_string())
        })?;
        Ok(ClassroomDto::from(cls))
    }

    pub async fn list_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<ClassroomDto>, AppError> {
        let list = ClassroomRepo::list_for_student(db, student_id).await?;
        let mut out = Vec::with_capacity(list.len());
        for cls in list {
            if !cls.archived {
                out.push(ClassroomMgmtService::enrich_dto(db, cls, Some(student_id)).await);
            }
        }
        Ok(out)
    }

    pub async fn list_for_faculty(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<ClassroomDto>, AppError> {
        let list = ClassroomRepo::list_for_faculty(db, faculty_id).await?;
        let mut out = Vec::with_capacity(list.len());
        for cls in list {
            out.push(ClassroomMgmtService::enrich_dto(db, cls, None).await);
        }
        Ok(out)
    }

    pub async fn join_by_code(
        db: &Database,
        ws_hub: &WsHub,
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
        if let Ok(Some(student)) = UserRepo::find_by_id(db, student_id).await {
            ClassroomSocialService::notify_event(
                db,
                ws_hub,
                ClassroomEventNotice {
                    sender_id: &student.id,
                    sender_name: &student.name,
                    sender_email: &student.email,
                    recipient_id: &cls.faculty_id,
                    recipient_name: &cls.faculty_name,
                    recipient_email: &cls.faculty_email,
                    notif_title: format!("Student Joined: {}", cls.name),
                    notif_message: format!(
                        "{} ({}) joined your classroom ({})",
                        student.name, student.email, cls.code
                    ),
                    mail_subject: format!("Student Joined {}", cls.name),
                    mail_body: format!(
                        "{} ({}) has joined your classroom {} (Code: {}).",
                        student.name, student.email, cls.name, cls.code
                    ),
                    domain_event: "CLASSROOM_JOINED",
                    ws_payload: serde_json::json!({ "classroom_id": cls.id }),
                },
            )
            .await;
        }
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
        ws_hub: &WsHub,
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
        if let (Ok(Some(cls)), Ok(Some(student))) = (
            ClassroomRepo::find_by_id(db, &inv.classroom_id).await,
            UserRepo::find_by_id(db, student_id).await,
        ) {
            let status_word = if accept { "accepted" } else { "declined" };
            ClassroomSocialService::notify_event(
                db,
                ws_hub,
                ClassroomEventNotice {
                    sender_id: &student.id,
                    sender_name: &student.name,
                    sender_email: &student.email,
                    recipient_id: &cls.faculty_id,
                    recipient_name: &cls.faculty_name,
                    recipient_email: &cls.faculty_email,
                    notif_title: format!("Invite {}: {}", status_word, cls.name),
                    notif_message: format!("{} {} your classroom invite.", student.name, status_word),
                    mail_subject: format!("Classroom Invite {}: {}", status_word, cls.name),
                    mail_body: format!(
                        "{} ({}) {} your invitation to join {}.",
                        student.name, student.email, status_word, cls.name
                    ),
                    domain_event: "CLASSROOM_JOINED",
                    ws_payload: serde_json::json!({ "classroom_id": cls.id }),
                },
            )
            .await;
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
        ClassroomSocialService::post_announcement(db, ws_hub, faculty_id, classroom_id, req).await
    }

    pub async fn list_announcements_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<AnnouncementDoc>, AppError> {
        ClassroomSocialService::list_announcements_for_student(db, student_id).await
    }

    pub async fn list_announcements_for_faculty(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<AnnouncementDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can view announcements".to_string(),
            ));
        }
        ClassroomRepo::list_announcements(db, &[classroom_id.to_string()]).await
    }

    pub async fn list_assignments_for_faculty(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<AssignmentDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can view assignments".to_string(),
            ));
        }
        AssignmentRepo::list_for_classrooms(db, &[classroom_id.to_string()]).await
    }

    pub async fn create_assignment(
        db: &Database,
        ws_hub: &WsHub,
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

        NotifService::notify_many(
            db,
            ws_hub,
            &cls.student_ids,
            Some(faculty_id),
            format!("New Classwork: {}", asg.title),
            format!("{} posted an assignment in {} (Due: {}).", cls.faculty_name, cls.name, asg.due_date),
            "CLASSROOM",
            "ASSIGNMENT_NEW",
            serde_json::json!({ "classroom_id": classroom_id, "assignment_id": asg.id }),
        )
        .await;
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
        ws_hub: &WsHub,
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
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if !cls.student_ids.iter().any(|sid| sid == student_id) {
            return Err(AppError::Forbidden(
                "You must be enrolled in this classroom to submit".to_string(),
            ));
        }
        let student = UserRepo::find_by_id(db, student_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Student not found".to_string()))?;

        let sub = SubmissionDoc {
            id: format!("sub-{}", Uuid::new_v4()),
            assignment_id: asg.id,
            classroom_id: asg.classroom_id,
            student_id: student.id,
            student_name: student.name.clone(),
            content: content.to_string(),
            status: "SUBMITTED".to_string(),
            score: None,
            feedback: String::new(),
            submitted_at: now_utc(),
        };
        AssignmentRepo::upsert_submission(db, &sub).await?;

        NotifService::notify_user(
            db,
            ws_hub,
            &cls.faculty_id,
            format!("New Submission: {}", asg.title),
            format!("{} submitted classwork in {}.", student.name, cls.name),
            "CLASSROOM",
            "SUBMISSION_NEW",
            serde_json::json!({
                "classroom_id": cls.id,
                "assignment_id": sub.assignment_id,
                "submission_id": sub.id
            }),
        )
        .await;
        Ok(sub)
    }

    pub async fn list_submissions_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        AssignmentRepo::list_submissions_for_student(db, student_id).await
    }

    pub async fn list_submissions_for_assignment(
        db: &Database,
        faculty_id: &str,
        assignment_id: &str,
    ) -> Result<Vec<SubmissionDoc>, AppError> {
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can view submissions".to_string(),
            ));
        }
        AssignmentRepo::list_submissions_for_assignment(db, assignment_id).await
    }

    pub async fn list_students(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomStudentDto>, AppError> {
        ClassroomSocialService::list_students(db, faculty_id, classroom_id).await
    }

    pub async fn invite_student(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        classroom_id: &str,
        req: InviteStudentRequest,
    ) -> Result<ClassroomInviteDoc, AppError> {
        ClassroomSocialService::invite_student(db, ws_hub, faculty_id, classroom_id, req).await
    }

    pub async fn list_messages(
        db: &Database,
        user_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMessageDoc>, AppError> {
        ClassroomSocialService::list_messages(db, user_id, classroom_id).await
    }

    pub async fn send_message(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        classroom_id: &str,
        req: SendClassroomMessageRequest,
    ) -> Result<ClassroomMessageDoc, AppError> {
        ClassroomSocialService::send_message(db, ws_hub, user_id, classroom_id, req).await
    }

    pub async fn remove_student(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        classroom_id: &str,
        student_id: &str,
    ) -> Result<(), AppError> {
        ClassroomSocialService::remove_student(db, ws_hub, faculty_id, classroom_id, student_id)
            .await
    }

    pub async fn list_materials(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMaterialDoc>, AppError> {
        ClassroomSocialService::list_materials(db, faculty_id, classroom_id).await
    }

    pub async fn add_material(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        classroom_id: &str,
        req: CreateMaterialRequest,
    ) -> Result<ClassroomMaterialDoc, AppError> {
        ClassroomSocialService::add_material(db, ws_hub, faculty_id, classroom_id, req).await
    }

    pub async fn grade_submission(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        submission_id: &str,
        req: GradeSubmissionRequest,
    ) -> Result<SubmissionDoc, AppError> {
        let existing = AssignmentRepo::find_submission(db, submission_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Submission not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &existing.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can grade this submission".to_string(),
            ));
        }
        if !(0..=100).contains(&req.score) {
            return Err(AppError::BadRequest(
                "Grade must be between 0 and 100".to_string(),
            ));
        }
        let asg_opt = AssignmentRepo::find_assignment(db, &existing.assignment_id).await?;
        let max_pts = 100;
        let was_graded = existing.status == "GRADED";

        let graded = AssignmentRepo::grade_submission(
            db,
            submission_id,
            req.score,
            req.feedback.trim(),
        )
        .await?
        .ok_or_else(|| AppError::NotFound("Submission not found".to_string()))?;

        let asg_title = asg_opt
            .as_ref()
            .map(|a| a.title.clone())
            .unwrap_or_else(|| "Assignment".to_string());
        // Award XP/coins only on the first grade transition (prevents re-grade XP farming)
        if !was_graded {
            if let Some(asg) = asg_opt {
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
        }

        let score_val = graded.score.unwrap_or(0);
        NotifService::notify_user(
            db,
            ws_hub,
            &graded.student_id,
            format!("Assignment Graded: {asg_title}"),
            format!("You scored {score_val}/{max_pts} in {}.", cls.name),
            "CLASSROOM",
            "ASSIGNMENT_GRADED",
            serde_json::json!({
                "classroom_id": cls.id,
                "assignment_id": graded.assignment_id,
                "score": graded.score
            }),
        )
        .await;

        Ok(graded)
    }
}
