use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::faculty::{
    FacultyCommunityDoc, InternalMarkDoc, LeaveRequestDoc, ScheduleSlotDoc,
};

pub struct FacultyRepo;

impl FacultyRepo {
    fn schedules(db: &Database) -> Collection<ScheduleSlotDoc> {
        db.collection::<ScheduleSlotDoc>("faculty_schedules")
    }

    fn marks(db: &Database) -> Collection<InternalMarkDoc> {
        db.collection::<InternalMarkDoc>("internal_marks")
    }

    fn leaves(db: &Database) -> Collection<LeaveRequestDoc> {
        db.collection::<LeaveRequestDoc>("leave_requests")
    }

    fn communities(db: &Database) -> Collection<FacultyCommunityDoc> {
        db.collection::<FacultyCommunityDoc>("faculty_communities")
    }

    pub async fn insert_schedule(db: &Database, slot: &ScheduleSlotDoc) -> Result<(), AppError> {
        Self::schedules(db).insert_one(slot).await?;
        Ok(())
    }

    pub async fn list_schedule(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<ScheduleSlotDoc>, AppError> {
        let mut cursor = Self::schedules(db)
            .find(doc! { "faculty_id": faculty_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn upsert_mark(db: &Database, mark: &InternalMarkDoc) -> Result<(), AppError> {
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        Self::marks(db)
            .replace_one(
                doc! {
                    "classroom_id": &mark.classroom_id,
                    "student_id": &mark.student_id,
                    "exam_type": &mark.exam_type
                },
                mark,
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn list_marks_for_classroom(
        db: &Database,
        classroom_id: &str,
    ) -> Result<Vec<InternalMarkDoc>, AppError> {
        let mut cursor = Self::marks(db)
            .find(doc! { "classroom_id": classroom_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_leave(db: &Database, leave: &LeaveRequestDoc) -> Result<(), AppError> {
        Self::leaves(db).insert_one(leave).await?;
        Ok(())
    }

    pub async fn list_leaves(
        db: &Database,
        requester_id: Option<&str>,
    ) -> Result<Vec<LeaveRequestDoc>, AppError> {
        let filter = match requester_id {
            Some(id) => doc! { "requester_id": id },
            None => doc! {},
        };
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::leaves(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn find_leave(
        db: &Database,
        leave_id: &str,
    ) -> Result<Option<LeaveRequestDoc>, AppError> {
        Ok(Self::leaves(db).find_one(doc! { "_id": leave_id }).await?)
    }

    pub async fn update_leave_status(
        db: &Database,
        leave_id: &str,
        status: &str,
        remarks: &str,
    ) -> Result<Option<LeaveRequestDoc>, AppError> {
        let updated = Self::leaves(db)
            .find_one_and_update(
                doc! { "_id": leave_id, "status": "PENDING" },
                doc! { "$set": { "status": status, "remarks": remarks } },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn insert_community(
        db: &Database,
        comm: &FacultyCommunityDoc,
    ) -> Result<(), AppError> {
        Self::communities(db).insert_one(comm).await?;
        Ok(())
    }

    pub async fn update_community_status(
        db: &Database,
        comm_id: &str,
        status: &str,
    ) -> Result<Option<FacultyCommunityDoc>, AppError> {
        let updated = Self::communities(db)
            .find_one_and_update(
                doc! { "_id": comm_id },
                doc! { "$set": { "status": status } },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn list_communities(db: &Database) -> Result<Vec<FacultyCommunityDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(50)
            .build();
        let mut cursor = Self::communities(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
