use std::collections::HashSet;

use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, rbac::UserRole, time::now_utc};
use crate::models::mail_notif::NotificationDoc;
use crate::repositories::{notif_repo::NotifRepo, user_repo::UserRepo};
use crate::ws::hub::{WsEvent, WsHub};

pub struct NotifService;

impl NotifService {
    pub async fn list_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<NotificationDoc>, AppError> {
        NotifRepo::list_for_user(db, user_id).await
    }

    pub async fn mark_read(db: &Database, notif_id: &str, user_id: &str) -> Result<(), AppError> {
        NotifRepo::mark_read(db, notif_id, user_id).await
    }

    pub async fn mark_all_read(db: &Database, user_id: &str) -> Result<(), AppError> {
        NotifRepo::mark_all_read(db, user_id).await
    }

    pub async fn delete_one(db: &Database, notif_id: &str, user_id: &str) -> Result<(), AppError> {
        NotifRepo::delete_one(db, notif_id, user_id).await?;
        Ok(())
    }

    pub async fn clear_all(db: &Database, user_id: &str) -> Result<u64, AppError> {
        NotifRepo::clear_all(db, user_id).await
    }

    /// Persists a NotificationDoc in MongoDB and dispatches both `NOTIF_NEW` (carrying
    /// title/message/kind for instant banners) and the optional domain WS event.
    pub async fn notify_user(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        title: impl Into<String>,
        message: impl Into<String>,
        kind: &str,
        domain_event: &str,
        payload: serde_json::Value,
    ) {
        let user_id = user_id.trim();
        if user_id.is_empty() {
            return;
        }
        let title_str = title.into();
        let message_str = message.into();
        let now = now_utc();
        let notif = NotificationDoc {
            id: format!("n-{}", Uuid::new_v4()),
            user_id: user_id.to_string(),
            title: title_str.clone(),
            message: message_str.clone(),
            kind: kind.to_string(),
            is_read: false,
            created_at: now,
        };
        if let Err(err) = NotifRepo::insert(db, &notif).await {
            tracing::warn!(%user_id, error = %err, "Failed to persist notification");
        }

        ws_hub
            .send_to_user(
                user_id,
                WsEvent {
                    event_type: "NOTIF_NEW".to_string(),
                    payload: serde_json::json!({
                        "notif_id": notif.id,
                        "title": title_str,
                        "message": message_str,
                        "kind": kind,
                        "domain_event": domain_event,
                        "data": payload.clone(),
                    }),
                },
            )
            .await;

        if !domain_event.is_empty() && domain_event != "NOTIF_NEW" {
            ws_hub
                .send_to_user(
                    user_id,
                    WsEvent {
                        event_type: domain_event.to_string(),
                        payload,
                    },
                )
                .await;
        }
    }

    /// Sends the same persistent notification + WS events to a deduplicated list of users.
    pub async fn notify_many(
        db: &Database,
        ws_hub: &WsHub,
        user_ids: &[String],
        exclude_user_id: Option<&str>,
        title: impl Into<String>,
        message: impl Into<String>,
        kind: &str,
        domain_event: &str,
        payload: serde_json::Value,
    ) {
        let title_str = title.into();
        let message_str = message.into();
        let mut seen = HashSet::new();
        for uid in user_ids {
            if exclude_user_id == Some(uid.as_str()) {
                continue;
            }
            if !seen.insert(uid.as_str()) {
                continue;
            }
            Self::notify_user(
                db,
                ws_hub,
                uid,
                title_str.clone(),
                message_str.clone(),
                kind,
                domain_event,
                payload.clone(),
            )
            .await;
        }
    }

    /// Sends a persistent notification + WS events to all active users of a given role.
    pub async fn notify_role(
        db: &Database,
        ws_hub: &WsHub,
        role: UserRole,
        exclude_user_id: Option<&str>,
        title: impl Into<String>,
        message: impl Into<String>,
        kind: &str,
        domain_event: &str,
        payload: serde_json::Value,
    ) {
        let title_str = title.into();
        let message_str = message.into();
        if let Ok(ids) = UserRepo::list_ids_by_role(db, role.as_str(), 500).await {
            Self::notify_many(
                db,
                ws_hub,
                &ids,
                exclude_user_id,
                title_str,
                message_str,
                kind,
                domain_event,
                payload,
            )
            .await;
        }
    }
}
