use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::forum::{ForumPostDoc, ForumReplyDoc};

pub struct ForumRepo;

impl ForumRepo {
    fn posts(db: &Database) -> Collection<ForumPostDoc> {
        db.collection::<ForumPostDoc>("forum_posts")
    }

    fn replies(db: &Database) -> Collection<ForumReplyDoc> {
        db.collection::<ForumReplyDoc>("forum_replies")
    }

    pub async fn find_post(db: &Database, post_id: &str) -> Result<Option<ForumPostDoc>, AppError> {
        Ok(Self::posts(db).find_one(doc! { "_id": post_id }).await?)
    }

    pub async fn insert_post(db: &Database, post: &ForumPostDoc) -> Result<(), AppError> {
        Self::posts(db).insert_one(post).await?;
        Ok(())
    }

    pub async fn list_posts(
        db: &Database,
        skip: u64,
        limit: i64,
    ) -> Result<(Vec<ForumPostDoc>, u64), AppError> {
        let total = Self::posts(db).count_documents(doc! {}).await?;
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .skip(skip)
            .limit(limit.clamp(1, 50))
            .build();
        let mut cursor = Self::posts(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok((items, total))
    }

    pub async fn insert_reply(db: &Database, reply: &ForumReplyDoc) -> Result<(), AppError> {
        Self::replies(db).insert_one(reply).await?;
        Self::posts(db)
            .update_one(
                doc! { "_id": &reply.post_id },
                doc! { "$inc": { "reply_count": 1 } },
            )
            .await?;
        Ok(())
    }

    pub async fn list_replies(
        db: &Database,
        post_id: &str,
    ) -> Result<Vec<ForumReplyDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "created_at": 1 }).build();
        let mut cursor = Self::replies(db)
            .find(doc! { "post_id": post_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn toggle_upvote(
        db: &Database,
        post_id: &str,
        user_id: &str,
        add: bool,
    ) -> Result<Option<ForumPostDoc>, AppError> {
        let update = if add {
            doc! { "$addToSet": { "upvoted_by": user_id } }
        } else {
            doc! { "$pull": { "upvoted_by": user_id } }
        };
        let updated = Self::posts(db)
            .find_one_and_update(doc! { "_id": post_id }, update)
            .return_document(mongodb::options::ReturnDocument::After)
            .await?;
        Ok(updated)
    }
}
