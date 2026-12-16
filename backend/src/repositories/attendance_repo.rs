use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::faculty::AttendanceSessionDoc;

pub struct AttendanceRepo;

impl AttendanceRepo {
    fn collection(db: &Database) -> Collection<AttendanceSessionDoc> {
        db.collection::<AttendanceSessionDoc>("attendance_sessions")
    }

    pub async fn insert(db: &Database, session: &AttendanceSessionDoc) -> Result<(), AppError> {
        Self::collection(db).insert_one(session).await?;
        Ok(())
    }

    pub async fn list_for_classroom(
        db: &Database,
        classroom_id: &str,
    ) -> Result<Vec<AttendanceSessionDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(60)
            .build();
        let mut cursor = Self::collection(db)
            .find(doc! { "classroom_id": classroom_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
