use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::faculty::{AttendanceSessionDoc, InternalMarkDoc};

pub struct StudentAcademicsRepo;

impl StudentAcademicsRepo {
    fn attendance(db: &Database) -> Collection<AttendanceSessionDoc> {
        db.collection::<AttendanceSessionDoc>("attendance_sessions")
    }

    fn marks(db: &Database) -> Collection<InternalMarkDoc> {
        db.collection::<InternalMarkDoc>("internal_marks")
    }

    pub async fn list_attendance_for_classrooms(
        db: &Database,
        classroom_ids: &[String],
    ) -> Result<Vec<AttendanceSessionDoc>, AppError> {
        if classroom_ids.is_empty() {
            return Ok(Vec::new());
        }
        let mut cursor = Self::attendance(db)
            .find(doc! { "classroom_id": { "$in": classroom_ids } })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn list_marks_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<InternalMarkDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "updated_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::marks(db)
            .find(doc! { "student_id": student_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
