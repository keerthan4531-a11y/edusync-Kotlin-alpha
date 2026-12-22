use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::mail_notif::{MailDoc, SendMailRequest};
use crate::repositories::{mail_repo::MailRepo, user_repo::UserRepo};
use crate::services::notif_service::NotifService;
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
        let mail = MailDoc {
            id: format!("m-{}", Uuid::new_v4()),
            sender_id: sender.id,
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

        NotifService::notify_user(
            db,
            ws_hub,
            &recipient.id,
            format!("New Mail from {}", sender.name),
            mail.subject.clone(),
            "MAIL",
            "MAIL_NEW",
            serde_json::json!({ "mail_id": mail.id, "subject": mail.subject }),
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
