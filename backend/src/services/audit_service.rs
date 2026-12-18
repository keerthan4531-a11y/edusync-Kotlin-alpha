use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::audit_log::{AuditLogDoc, LoginHistoryDoc};
use crate::repositories::audit_repo::AuditRepo;

pub struct AuditService;

impl AuditService {
    pub async fn record_action(
        db: &Database,
        actor_id: &str,
        actor_role: &str,
        action: &str,
        target_id: Option<String>,
        detail: &str,
    ) {
        let entry = AuditLogDoc {
            id: Uuid::new_v4().to_string(),
            actor_id: actor_id.to_string(),
            actor_role: actor_role.to_string(),
            action: action.to_string(),
            target_id,
            detail: detail.to_string(),
            created_at: now_utc(),
        };
        if let Err(err) = AuditRepo::insert_audit(db, &entry).await {
            tracing::warn!(error = %err, "Failed to write audit log");
        }
    }

    pub async fn record_login(
        db: &Database,
        user_id: &str,
        email: &str,
        success: bool,
        client_hint: &str,
    ) {
        let entry = LoginHistoryDoc {
            id: Uuid::new_v4().to_string(),
            user_id: user_id.to_string(),
            email: email.to_string(),
            success,
            client_hint: client_hint.to_string(),
            created_at: now_utc(),
        };
        if let Err(err) = AuditRepo::insert_login(db, &entry).await {
            tracing::warn!(error = %err, "Failed to write login history");
        }
    }

    pub async fn list_audits(db: &Database, limit: i64) -> Result<Vec<AuditLogDoc>, AppError> {
        AuditRepo::list_recent_audits(db, limit).await
    }

    pub async fn user_login_history(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<LoginHistoryDoc>, AppError> {
        AuditRepo::list_login_history(db, user_id, 50).await
    }
}
