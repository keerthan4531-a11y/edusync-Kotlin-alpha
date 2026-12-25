use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, rbac::UserRole, time::now_utc};
use crate::models::mail_notif::{MailDoc, SendMailRequest};
use crate::repositories::{mail_repo::MailRepo, user_repo::UserRepo};
use crate::services::notif_service::{
    DispatchRequest, EmailContext, NotifService, NotificationActor,
};
use crate::ws::hub::WsHub;

pub struct MailService;

impl MailService {
    pub async fn list_for_user(db: &Database, user_id: &str) -> Result<Vec<MailDoc>, AppError> {
        MailRepo::list_for_user(db, user_id).await
    }

    pub async fn send_mail(
        db: &Database,
        ws_hub: &WsHub,
        sender_id: &str,
        req: SendMailRequest,
    ) -> Result<MailDoc, AppError> {
        if req.subject.trim().is_empty() || req.body.trim().is_empty() {
            return Err(AppError::BadRequest(
                "Subject and body are required".to_string(),
            ));
        }

        let sender = UserRepo::find_by_id(db, sender_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Sender not found".to_string()))?;
        let recipient = UserRepo::find_by_email(db, &req.recipient_email)
            .await?
            .ok_or_else(|| AppError::NotFound("Recipient email not found".to_string()))?;

        let now = now_utc();
        let sender_role = sender.role;
        let recipient_role = recipient.role;
        let mail = MailDoc {
            id: format!("m-{}", Uuid::new_v4()),
            sender_id: sender.id.clone(),
            sender_name: sender.name.clone(),
            sender_email: sender.email,
            recipient_id: recipient.id.clone(),
            recipient_name: recipient.name,
            recipient_email: recipient.email,
            subject: req.subject.trim().to_string(),
            body: req.body,
            encrypted: req.encrypted.unwrap_or(false),
            iv: req.iv,
            sender_pub_key: req.sender_pub_key,
            read_by_recipient: false,
            starred_by: Vec::new(),
            trashed_by: Vec::new(),
            deleted_by: Vec::new(),
            created_at: now,
        };

        MailRepo::insert(db, &mail).await?;

        let is_direct_staff_to_student = matches!(
            sender_role,
            UserRole::Faculty | UserRole::Hod | UserRole::AiAdmin
        ) && recipient_role == UserRole::Student;

        let event_type = if is_direct_staff_to_student {
            "DIRECT_FACULTY_MESSAGE"
        } else {
            "MAIL"
        };

        NotifService::dispatch_notification(
            db,
            Some(ws_hub),
            DispatchRequest {
                recipient_ids: vec![recipient.id.clone()],
                exclude_user_id: None,
                event_type: event_type.to_string(),
                title: format!("Message from {}", sender.name),
                body: mail.subject.clone(),
                target_type: "MESSAGE".to_string(),
                target_id: mail.id.clone(),
                actor: Some(NotificationActor {
                    id: Some(sender.id),
                    name: Some(sender.name.clone()),
                    avatar_url: None,
                }),
                domain_event: "MAIL_NEW".to_string(),
                ws_payload: serde_json::json!({ "mail_id": mail.id, "subject": mail.subject }),
                email_context: if is_direct_staff_to_student {
                    Some(EmailContext {
                        subject: Some(format!("Direct Message from {}: {}", sender.name, mail.subject)),
                        cta_label: Some("Open Message".to_string()),
                        cta_path: Some(format!("/mail/{}", mail.id)),
                    })
                } else {
                    None
                },
            },
        )
        .await;

        Ok(mail)
    }

    pub async fn mark_read(db: &Database, mail_id: &str, user_id: &str) -> Result<(), AppError> {
        let found = MailRepo::mark_read(db, mail_id, user_id).await?;
        if !found {
            return Err(AppError::NotFound("Mail item not found".to_string()));
        }
        Ok(())
    }

    pub async fn set_star(
        db: &Database,
        mail_id: &str,
        user_id: &str,
        starred: bool,
    ) -> Result<(), AppError> {
        let found = MailRepo::toggle_star(db, mail_id, user_id, starred).await?;
        if !found {
            return Err(AppError::NotFound("Mail item not found".to_string()));
        }
        Ok(())
    }

    pub async fn set_trash(
        db: &Database,
        mail_id: &str,
        user_id: &str,
        trashed: bool,
    ) -> Result<(), AppError> {
        let found = MailRepo::toggle_trash(db, mail_id, user_id, trashed).await?;
        if !found {
            return Err(AppError::NotFound("Mail item not found".to_string()));
        }
        Ok(())
    }

    pub async fn delete_permanently(
        db: &Database,
        mail_id: &str,
        user_id: &str,
    ) -> Result<(), AppError> {
        let found = MailRepo::delete_permanently_for_user(db, mail_id, user_id).await?;
        if !found {
            return Err(AppError::NotFound("Mail item not found".to_string()));
        }
        Ok(())
    }
}
