use mongodb::Database;
use uuid::Uuid;

use crate::config::constants::level_for_xp;
use crate::core::{error::AppError, time::now_utc};
use crate::models::classroom::{
    AnnouncementDoc, ClassroomInviteDoc, ClassroomMaterialDoc, ClassroomMessageDoc,
    ClassroomStudentDto, CreateAnnouncementRequest, CreateMaterialRequest, InviteStudentRequest,
    SendClassroomMessageRequest,
};
use crate::models::mail_notif::MailDoc;
use crate::repositories::{
    classroom_repo::ClassroomRepo, mail_repo::MailRepo, user_repo::UserRepo,
};
use crate::services::notif_service::{
    DispatchRequest, EmailContext, NotifService, NotificationActor,
};
use crate::ws::hub::{WsEvent, WsHub};

pub struct ClassroomSocialService;

pub struct ClassroomEventNotice<'a> {
    pub sender_id: &'a str,
    pub sender_name: &'a str,
    pub sender_email: &'a str,
    pub recipient_id: &'a str,
    pub recipient_name: &'a str,
    pub recipient_email: &'a str,
    pub notif_title: String,
    pub notif_message: String,
    pub mail_subject: String,
    pub mail_body: String,
    pub domain_event: &'a str,
    pub ws_payload: serde_json::Value,
}

impl ClassroomSocialService {
    /// Writes a NotificationDoc, emits `NOTIF_NEW` + domain WS event, and sends a MailDoc.
    /// Errors on side-effect writes are ignored so primary enrollment/invite mutations stay responsive.
    pub async fn notify_event(db: &Database, ws_hub: &WsHub, notice: ClassroomEventNotice<'_>) {
        let now = now_utc();
        NotifService::notify_user(
            db,
            ws_hub,
            notice.recipient_id,
            notice.notif_title,
            notice.notif_message,
            "CLASSROOM",
            notice.domain_event,
            notice.ws_payload,
        )
        .await;

        let _ = MailRepo::insert(
            db,
            &MailDoc {
                id: format!("m-{}", Uuid::new_v4()),
                sender_id: notice.sender_id.to_string(),
                sender_name: notice.sender_name.to_string(),
                sender_email: notice.sender_email.to_string(),
                recipient_id: notice.recipient_id.to_string(),
                recipient_name: notice.recipient_name.to_string(),
                recipient_email: notice.recipient_email.to_string(),
                subject: notice.mail_subject,
                body: notice.mail_body,
                encrypted: false,
                iv: None,
                sender_pub_key: None,
                read_by_recipient: false,
                starred_by: Vec::new(),
                trashed_by: Vec::new(),
                deleted_by: Vec::new(),
                created_at: now,
            },
        )
        .await;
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

        let sender_id = user.id.clone();
        let sender_name = user.name.clone();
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

        let preview: String = msg.content.chars().take(120).collect();
        let mut recipients = cls.student_ids.clone();
        recipients.push(cls.faculty_id.clone());
        NotifService::notify_many(
            db,
            ws_hub,
            &recipients,
            Some(&sender_id),
            format!("New Message in {}", cls.name),
            format!("{sender_name}: {preview}"),
            "CLASSROOM",
            "CLASSROOM_CHAT",
            serde_json::json!({ "classroom_id": classroom_id, "message_id": msg.id }),
        )
        .await;
        Ok(msg)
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
        let invite = ClassroomInviteDoc {
            id: Uuid::new_v4().to_string(),
            classroom_id: cls.id.clone(),
            classroom_name: cls.name.clone(),
            classroom_code: cls.code.clone(),
            faculty_name: cls.faculty_name.clone(),
            faculty_email: cls.faculty_email.clone(),
            student_id: student.id.clone(),
            created_at: now_utc(),
        };
        ClassroomRepo::insert_invite(db, &invite).await?;

        Self::notify_event(
            db,
            ws_hub,
            ClassroomEventNotice {
                sender_id: &cls.faculty_id,
                sender_name: &cls.faculty_name,
                sender_email: &cls.faculty_email,
                recipient_id: &student.id,
                recipient_name: &student.name,
                recipient_email: &student.email,
                notif_title: format!("Classroom Invite: {}", cls.name),
                notif_message: format!(
                    "{} invited you to join {} (Code: {})",
                    cls.faculty_name, cls.name, cls.code
                ),
                mail_subject: format!("Classroom Invitation: {}", cls.name),
                mail_body: format!(
                    "Hi {},\n\n{} invited you to join {} ({}).\nClassroom Code: {}\n\nOpen Classrooms to accept.",
                    student.name, cls.faculty_name, cls.name, cls.subject, cls.code
                ),
                domain_event: "CLASSROOM_INVITE",
                ws_payload: serde_json::json!({ "invite_id": invite.id, "classroom_id": cls.id }),
            },
        )
        .await;

        Ok(invite)
    }

    pub async fn remove_student(
        db: &Database,
        ws_hub: &WsHub,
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
        ClassroomRepo::remove_student(db, classroom_id, student_id).await?;
        NotifService::notify_user(
            db,
            ws_hub,
            student_id,
            format!("Removed from {}", cls.name),
            format!("{} removed you from {}.", cls.faculty_name, cls.name),
            "CLASSROOM",
            "CLASSROOM_REMOVED",
            serde_json::json!({ "classroom_id": classroom_id }),
        )
        .await;
        Ok(())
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
        ws_hub: &WsHub,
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
        NotifService::notify_many(
            db,
            ws_hub,
            &cls.student_ids,
            Some(faculty_id),
            format!("New Material in {}", cls.name),
            format!("{}: {}", cls.faculty_name, doc_item.title),
            "CLASSROOM",
            "MATERIAL_NEW",
            serde_json::json!({ "classroom_id": classroom_id, "material_id": doc_item.id }),
        )
        .await;
        Ok(doc_item)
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
            author_name: cls.faculty_name.clone(),
            message: msg.to_string(),
            pinned: req.pinned.unwrap_or(false),
            attachment_tag: req.attachment_tag.unwrap_or_default().trim().to_string(),
            reactions: Vec::new(),
            replies: Vec::new(),
            created_at: now_utc(),
        };
        ClassroomRepo::insert_announcement(db, &ann).await?;

        let preview: String = ann.message.chars().take(120).collect();
        NotifService::dispatch_notification(
            db,
            Some(ws_hub),
            DispatchRequest {
                recipient_ids: cls.student_ids.clone(),
                exclude_user_id: Some(faculty_id.to_string()),
                event_type: "OFFICIAL_NOTICE".to_string(),
                title: format!("Notice: {}", cls.name),
                body: format!("{}: {preview}", cls.faculty_name),
                target_type: "NOTICE".to_string(),
                target_id: ann.id.clone(),
                actor: Some(NotificationActor {
                    id: Some(cls.faculty_id.clone()),
                    name: Some(cls.faculty_name.clone()),
                    avatar_url: None,
                }),
                domain_event: "ANNOUNCEMENT_NEW".to_string(),
                ws_payload: serde_json::json!({
                    "classroom_id": classroom_id,
                    "announcement_id": ann.id,
                    "message": ann.message
                }),
                email_context: Some(EmailContext {
                    subject: Some(format!("Official Notice — {}", cls.name)),
                    cta_label: Some("Read Notice".to_string()),
                    cta_path: Some(format!("/classrooms/{}/notices/{}", classroom_id, ann.id)),
                }),
            },
        )
        .await;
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
}
