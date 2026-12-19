use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::classroom::{
    AnnouncementDoc, ClassroomDoc, ClassroomInviteDoc, ClassroomMaterialDoc, ClassroomMessageDoc,
};

pub struct ClassroomRepo;

impl ClassroomRepo {
    fn classrooms(db: &Database) -> Collection<ClassroomDoc> {
        db.collection::<ClassroomDoc>("classrooms")
    }

    fn invites(db: &Database) -> Collection<ClassroomInviteDoc> {
        db.collection::<ClassroomInviteDoc>("classroom_invites")
    }

    fn announcements(db: &Database) -> Collection<AnnouncementDoc> {
        db.collection::<AnnouncementDoc>("announcements")
    }

    pub async fn insert_classroom(db: &Database, cls: &ClassroomDoc) -> Result<(), AppError> {
        Self::classrooms(db).insert_one(cls).await?;
        Ok(())
    }

    pub async fn find_by_code(db: &Database, code: &str) -> Result<Option<ClassroomDoc>, AppError> {
        let cls = Self::classrooms(db)
            .find_one(doc! { "code": code.trim().to_uppercase() })
            .await?;
        Ok(cls)
    }

    pub async fn find_by_id(db: &Database, id: &str) -> Result<Option<ClassroomDoc>, AppError> {
        let cls = Self::classrooms(db).find_one(doc! { "_id": id }).await?;
        Ok(cls)
    }

    pub async fn list_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<ClassroomDoc>, AppError> {
        let mut cursor = Self::classrooms(db)
            .find(doc! { "student_ids": student_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn list_for_faculty(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<ClassroomDoc>, AppError> {
        let mut cursor = Self::classrooms(db)
            .find(doc! { "faculty_id": faculty_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn enroll_student(
        db: &Database,
        classroom_id: &str,
        student_id: &str,
    ) -> Result<(), AppError> {
        Self::classrooms(db)
            .update_one(
                doc! { "_id": classroom_id },
                doc! { "$addToSet": { "student_ids": student_id } },
            )
            .await?;
        Ok(())
    }

    pub async fn list_invites_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<ClassroomInviteDoc>, AppError> {
        let mut cursor = Self::invites(db)
            .find(doc! { "student_id": student_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn take_invite(
        db: &Database,
        invite_id: &str,
        student_id: &str,
    ) -> Result<Option<ClassroomInviteDoc>, AppError> {
        let inv = Self::invites(db)
            .find_one_and_delete(doc! { "_id": invite_id, "student_id": student_id })
            .await?;
        Ok(inv)
    }

    pub async fn insert_announcement(db: &Database, ann: &AnnouncementDoc) -> Result<(), AppError> {
        Self::announcements(db).insert_one(ann).await?;
        Ok(())
    }

    pub async fn list_announcements(
        db: &Database,
        classroom_ids: &[String],
    ) -> Result<Vec<AnnouncementDoc>, AppError> {
        if classroom_ids.is_empty() {
            return Ok(Vec::new());
        }
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(50)
            .build();
        let mut cursor = Self::announcements(db)
            .find(doc! { "classroom_id": { "$in": classroom_ids } })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    fn materials(db: &Database) -> Collection<ClassroomMaterialDoc> {
        db.collection::<ClassroomMaterialDoc>("classroom_materials")
    }

    fn messages(db: &Database) -> Collection<ClassroomMessageDoc> {
        db.collection::<ClassroomMessageDoc>("classroom_messages")
    }

    pub async fn insert_invite(db: &Database, invite: &ClassroomInviteDoc) -> Result<(), AppError> {
        Self::invites(db).insert_one(invite).await?;
        Ok(())
    }

    pub async fn remove_student(
        db: &Database,
        classroom_id: &str,
        student_id: &str,
    ) -> Result<(), AppError> {
        Self::classrooms(db)
            .update_one(
                doc! { "_id": classroom_id },
                doc! { "$pull": { "student_ids": student_id } },
            )
            .await?;
        Ok(())
    }

    pub async fn insert_material(
        db: &Database,
        material: &ClassroomMaterialDoc,
    ) -> Result<(), AppError> {
        Self::materials(db).insert_one(material).await?;
        Ok(())
    }

    pub async fn list_materials(
        db: &Database,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMaterialDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::materials(db)
            .find(doc! { "classroom_id": classroom_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_message(
        db: &Database,
        msg: &ClassroomMessageDoc,
    ) -> Result<(), AppError> {
        Self::messages(db).insert_one(msg).await?;
        Ok(())
    }

    pub async fn list_messages(
        db: &Database,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMessageDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": 1 })
            .limit(150)
            .build();
        let mut cursor = Self::messages(db)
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
