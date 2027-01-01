use mongodb::{
    bson::{doc, Document},
    options::FindOptions,
    Collection, Database,
};

use crate::core::{error::AppError, time::now_utc};
use crate::models::stage3::{
    FileVersionDoc, ProblemStatementDoc, ProjectDoc, ProjectFileDoc, TeamMessageDoc,
};

pub struct Stage3Repo;

impl Stage3Repo {
    fn problems(db: &Database) -> Collection<ProblemStatementDoc> {
        db.collection::<ProblemStatementDoc>("stage3_problems")
    }

    fn projects(db: &Database) -> Collection<ProjectDoc> {
        db.collection::<ProjectDoc>("stage3_projects")
    }

    fn files(db: &Database) -> Collection<ProjectFileDoc> {
        db.collection::<ProjectFileDoc>("stage3_files")
    }

    fn versions(db: &Database) -> Collection<FileVersionDoc> {
        db.collection::<FileVersionDoc>("stage3_file_versions")
    }

    fn messages(db: &Database) -> Collection<TeamMessageDoc> {
        db.collection::<TeamMessageDoc>("stage3_messages")
    }

    pub async fn count_problems(db: &Database) -> Result<u64, AppError> {
        Ok(Self::problems(db).count_documents(doc! {}).await?)
    }

    pub async fn insert_problem(db: &Database, p: &ProblemStatementDoc) -> Result<(), AppError> {
        Self::problems(db).insert_one(p).await?;
        Ok(())
    }

    pub async fn list_problems(db: &Database) -> Result<Vec<ProblemStatementDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::problems(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_project(db: &Database, p: &ProjectDoc) -> Result<(), AppError> {
        Self::projects(db).insert_one(p).await?;
        Ok(())
    }

    pub async fn find_project(
        db: &Database,
        project_id: &str,
    ) -> Result<Option<ProjectDoc>, AppError> {
        Ok(Self::projects(db).find_one(doc! { "_id": project_id }).await?)
    }

    pub async fn list_projects_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<ProjectDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "updated_at": -1 })
            .limit(50)
            .build();
        let mut cursor = Self::projects(db)
            .find(doc! { "member_ids": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn list_discover_projects(
        db: &Database,
        exclude_user_id: &str,
    ) -> Result<Vec<ProjectDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "updated_at": -1 })
            .limit(50)
            .build();
        let mut cursor = Self::projects(db)
            .find(doc! {
                "status": "ACTIVE",
                "member_ids": { "$ne": exclude_user_id }
            })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn update_project(
        db: &Database,
        project_id: &str,
        mut set_doc: Document,
    ) -> Result<Option<ProjectDoc>, AppError> {
        set_doc.insert("updated_at", now_utc().to_rfc3339());
        let updated = Self::projects(db)
            .find_one_and_update(doc! { "_id": project_id }, doc! { "$set": set_doc })
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn add_member(
        db: &Database,
        project_id: &str,
        user_id: &str,
    ) -> Result<Option<ProjectDoc>, AppError> {
        let updated = Self::projects(db)
            .find_one_and_update(
                doc! { "_id": project_id },
                doc! {
                    "$addToSet": { "member_ids": user_id },
                    "$set": { "updated_at": now_utc().to_rfc3339() }
                },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn remove_member(
        db: &Database,
        project_id: &str,
        user_id: &str,
    ) -> Result<Option<ProjectDoc>, AppError> {
        let updated = Self::projects(db)
            .find_one_and_update(
                doc! { "_id": project_id },
                doc! {
                    "$pull": { "member_ids": user_id },
                    "$set": { "updated_at": now_utc().to_rfc3339() }
                },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn verify_project(
        db: &Database,
        project_id: &str,
        advisor: &str,
    ) -> Result<Option<ProjectDoc>, AppError> {
        let updated = Self::projects(db)
            .find_one_and_update(
                doc! { "_id": project_id, "status": { "$ne": "VERIFIED" } },
                doc! { "$set": { "status": "VERIFIED", "verified_by_faculty": advisor } },
            )
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }

    pub async fn upsert_file(db: &Database, file: &ProjectFileDoc) -> Result<(), AppError> {
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        Self::files(db)
            .replace_one(
                doc! { "project_id": &file.project_id, "path": &file.path },
                file,
            )
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn find_file_by_id(
        db: &Database,
        project_id: &str,
        file_id: &str,
    ) -> Result<Option<ProjectFileDoc>, AppError> {
        Ok(Self::files(db)
            .find_one(doc! { "_id": file_id, "project_id": project_id })
            .await?)
    }

    pub async fn delete_file(
        db: &Database,
        project_id: &str,
        file_id: &str,
    ) -> Result<bool, AppError> {
        let res = Self::files(db)
            .delete_one(doc! { "_id": file_id, "project_id": project_id })
            .await?;
        Ok(res.deleted_count > 0)
    }

    pub async fn list_files(
        db: &Database,
        project_id: &str,
    ) -> Result<Vec<ProjectFileDoc>, AppError> {
        let mut cursor = Self::files(db)
            .find(doc! { "project_id": project_id })
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_version(db: &Database, ver: &FileVersionDoc) -> Result<(), AppError> {
        Self::versions(db).insert_one(ver).await?;
        Ok(())
    }

    pub async fn list_versions(
        db: &Database,
        project_id: &str,
    ) -> Result<Vec<FileVersionDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(40)
            .build();
        let mut cursor = Self::versions(db)
            .find(doc! { "project_id": project_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_message(db: &Database, msg: &TeamMessageDoc) -> Result<(), AppError> {
        Self::messages(db).insert_one(msg).await?;
        Ok(())
    }

    pub async fn list_messages(
        db: &Database,
        project_id: &str,
    ) -> Result<Vec<TeamMessageDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": 1 })
            .limit(100)
            .build();
        let mut cursor = Self::messages(db)
            .find(doc! { "project_id": project_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}
