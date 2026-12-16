use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::hod::{HodCourseDoc, SyllabusTopicDoc};

pub struct HodCurriculumRepo;

impl HodCurriculumRepo {
    fn courses(db: &Database) -> Collection<HodCourseDoc> {
        db.collection::<HodCourseDoc>("hod_courses")
    }

    fn syllabus(db: &Database) -> Collection<SyllabusTopicDoc> {
        db.collection::<SyllabusTopicDoc>("hod_syllabus")
    }

    pub async fn insert_course(db: &Database, course: &HodCourseDoc) -> Result<(), AppError> {
        Self::courses(db).insert_one(course).await?;
        Ok(())
    }

    pub async fn list_courses(db: &Database) -> Result<Vec<HodCourseDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "semester": 1 }).limit(100).build();
        let mut cursor = Self::courses(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn count_courses(db: &Database) -> Result<u64, AppError> {
        let count = Self::courses(db).count_documents(doc! {}).await?;
        Ok(count)
    }

    pub async fn insert_syllabus_topic(
        db: &Database,
        topic: &SyllabusTopicDoc,
    ) -> Result<(), AppError> {
        Self::syllabus(db).insert_one(topic).await?;
        Ok(())
    }

    pub async fn list_syllabus(
        db: &Database,
        course_code: &str,
    ) -> Result<Vec<SyllabusTopicDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "unit_number": 1 }).build();
        let mut cursor = Self::syllabus(db)
            .find(doc! { "course_code": course_code })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
