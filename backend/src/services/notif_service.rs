use std::collections::HashSet;

use chrono::{DateTime, Duration, Utc};
use mongodb::Database;
use uuid::Uuid;

use crate::config::notification_routing::route_for;
use crate::core::{error::AppError, rbac::UserRole, time::now_utc};
use crate::models::mail_notif::{NotificationDoc, NotificationsPageResponse};
use crate::repositories::{notif_repo::NotifRepo, user_repo::UserRepo};
use crate::services::email_provider::{
    email_runtime, send_individual_email, IndividualEmailPayload,
};
use crate::ws::hub::{WsEvent, WsHub};

const IDEMPOTENCY_WINDOW_MINUTES: i64 = 5;

#[derive(Debug, Clone, Default)]
pub struct NotificationActor {
    pub id: Option<String>,
    pub name: Option<String>,
    pub avatar_url: Option<String>,
}

#[derive(Debug, Clone)]
pub struct EmailContext {
    pub subject: Option<String>,
    pub cta_label: Option<String>,
    pub cta_path: Option<String>,
}

#[derive(Debug, Clone)]
pub struct DispatchRequest {
    pub recipient_ids: Vec<String>,
    pub exclude_user_id: Option<String>,
    pub event_type: String,
    pub title: String,
    pub body: String,
    pub target_type: String,
    pub target_id: String,
    pub actor: Option<NotificationActor>,
    pub domain_event: String,
    pub ws_payload: serde_json::Value,
    pub email_context: Option<EmailContext>,
}

pub struct NotifService;

impl NotifService {
    pub async fn list_page(
        db: &Database,
        user_id: &str,
        category: Option<&str>,
        cursor: Option<&str>,
        limit: i64,
    ) -> Result<NotificationsPageResponse, AppError> {
        let parsed_cursor = cursor
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .and_then(|s| DateTime::parse_from_rfc3339(s).ok())
            .map(|dt| dt.with_timezone(&Utc));

        let (items, next_cursor) =
            NotifRepo::list_page(db, user_id, category, parsed_cursor, limit).await?;
        let unread_count = NotifRepo::count_unread(db, user_id).await?;
        Ok(NotificationsPageResponse {
            items,
            unread_count,
            next_cursor,
        })
    }

    pub async fn unread_count(db: &Database, user_id: &str) -> Result<u64, AppError> {
        NotifRepo::count_unread(db, user_id).await
    }

    pub async fn mark_read(
        db: &Database,
        notif_id: &str,
        user_id: &str,
    ) -> Result<u64, AppError> {
        NotifRepo::mark_read(db, notif_id, user_id, now_utc()).await?;
        NotifRepo::count_unread(db, user_id).await
    }

    pub async fn mark_all_read(
        db: &Database,
        user_id: &str,
        category: Option<&str>,
    ) -> Result<u64, AppError> {
        NotifRepo::mark_all_read(db, user_id, category, now_utc()).await?;
        NotifRepo::count_unread(db, user_id).await
    }

    pub async fn delete_one(
        db: &Database,
        notif_id: &str,
        user_id: &str,
    ) -> Result<u64, AppError> {
        NotifRepo::delete_one(db, notif_id, user_id).await?;
        NotifRepo::count_unread(db, user_id).await
    }

    pub async fn clear_all(db: &Database, user_id: &str) -> Result<u64, AppError> {
        NotifRepo::clear_all(db, user_id).await
    }

    /// Unified Dual-Channel Dispatch Service:
    /// - Resolves category, priority, and email routing strictly from `NOTIFICATION_ROUTING_CONFIG`.
    /// - Inserts ONE individual NotificationDoc per recipient (strict privacy, zero shared CC/To).
    /// - Enforces short-window idempotency on `(recipient_id, type, target_id)`.
    /// - When `email_required == true`, queues a non-blocking `tokio::spawn` individual email job
    ///   and records `SENT`/`FAILED` + `email_error` without ever rolling back the in-app alert.
    /// - When `email_required == false` (e.g., `ASSIGNMENT_GRADED`, XP, quests, badges), explicitly
    ///   stores `email_status = "SKIPPED"` and never invokes the mailer.
    pub async fn dispatch_notification(
        db: &Database,
        ws_hub: Option<&WsHub>,
        req: DispatchRequest,
    ) -> Vec<String> {
        let route = route_for(&req.event_type);
        let category_str = route.category.as_str().to_string();
        let priority_str = route.priority.as_str().to_string();
        let effective_target_type = if req.target_type.trim().is_empty() {
            route.default_target_type.to_string()
        } else {
            req.target_type.trim().to_uppercase()
        };
        let target_id_clean = req.target_id.trim().to_string();
        let email_status_initial = if route.email_required {
            "QUEUED"
        } else {
            "SKIPPED"
        };

        let now = now_utc();
        let dedupe_since = now - Duration::minutes(IDEMPOTENCY_WINDOW_MINUTES);
        let group_key = route
            .group_prefix
            .map(|p| format!("{p}:{}", now.format("%Y-%m-%d")));

        let mut seen = HashSet::new();
        let mut created_ids = Vec::new();

        for raw_uid in &req.recipient_ids {
            let uid = raw_uid.trim();
            if uid.is_empty() {
                continue;
            }
            if req.exclude_user_id.as_deref() == Some(uid) {
                continue;
            }
            if !seen.insert(uid.to_string()) {
                continue;
            }

            if !target_id_clean.is_empty() {
                if let Ok(true) = NotifRepo::exists_recent_duplicate(
                    db,
                    uid,
                    route.event_type,
                    &target_id_clean,
                    dedupe_since,
                )
                .await
                {
                    continue;
                }
            }

            let notif_id = format!("n-{}", Uuid::new_v4());
            let actor = req.actor.as_ref();
            let notif = NotificationDoc {
                id: notif_id.clone(),
                recipient_id: uid.to_string(),
                user_id: uid.to_string(),
                actor_id: actor.and_then(|a| a.id.clone()),
                actor_name: actor.and_then(|a| a.name.clone()),
                actor_avatar_url: actor.and_then(|a| a.avatar_url.clone()),
                event_type: route.event_type.to_string(),
                category: category_str.clone(),
                priority: priority_str.clone(),
                title: req.title.clone(),
                body: req.body.clone(),
                message: req.body.clone(),
                kind: category_str.clone(),
                target_type: effective_target_type.clone(),
                target_id: target_id_clean.clone(),
                group_key: group_key.clone(),
                is_read: false,
                read_at: None,
                email_required: route.email_required,
                email_status: email_status_initial.to_string(),
                email_sent_at: None,
                email_error: None,
                created_at: now,
            };

            if let Err(err) = NotifRepo::insert(db, &notif).await {
                tracing::warn!(recipient_id = %uid, error = %err, "Failed to persist notification");
                continue;
            }
            created_ids.push(notif_id.clone());

            // Real-time WebSocket push (non-blocking)
            if let Some(hub) = ws_hub {
                hub.send_to_user(
                    uid,
                    WsEvent {
                        event_type: "NOTIF_NEW".to_string(),
                        payload: serde_json::json!({
                            "notif_id": notif.id,
                            "type": notif.event_type,
                            "category": notif.category,
                            "priority": notif.priority,
                            "title": notif.title,
                            "message": notif.body,
                            "body": notif.body,
                            "kind": notif.category,
                            "actor_name": notif.actor_name,
                            "target_type": notif.target_type,
                            "target_id": notif.target_id,
                            "domain_event": req.domain_event,
                            "data": req.ws_payload.clone(),
                        }),
                    },
                )
                .await;

                if !req.domain_event.is_empty() && req.domain_event != "NOTIF_NEW" {
                    hub.send_to_user(
                        uid,
                        WsEvent {
                            event_type: req.domain_event.clone(),
                            payload: req.ws_payload.clone(),
                        },
                    )
                    .await;
                }
            }

            // Targeted individual email strictly when routing config sets email_required = true
            if route.email_required {
                if let Some(runtime) = email_runtime() {
                    let db_bg = db.clone();
                    let rt_bg = runtime.clone();
                    let uid_bg = uid.to_string();
                    let notif_id_bg = notif_id;
                    let title_bg = req.title.clone();
                    let body_bg = req.body.clone();
                    let cat_bg = category_str.clone();
                    let target_type_bg = effective_target_type.clone();
                    let target_id_bg = target_id_clean.clone();
                    let email_ctx = req.email_context.clone();

                    tokio::spawn(async move {
                        let recipient = match UserRepo::find_by_id(&db_bg, &uid_bg).await {
                            Ok(Some(u)) => u,
                            Ok(None) => {
                                let _ = NotifRepo::update_email_status(
                                    &db_bg,
                                    &notif_id_bg,
                                    "FAILED",
                                    None,
                                    Some("Recipient user not found"),
                                )
                                .await;
                                return;
                            }
                            Err(e) => {
                                let _ = NotifRepo::update_email_status(
                                    &db_bg,
                                    &notif_id_bg,
                                    "FAILED",
                                    None,
                                    Some(&format!("Recipient lookup error: {e}")),
                                )
                                .await;
                                return;
                            }
                        };

                        let base = rt_bg.app_deep_link_base.trim_end_matches('/');
                        let path = email_ctx
                            .as_ref()
                            .and_then(|c| c.cta_path.clone())
                            .unwrap_or_else(|| {
                                format!(
                                    "/notifications?target_type={}&target_id={}",
                                    target_type_bg, target_id_bg
                                )
                            });
                        let cta_label = email_ctx
                            .as_ref()
                            .and_then(|c| c.cta_label.clone())
                            .unwrap_or_else(|| "Open in EduSync".to_string());
                        let subject = email_ctx
                            .as_ref()
                            .and_then(|c| c.subject.clone())
                            .unwrap_or_else(|| format!("EduSync Alert: {}", title_bg));

                        let payload = IndividualEmailPayload {
                            to_email: recipient.email,
                            to_name: recipient.name,
                            subject,
                            title: title_bg,
                            body: body_bg,
                            cta_label,
                            cta_url: format!("{base}{path}"),
                            category_badge: cat_bg,
                        };

                        match send_individual_email(&rt_bg, &payload).await {
                            Ok(()) => {
                                let _ = NotifRepo::update_email_status(
                                    &db_bg,
                                    &notif_id_bg,
                                    "SENT",
                                    Some(now_utc()),
                                    None,
                                )
                                .await;
                            }
                            Err(err) => {
                                tracing::warn!(
                                    notif_id = %notif_id_bg,
                                    recipient_id = %uid_bg,
                                    error = %err,
                                    "Background notification email failed"
                                );
                                let _ = NotifRepo::update_email_status(
                                    &db_bg,
                                    &notif_id_bg,
                                    "FAILED",
                                    None,
                                    Some(&err),
                                )
                                .await;
                            }
                        }
                    });
                } else {
                    let _ = NotifRepo::update_email_status(
                        db,
                        &notif_id,
                        "FAILED",
                        None,
                        Some("Email runtime not initialized"),
                    )
                    .await;
                }
            }
        }

        created_ids
    }

    /// Backwards-compatible wrapper used by existing domain services.
    #[allow(clippy::too_many_arguments)]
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
        let target_id = payload
            .get("assignment_id")
            .or_else(|| payload.get("announcement_id"))
            .or_else(|| payload.get("mail_id"))
            .or_else(|| payload.get("classroom_id"))
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        Self::dispatch_notification(
            db,
            Some(ws_hub),
            DispatchRequest {
                recipient_ids: vec![user_id.to_string()],
                exclude_user_id: None,
                event_type: kind.to_string(),
                title: title.into(),
                body: message.into(),
                target_type: String::new(),
                target_id,
                actor: None,
                domain_event: domain_event.to_string(),
                ws_payload: payload,
                email_context: None,
            },
        )
        .await;
    }

    /// Sends the same persistent notification + WS events to a deduplicated list of users.
    #[allow(clippy::too_many_arguments)]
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
        let target_id = payload
            .get("assignment_id")
            .or_else(|| payload.get("announcement_id"))
            .or_else(|| payload.get("material_id"))
            .or_else(|| payload.get("classroom_id"))
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        Self::dispatch_notification(
            db,
            Some(ws_hub),
            DispatchRequest {
                recipient_ids: user_ids.to_vec(),
                exclude_user_id: exclude_user_id.map(|s| s.to_string()),
                event_type: kind.to_string(),
                title: title.into(),
                body: message.into(),
                target_type: String::new(),
                target_id,
                actor: None,
                domain_event: domain_event.to_string(),
                ws_payload: payload,
                email_context: None,
            },
        )
        .await;
    }

    /// Sends a persistent notification + WS events to all active users of a given role.
    #[allow(clippy::too_many_arguments)]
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
