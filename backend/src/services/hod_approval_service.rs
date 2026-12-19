use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::hod::{ApprovalActionRequest, CreateApprovalRequest, HodApprovalDoc};
use crate::models::mail_notif::NotificationDoc;
use crate::repositories::{
    faculty_repo::FacultyRepo, hod_approval_repo::HodApprovalRepo, notif_repo::NotifRepo,
    user_repo::UserRepo,
};
use crate::ws::hub::{WsEvent, WsHub};

pub struct HodApprovalService;

impl HodApprovalService {
    pub async fn create_request(
        db: &Database,
        requester_id: &str,
        req: CreateApprovalRequest,
    ) -> Result<HodApprovalDoc, AppError> {
        if req.title.trim().is_empty() || req.details.trim().is_empty() {
            return Err(AppError::BadRequest("Title and details are required".to_string()));
        }
        let user = UserRepo::find_by_id(db, requester_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let item = HodApprovalDoc {
            id: format!("ha-{}", Uuid::new_v4()),
            title: req.title.trim().to_string(),
            category: req.category.trim().to_string(),
            requester_id: user.id,
            requester_name: user.name,
            priority: req
                .priority
                .unwrap_or_else(|| "MEDIUM".to_string())
                .to_uppercase(),
            status: "PENDING".to_string(),
            details: req.details.trim().to_string(),
            remarks: String::new(),
            reference_id: None,
            created_at: now_utc(),
        };
        HodApprovalRepo::insert(db, &item).await?;
        Ok(item)
    }

    pub async fn list(
        db: &Database,
        status_filter: Option<&str>,
    ) -> Result<Vec<HodApprovalDoc>, AppError> {
        HodApprovalRepo::list(db, status_filter).await
    }

    pub async fn act(
        db: &Database,
        ws_hub: &WsHub,
        approval_id: &str,
        req: ApprovalActionRequest,
    ) -> Result<HodApprovalDoc, AppError> {
        let status = if req.approved { "APPROVED" } else { "REJECTED" };
        let remarks = req.remarks.unwrap_or_default().trim().to_string();

        let updated = HodApprovalRepo::update_status(db, approval_id, status, &remarks)
            .await?
            .ok_or_else(|| {
                AppError::Conflict("Approval item not found or already processed".to_string())
            })?;

        if let Some(ref_id) = &updated.reference_id {
            match updated.category.as_str() {
                "Faculty Leave" => {
                    let _ = FacultyRepo::update_leave_status(db, ref_id, status, &remarks).await;
                }
                "Faculty Community" => {
                    let _ = FacultyRepo::update_community_status(db, ref_id, status).await;
                }
                _ => {}
            }
        }

        let notif = NotificationDoc {
            id: format!("n-{}", Uuid::new_v4()),
            user_id: updated.requester_id.clone(),
            title: format!("HOD Request {status}"),
            message: updated.title.clone(),
            kind: "APPROVAL".to_string(),
            is_read: false,
            created_at: now_utc(),
        };
        let _ = NotifRepo::insert(db, &notif).await;

        ws_hub
            .send_to_user(
                &updated.requester_id,
                WsEvent {
                    event_type: "APPROVAL_UPDATED".to_string(),
                    payload: serde_json::json!({
                        "approval_id": updated.id,
                        "status": status
                    }),
                },
            )
            .await;

        Ok(updated)
    }
}
