use mongodb::Database;
use uuid::Uuid;

use crate::config::constants::level_for_xp;
use crate::core::{error::AppError, time::now_utc};
use crate::models::classroom::{
    AnnouncementDoc, AssignmentDoc, ClassroomDoc, ClassroomDto, ClassroomInviteDoc,
    ClassroomMaterialDoc, ClassroomMessageDoc, ClassroomStudentDto, CreateAnnouncementRequest,
    CreateAssignmentRequest, CreateClassroomRequest, CreateMaterialRequest, GradeSubmissionRequest,
    InviteStudentRequest, SendClassroomMessageRequest, SubmissionDoc, SubmitAssignmentRequest,
};
use crate::models::mail_notif::{MailDoc, NotificationDoc};
use crate::repositories::{
    assignment_repo::AssignmentRepo, classroom_repo::ClassroomRepo, mail_repo::MailRepo,
    notif_repo::NotifRepo, user_repo::UserRepo,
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

        let mut created_cls = None;
        for _ in 0..5 {
            let raw_code = Uuid::new_v4().to_string().replace('-', "");
            let code = raw_code[..6].to_uppercase();

            let cls = ClassroomDoc {
                id: format!("cls-{}", Uuid::new_v4()),
                name: name.to_string(),
                code,
                subject: subject.to_string(),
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
            let now = now_utc();
            let _ = NotifRepo::insert(
                db,
                &NotificationDoc {
                    id: format!("n-{}", Uuid::new_v4()),
                    user_id: cls.faculty_id.clone(),
                    title: format!("Student Joined: {}", cls.name),
                    body: format!("{} ({}) joined your classroom ({})", student.name, student.email, cls.code),
                    category: "classroom".to_string(),
                    is_read: false,
                    created_at: now,
                },
            )
            .await;
            let _ = MailRepo::insert(
                db,
                &MailDoc {
                    id: format!("m-{}", Uuid::new_v4()),
                    sender_id: student.id.clone(),
                    sender_name: student.name.clone(),
                    sender_email: student.email.clone(),
                    recipient_id: cls.faculty_id.clone(),
                    recipient_name: cls.faculty_name.clone(),
                    recipient_email: cls.faculty_email.clone(),
                    subject: format!("Student Joined {}", cls.name),
                    body: format!(
                        "{} ({}) has joined your classroom {} (Code: {}).",
                        student.name, student.email, cls.name, cls.code
                    ),
                    encrypted: false,
                    iv: None,
                    sender_pub_key: None,
                    read_by_recipient: false,
                    starred_by: Vec::new(),
                    trashed_by: Vec::new(),
                    created_at: now,
                },
            )
            .await;
            ws_hub
                .send_to_user(
                    &cls.faculty_id,
                    WsEvent {
                        event_type: "MAIL_NEW".to_string(),
                        payload: serde_json::json!({ "classroom_id": cls.id }),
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
            let now = now_utc();
            let _ = NotifRepo::insert(
                db,
                &NotificationDoc {
                    id: format!("n-{}", Uuid::new_v4()),
                    user_id: cls.faculty_id.clone(),
                    title: format!("Invite {}: {}", status_word, cls.name),
                    body: format!("{} {} your classroom invite.", student.name, status_word),
                    category: "classroom".to_string(),
                    is_read: false,
                    created_at: now,
                },
            )
            .await;
            let _ = MailRepo::insert(
                db,
                &MailDoc {
                    id: format!("m-{}", Uuid::new_v4()),
                    sender_id: student.id.clone(),
                    sender_name: student.name.clone(),
                    sender_email: student.email.clone(),
                    recipient_id: cls.faculty_id.clone(),
                    recipient_name: cls.faculty_name.clone(),
                    recipient_email: cls.faculty_email.clone(),
                    subject: format!("Classroom Invite {}: {}", status_word, cls.name),
                    body: format!(
                        "{} ({}) {} your invitation to join {}.",
                        student.name, student.email, status_word, cls.name
                    ),
                    encrypted: false,
                    iv: None,
                    sender_pub_key: None,
                    read_by_recipient: false,
                    starred_by: Vec::new(),
                    trashed_by: Vec::new(),
                    created_at: now,
                },
            )
            .await;
            ws_hub
                .send_to_user(
                    &cls.faculty_id,
                    WsEvent {
                        event_type: "MAIL_NEW".to_string(),
                        payload: serde_json::json!({ "classroom_id": cls.id }),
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
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        let mut students = Vec::new();
        for sid in &cls.student_ids {
            if let Some(u) = UserRepo::find_by_id(db, sid).await? {
                students.push(ClassroomStudentDto {
                    id: u.id,
                    name: u.name,
                    email: u.email,
                    department: u.department_name,
                    xp: u.xp,
                    level: level_for_xp(u.xp),
                });
            }
        }
        Ok(students)
    }

    pub async fn invite_student(
        db: &Database,
        ws_hub: &WsHub,
        faculty_id: &str,
        classroom_id: &str,
        req: InviteStudentRequest,
    ) -> Result<ClassroomInviteDoc, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        let student = UserRepo::find_by_email(db, &req.student_email)
            .await?
            .ok_or_else(|| AppError::NotFound("Student email not found".to_string()))?;
        if cls.student_ids.contains(&student.id) {
            return Err(AppError::Conflict("Student is already enrolled".to_string()));
        }
        let now = now_utc();
        let invite = ClassroomInviteDoc {
            id: Uuid::new_v4().to_string(),
            classroom_id: cls.id.clone(),
            classroom_name: cls.name.clone(),
            classroom_code: cls.code.clone(),
            faculty_name: cls.faculty_name.clone(),
            faculty_email: cls.faculty_email.clone(),
            student_id: student.id.clone(),
            created_at: now,
        };
        ClassroomRepo::insert_invite(db, &invite).await?;

        let _ = NotifRepo::insert(
            db,
            &NotificationDoc {
                id: format!("n-{}", Uuid::new_v4()),
                user_id: student.id.clone(),
                title: format!("Classroom Invite: {}", cls.name),
                body: format!(
                    "{} invited you to join {} (Code: {})",
                    cls.faculty_name, cls.name, cls.code
                ),
                category: "classroom".to_string(),
                is_read: false,
                created_at: now,
            },
        )
        .await;

        let _ = MailRepo::insert(
            db,
            &MailDoc {
                id: format!("m-{}", Uuid::new_v4()),
                sender_id: cls.faculty_id.clone(),
                sender_name: cls.faculty_name.clone(),
                sender_email: cls.faculty_email.clone(),
                recipient_id: student.id.clone(),
                recipient_name: student.name.clone(),
                recipient_email: student.email.clone(),
                subject: format!("Classroom Invitation: {}", cls.name),
                body: format!(
                    "Hi {},\n\n{} invited you to join {} ({}).\nClassroom Code: {}\n\nOpen Classrooms to accept.",
                    student.name, cls.faculty_name, cls.name, cls.subject, cls.code
                ),
                encrypted: false,
                iv: None,
                sender_pub_key: None,
                read_by_recipient: false,
                starred_by: Vec::new(),
                trashed_by: Vec::new(),
                created_at: now,
            },
        )
        .await;

        ws_hub
            .send_to_user(
                &student.id,
                WsEvent {
                    event_type: "MAIL_NEW".to_string(),
                    payload: serde_json::json!({ "invite_id": invite.id, "classroom_id": cls.id }),
                },
            )
            .await;

        Ok(invite)
    }

    pub async fn list_messages(
        db: &Database,
        user_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMessageDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden(
                "Only classroom faculty and enrolled students can view messages".to_string(),
            ));
        }
        ClassroomRepo::list_messages(db, classroom_id).await
    }

    pub async fn send_message(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        classroom_id: &str,
        req: SendClassroomMessageRequest,
    ) -> Result<ClassroomMessageDoc, AppError> {
        let content = req.content.trim();
        if content.is_empty() {
            return Err(AppError::BadRequest("Message cannot be empty".to_string()));
        }
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden(
                "Only classroom faculty and enrolled students can post messages".to_string(),
            ));
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let msg = ClassroomMessageDoc {
            id: format!("cm-{}", Uuid::new_v4()),
            classroom_id: classroom_id.to_string(),
            sender_id: user.id,
            sender_name: user.name,
            sender_role: user.role.as_str().to_string(),
            content: content.to_string(),
            created_at: now_utc(),
        };
        ClassroomRepo::insert_message(db, &msg).await?;

        let event = WsEvent {
            event_type: "CLASSROOM_CHAT".to_string(),
            payload: serde_json::json!({
                "classroom_id": classroom_id,
                "message": &msg,
            }),
        };
        ws_hub.send_to_user(&cls.faculty_id, event.clone()).await;
        for stu_id in &cls.student_ids {
            ws_hub.send_to_user(stu_id, event.clone()).await;
        }
        Ok(msg)
    }

    pub async fn remove_student(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
        student_id: &str,
    ) -> Result<(), AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::remove_student(db, classroom_id, student_id).await
    }

    pub async fn list_materials(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMaterialDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::list_materials(db, classroom_id).await
    }

    pub async fn add_material(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
        req: CreateMaterialRequest,
    ) -> Result<ClassroomMaterialDoc, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        if req.title.trim().is_empty() || req.url_or_content.trim().is_empty() {
            return Err(AppError::BadRequest(
                "Title and URL/content are required".to_string(),
            ));
        }
        let doc_item = ClassroomMaterialDoc {
            id: Uuid::new_v4().to_string(),
            classroom_id: classroom_id.to_string(),
            title: req.title.trim().to_string(),
            kind: req.kind.trim().to_string(),
            url_or_content: req.url_or_content.trim().to_string(),
            uploaded_by: faculty_id.to_string(),
            created_at: now_utc(),
        };
        ClassroomRepo::insert_material(db, &doc_item).await?;
        Ok(doc_item)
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
        let asg_opt = AssignmentRepo::find_assignment(db, &existing.assignment_id).await?;
        let max_pts = asg_opt.as_ref().map(|a| a.max_points).unwrap_or(100);
        let was_graded = existing.status == "GRADED";

        let graded = AssignmentRepo::grade_submission(
            db,
            submission_id,
            req.score.clamp(0, max_pts),
            req.feedback.trim(),
        )
        .await?
        .ok_or_else(|| AppError::NotFound("Submission not found".to_string()))?;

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
