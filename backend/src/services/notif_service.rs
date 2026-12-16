use mongodb::Database;

use crate::core::error::AppError;
use crate::models::mail_notif::NotificationDoc;
use crate::repositories::notif_repo::NotifRepo;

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
}
